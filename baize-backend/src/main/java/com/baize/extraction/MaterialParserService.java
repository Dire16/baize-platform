package com.baize.extraction;

import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import com.baize.common.BizException;
import com.baize.common.ErrorCode;
import com.baize.security.UserContext;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.apache.poi.xwpf.usermodel.XWPFTableCell;
import org.apache.poi.xwpf.usermodel.XWPFTableRow;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.*;
import java.util.regex.Pattern;

/**
 * 萃取工作台多模态素材解析服务：
 * - 录音文件 (.mp3/.wav/.m4a/.ogg/.webm/.aac/.flac)：本地落盘归档、元数据提取、可选 ASR 语音转写；
 * - 表格台账 (.xlsx/.xls/.csv)：工作簿逐表解析、脏数据体检与样例行提炼；
 * - 业务文档 (.pdf/.docx/.txt/.md/.json/.sql/.xml/.yml)：PDFBox / Apache POI / 编码自适应全文抽取。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MaterialParserService {

    private static final Pattern PLATE_PATTERN = Pattern.compile("^[京津沪渝冀豫云辽黑湘皖鲁新苏浙赣鄂桂甘晋蒙陕吉闽贵粤青藏川宁琼][A-Z][·•\\-]?[A-Z0-9]{5,6}$");
    private static final Pattern SAFE_ID_PATTERN = Pattern.compile("^[A-Za-z0-9_\\-]{8,64}$");
    private static final int MAX_EXTRACTED_CHARS = 24000;

    private static final Set<String> AUDIO_EXTS = Set.of("mp3", "wav", "m4a", "ogg", "webm", "aac", "flac");
    private static final Set<String> SHEET_EXTS = Set.of("xlsx", "xls", "csv");
    private static final Set<String> TEXT_EXTS = Set.of("txt", "md", "markdown", "json", "sql", "xml", "yml", "yaml", "log");

    private final ObjectMapper objectMapper;

    @Value("${baize.extraction.upload-dir:./data/extraction-uploads}")
    private String uploadDir;

    @Value("${baize.extraction.asr-url:}")
    private String asrUrl;

    @Value("${baize.extraction.asr-api-key:}")
    private String asrApiKey;

    @Value("${baize.extraction.asr-model:whisper-1}")
    private String asrModel;

    public Map<String, Object> parseUploadedMaterial(MultipartFile file, UserContext ctx) {
        if (file == null || file.isEmpty()) {
            throw new BizException(ErrorCode.BAD_REQUEST, "上传文件不能为空");
        }
        String originalName = file.getOriginalFilename() != null ? file.getOriginalFilename().trim() : "material.txt";
        String ext = extractExtension(originalName);
        String materialId = "MAT-" + UUID.randomUUID().toString().replace("-", "").substring(0, 12).toUpperCase(Locale.ROOT);

        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw new BizException(ErrorCode.BAD_REQUEST, "读取上传文件失败: " + e.getMessage());
        }

        if (AUDIO_EXTS.contains(ext)) {
            return handleAudioMaterial(materialId, originalName, ext, file.getContentType(), bytes, ctx);
        }
        if (SHEET_EXTS.contains(ext)) {
            return handleSpreadsheetMaterial(materialId, originalName, ext, bytes, ctx);
        }
        if ("pdf".equals(ext)) {
            return handlePdfMaterial(materialId, originalName, bytes);
        }
        if ("docx".equals(ext)) {
            return handleDocxMaterial(materialId, originalName, bytes);
        }
        if (TEXT_EXTS.contains(ext) || ext.isEmpty()) {
            return handlePlainTextMaterial(materialId, originalName, ext, bytes);
        }
        throw new BizException(
                ErrorCode.BAD_REQUEST,
                "暂不支持该文件类型 (." + ext + ")，支持录音(mp3/wav/m4a/ogg/webm)、文档(pdf/docx/txt/md/sql/json)与表格(xlsx/xls/csv)"
        );
    }

    /**
     * 兼容既有 /upload-excel 接口并供多模态上传复用。
     */
    public Map<String, Object> inspectExcelBytes(String fileName, byte[] bytes, UserContext ctx) {
        if (fileName.toLowerCase(Locale.ROOT).endsWith(".csv"))
            return inspectRows(fileName, csvRows(decodeTextWithFallback(bytes)), ctx);
        List<Map<String,Object>> sheets = new ArrayList<>();
        try (var book = WorkbookFactory.create(new ByteArrayInputStream(bytes))) {
            var format = new DataFormatter(Locale.CHINA);
            format.setUseCachedValuesForFormulaCells(true);
            for (var sheet : book) {
                if (sheet.getPhysicalNumberOfRows() == 0) continue;
                List<Map<Integer,String>> raw = new ArrayList<>();
                for (var row : sheet) {
                    var values = new LinkedHashMap<Integer,String>();
                    for (var cell : row) values.put(cell.getColumnIndex(),format.formatCellValue(cell).strip());
                    raw.add(values);
                }
                sheets.add(inspectRows(fileName+" / "+sheet.getSheetName(),raw,ctx));
            }
        } catch (BizException e) { throw e; }
        catch (Exception e) { throw new BizException(ErrorCode.BAD_REQUEST,"工作簿无法读取，请检查文件格式和加密状态"); }
        if (sheets.isEmpty()) throw new BizException(ErrorCode.BAD_REQUEST,"上传的表格文件内容为空");
        if (sheets.size()==1) return sheets.get(0);
        var report = new LinkedHashMap<String,Object>();
        report.put("fileName",fileName);
        report.put("sheets",sheets);
        for (String key : List.of("validRows","totalDataRows","blankRowCount","duplicateCount","formatWarningCount","autoFilledDepotCount"))
            report.put(key,sheets.stream().mapToInt(x->(int)x.get(key)).sum());
        report.put("issues",sheets.stream().flatMap(x->((List<?>)x.get("issues")).stream().map(i->x.get("fileName")+" "+i)).toList());
        report.put("schemaSummary",fileName+" · "+sheets.size()+" 张工作表，"+report.get("validRows")+" 条有效记录");
        return report;
    }

    private List<Map<Integer,String>> csvRows(String decoded) {
        String text = decoded.replaceFirst("^\uFEFF","").replace("\r\n","\n").replace('\r','\n');
        List<Map<Integer,String>> rows=new ArrayList<>();
        Map<Integer,String> row=new LinkedHashMap<>();
        var field=new StringBuilder();
        boolean quoted=false;
        for(int i=0;i<text.length();i++){
            char ch=text.charAt(i);
            if(ch=='"' && (quoted || field.isEmpty())){
                if(quoted && i+1<text.length() && text.charAt(i+1)=='"'){ field.append('"'); i++; }
                else quoted=!quoted;
            } else if(!quoted && (ch==',' || ch=='\n')){
                row.put(row.size(),field.toString().strip());
                field.setLength(0);
                if(ch=='\n'){rows.add(row);row=new LinkedHashMap<>();}
            } else field.append(ch);
        }
        if(quoted) throw new BizException(ErrorCode.BAD_REQUEST,"CSV 引号未闭合，请检查数据");
        if(!text.isEmpty() && !text.endsWith("\n")){row.put(row.size(),field.toString().strip()); rows.add(row);}
        return rows;
    }

    private Map<String,Object> inspectRows(String fileName, List<Map<Integer,String>> rawRows, UserContext ctx) {
        if (rawRows.isEmpty()) {
            throw new BizException(ErrorCode.BAD_REQUEST, "上传的表格文件内容为空");
        }

        Map<Integer, String> headerRow = rawRows.get(0);
        List<String> headers = new ArrayList<>();
        int colCount = headerRow.keySet().stream().mapToInt(Integer::intValue).max().orElse(0) + 1;
        for (int c = 0; c < colCount; c++) {
            String h = headerRow.getOrDefault(c, "列" + (c + 1));
            headers.add(h == null || h.isBlank() ? "列" + (c + 1) : h.trim());
        }

        if (new HashSet<>(headers).size() != headers.size())
            throw new BizException(ErrorCode.BAD_REQUEST,"表头存在重复列名，请先修正，避免覆盖数据");
        int blankRowCount = 0;
        int duplicateCount = 0;
        int autoFilledDepotCount = 0;
        int formatWarningCount = 0;
        Set<String> seenKeys = new HashSet<>();
        List<String> issues = new ArrayList<>();
        List<Map<String, Object>> cleanedRows = new ArrayList<>();

        for (int i = 1; i < rawRows.size(); i++) {
            Map<Integer, String> row = rawRows.get(i);
            boolean allBlank = row == null || row.values().stream().allMatch(v -> v == null || v.isBlank());
            if (allBlank) {
                blankRowCount++;
                issues.add("第 " + (i + 1) + " 行：空行（已自动清理）");
                continue;
            }
            if (row.entrySet().stream().anyMatch(c->c.getKey()>=headers.size() && !c.getValue().isBlank()))
                throw new BizException(ErrorCode.BAD_REQUEST,fileName+" 第 "+(i+1)+" 行超出表头列数");
            Map<String, Object> record = new LinkedHashMap<>();
            for (int c = 0; c < headers.size(); c++) {
                String val = row.get(c);
                record.put(headers.get(c), val != null ? val.trim() : "");
            }

            String primaryKey = String.valueOf(record.values().iterator().next()).trim();
            if (!primaryKey.isEmpty() && !seenKeys.add(primaryKey)) {
                duplicateCount++;
                issues.add("第 " + (i + 1) + " 行：首列值 [" + primaryKey + "] 重复（保留首条，已跳过本行）");
                continue;
            }
            if (!headers.isEmpty() && (headers.get(0).contains("车牌") || headers.get(0).toLowerCase(Locale.ROOT).contains("plate"))
                    && !primaryKey.isEmpty() && !PLATE_PATTERN.matcher(primaryKey).matches()) {
                formatWarningCount++;
                issues.add("第 " + (i + 1) + " 行：车牌号 [" + primaryKey + "] 格式疑似异常，请人工复核");
            }

            boolean hasDepot = record.entrySet().stream()
                    .anyMatch(e -> (e.getKey().contains("场站") || e.getKey().toLowerCase(Locale.ROOT).contains("depot"))
                            && !String.valueOf(e.getValue()).isBlank());
            if (!hasDepot && ctx != null) {
                autoFilledDepotCount++;
                record.put("所属场站", ctx.getDepotName());
                record.put("depotId", ctx.getDepotId());
            }
            cleanedRows.add(record);
        }

        if (issues.isEmpty()) {
            issues.add("体检通过：未检出空行或重复主键，数据规范度 100%");
        }

        Map<String, Object> report = new LinkedHashMap<>();
        report.put("fileName", fileName);
        report.put("headers", headers);
        report.put("totalDataRows", Math.max(0, rawRows.size() - 1));
        report.put("validRows", cleanedRows.size());
        report.put("blankRowCount", blankRowCount);
        report.put("duplicateCount", duplicateCount);
        report.put("formatWarningCount", formatWarningCount);
        report.put("autoFilledDepotCount", autoFilledDepotCount);
        report.put("issues", issues);
        report.put("cleanedRows", cleanedRows);
        report.put("schemaSummary", "表格[" + fileName + "](" + String.join(", ", headers) + ") · 有效行 " + cleanedRows.size() + " 条");
        return report;
    }

    /**
     * 读取已落盘的音频/原始素材文件用于回放。
     */
    public StoredMaterialFile loadStoredMaterial(String materialId, UserContext ctx) {
        if (materialId == null || !SAFE_ID_PATTERN.matcher(materialId).matches()) {
            throw new BizException(ErrorCode.BAD_REQUEST, "非法的素材标识");
        }
        Path dir = userUploadDir(ctx);
        if (!Files.exists(dir)) {
            throw new BizException(ErrorCode.NOT_FOUND, "未找到素材文件: " + materialId);
        }
        try (var stream = Files.list(dir)) {
            Path found = stream
                    .filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().startsWith(materialId + "."))
                    .findFirst()
                    .orElseThrow(() -> new BizException(ErrorCode.NOT_FOUND, "未找到素材文件: " + materialId));
            String ext = extractExtension(found.getFileName().toString());
            return new StoredMaterialFile(found, guessMimeType(ext), Files.readAllBytes(found));
        } catch (BizException e) {
            throw e;
        } catch (IOException e) {
            throw new BizException(ErrorCode.INTERNAL_ERROR, "读取素材文件失败: " + e.getMessage());
        }
    }

    private Map<String, Object> handleAudioMaterial(
            String materialId, String fileName, String ext, String contentType, byte[] bytes, UserContext ctx) {
        Path saved = saveToUploadDir(materialId, ext, bytes, ctx);
        Integer durationSec = "wav".equals(ext) ? estimateWavDurationSeconds(bytes) : null;

        String transcript = "";
        boolean transcribed = false;
        String asrNotice = "录音已归档，可在线回放；当前公司网关仅开放文本模型，请使用「语音听写」或填写录音转写纪要后交由大模型萃取。";

        if (asrUrl != null && !asrUrl.isBlank()) {
            Optional<String> asrText = callExternalAsr(fileName, bytes, contentType != null ? contentType : guessMimeType(ext));
            if (asrText.isPresent() && !asrText.get().isBlank()) {
                transcript = asrText.get().trim();
                transcribed = true;
                asrNotice = "已自动完成语音转写（" + transcript.length() + " 字）";
            } else {
                asrNotice = "自动转写服务暂不可用，请手动补充或编辑录音转写内容。";
            }
        }

        Map<String, Object> result = baseMeta(materialId, fileName, "AUDIO", ext, bytes.length);
        result.put("mimeType", contentType != null && !contentType.isBlank() ? contentType : guessMimeType(ext));
        result.put("durationSeconds", durationSec);
        result.put("audioUrl", "/extraction/materials/" + materialId);
        result.put("storedPath", saved.getFileName().toString());
        result.put("transcribed", transcribed);
        result.put("asrNotice", asrNotice);
        result.put("extractedText", transcript);
        result.put("charCount", transcript.length());
        result.put("previewText", buildPreview(transcript));
        return result;
    }

    private Map<String, Object> handleSpreadsheetMaterial(
            String materialId, String fileName, String ext, byte[] bytes, UserContext ctx) {
        Map<String, Object> excelReport = inspectExcelBytes(fileName, bytes, ctx);
        StringBuilder sb = new StringBuilder();
        var reports = excelReport.get("sheets") instanceof List<?> sheets ? sheets : List.of(excelReport);
        for (var report : reports) {
            var sheet = (Map<?,?>)report;
            var rows = (List<?>)sheet.get("cleanedRows");
            int count = Math.min(8,rows.size());
            sb.append(sheet.get("schemaSummary")).append("，样例数据（前 ").append(count).append(" 行）：\n");
            for(int i=0;i<count;i++) sb.append(rows.get(i)).append("\n");
        }
        String text = truncateText(sb.toString().trim());

        Map<String, Object> result = baseMeta(materialId, fileName, "SPREADSHEET", ext, bytes.length);
        result.put("extractedText", text);
        result.put("charCount", text.length());
        result.put("previewText", String.valueOf(excelReport.get("schemaSummary")));
        result.put("excelReport", excelReport);
        return result;
    }

    private Map<String, Object> handlePdfMaterial(String materialId, String fileName, byte[] bytes) {
        String rawText;
        int pageCount;
        try (PDDocument doc = PDDocument.load(bytes)) {
            pageCount = doc.getNumberOfPages();
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);
            rawText = stripper.getText(doc);
        } catch (Exception e) {
            throw new BizException(ErrorCode.BAD_REQUEST, "PDF 解析失败（可能已加密或损坏）: " + e.getMessage());
        }
        String cleaned = normalizeWhitespace(rawText);
        boolean truncated = cleaned.length() > MAX_EXTRACTED_CHARS;
        String finalText = truncateText(cleaned);

        Map<String, Object> result = baseMeta(materialId, fileName, "DOCUMENT", "pdf", bytes.length);
        result.put("pageCount", pageCount);
        result.put("extractedText", finalText);
        result.put("charCount", cleaned.length());
        result.put("truncated", truncated);
        result.put("previewText", buildPreview(finalText));
        if (finalText.isBlank()) {
            result.put("parseWarning", "该 PDF 可能为纯图片扫描件，未提取到可选中文本，建议补充核心条款文字。");
        }
        return result;
    }

    private Map<String, Object> handleDocxMaterial(String materialId, String fileName, byte[] bytes) {
        StringBuilder sb = new StringBuilder();
        try (XWPFDocument doc = new XWPFDocument(new ByteArrayInputStream(bytes))) {
            for (XWPFParagraph p : doc.getParagraphs()) {
                String t = p.getText();
                if (t != null && !t.isBlank()) {
                    sb.append(t.trim()).append("\n");
                }
            }
            for (XWPFTable table : doc.getTables()) {
                sb.append("\n[表格]\n");
                for (XWPFTableRow row : table.getRows()) {
                    List<String> cells = new ArrayList<>();
                    for (XWPFTableCell cell : row.getTableCells()) {
                        String ct = cell.getText();
                        cells.add(ct != null ? ct.replaceAll("\\s+", " ").trim() : "");
                    }
                    sb.append(String.join(" | ", cells)).append("\n");
                }
            }
        } catch (Exception e) {
            throw new BizException(ErrorCode.BAD_REQUEST, "Word (.docx) 解析失败: " + e.getMessage());
        }

        String cleaned = normalizeWhitespace(sb.toString());
        boolean truncated = cleaned.length() > MAX_EXTRACTED_CHARS;
        String finalText = truncateText(cleaned);

        Map<String, Object> result = baseMeta(materialId, fileName, "DOCUMENT", "docx", bytes.length);
        result.put("extractedText", finalText);
        result.put("charCount", cleaned.length());
        result.put("truncated", truncated);
        result.put("previewText", buildPreview(finalText));
        return result;
    }

    private Map<String, Object> handlePlainTextMaterial(String materialId, String fileName, String ext, byte[] bytes) {
        String decoded = decodeTextWithFallback(bytes);
        String cleaned = normalizeWhitespace(decoded);
        boolean truncated = cleaned.length() > MAX_EXTRACTED_CHARS;
        String finalText = truncateText(cleaned);

        Map<String, Object> result = baseMeta(materialId, fileName, "DOCUMENT", ext.isEmpty() ? "txt" : ext, bytes.length);
        result.put("extractedText", finalText);
        result.put("charCount", cleaned.length());
        result.put("truncated", truncated);
        result.put("previewText", buildPreview(finalText));
        return result;
    }

    private Optional<String> callExternalAsr(String fileName, byte[] audioBytes, String mimeType) {
        try {
            String boundary = "----BaizeAsrBoundary" + UUID.randomUUID().toString().replace("-", "");
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            out.write(("--" + boundary + "\r\n").getBytes(StandardCharsets.UTF_8));
            out.write(("Content-Disposition: form-data; name=\"model\"\r\n\r\n").getBytes(StandardCharsets.UTF_8));
            out.write((asrModel + "\r\n").getBytes(StandardCharsets.UTF_8));
            out.write(("--" + boundary + "\r\n").getBytes(StandardCharsets.UTF_8));
            out.write(("Content-Disposition: form-data; name=\"file\"; filename=\"" + fileName.replace("\"", "_") + "\"\r\n").getBytes(StandardCharsets.UTF_8));
            out.write(("Content-Type: " + mimeType + "\r\n\r\n").getBytes(StandardCharsets.UTF_8));
            out.write(audioBytes);
            out.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));

            HttpRequest.Builder reqBuilder = HttpRequest.newBuilder()
                    .uri(URI.create(asrUrl.trim()))
                    .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                    .timeout(Duration.ofSeconds(60))
                    .POST(HttpRequest.BodyPublishers.ofByteArray(out.toByteArray()));
            if (asrApiKey != null && !asrApiKey.isBlank()) {
                reqBuilder.header("Authorization", "Bearer " + asrApiKey.trim());
            }

            HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
            HttpResponse<String> resp = client.send(reqBuilder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (resp.statusCode() >= 200 && resp.statusCode() < 300) {
                JsonNode node = objectMapper.readTree(resp.body());
                if (node.has("text")) {
                    return Optional.of(node.get("text").asText(""));
                }
            } else {
                log.warn("[Baize Extraction] External ASR returned status={}", resp.statusCode());
            }
        } catch (Exception e) {
            log.warn("[Baize Extraction] External ASR call failed: {}", e.getMessage());
        }
        return Optional.empty();
    }

    private Path saveToUploadDir(String materialId, String ext, byte[] bytes, UserContext ctx) {
        try {
            Path dir = userUploadDir(ctx);
            Files.createDirectories(dir);
            Path target = dir.resolve(materialId + "." + ext);
            Files.write(target, bytes);
            return target;
        } catch (IOException e) {
            throw new BizException(ErrorCode.INTERNAL_ERROR, "保存上传素材失败: " + e.getMessage());
        }
    }

    private Path userUploadDir(UserContext ctx) {
        if (ctx == null || ctx.getUserCode() == null) throw new BizException(ErrorCode.BAD_REQUEST, "缺少素材归属人");
        return resolveUploadDir().resolve(UUID.nameUUIDFromBytes(ctx.getUserCode().getBytes(StandardCharsets.UTF_8)).toString());
    }

    private Path resolveUploadDir() {
        return Paths.get(uploadDir).toAbsolutePath().normalize();
    }

    private Map<String, Object> baseMeta(String materialId, String fileName, String category, String ext, long sizeBytes) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("materialId", materialId);
        m.put("fileName", fileName);
        m.put("category", category);
        m.put("extension", ext);
        m.put("sizeBytes", sizeBytes);
        m.put("uploadedAt", OffsetDateTime.now().toString());
        return m;
    }

    private String decodeTextWithFallback(byte[] bytes) {
        String utf8 = new String(bytes, StandardCharsets.UTF_8);
        if (!utf8.contains("\uFFFD")) {
            return utf8;
        }
        try {
            return new String(bytes, Charset.forName("GB18030"));
        } catch (Exception ignored) {
            return utf8;
        }
    }

    private Integer estimateWavDurationSeconds(byte[] bytes) {
        if (bytes == null || bytes.length < 44) return null;
        if (bytes[0] != 'R' || bytes[1] != 'I' || bytes[2] != 'F' || bytes[3] != 'F') return null;
        int byteRate = ByteBuffer.wrap(bytes, 28, 4).order(ByteOrder.LITTLE_ENDIAN).getInt();
        if (byteRate <= 0) return null;
        return Math.max(1, (int) Math.round((bytes.length - 44.0) / byteRate));
    }

    private String extractExtension(String fileName) {
        int idx = fileName.lastIndexOf('.');
        if (idx < 0 || idx == fileName.length() - 1) return "";
        return fileName.substring(idx + 1).toLowerCase(Locale.ROOT);
    }

    private String guessMimeType(String ext) {
        return switch (ext) {
            case "mp3" -> "audio/mpeg";
            case "wav" -> "audio/wav";
            case "m4a" -> "audio/mp4";
            case "ogg" -> "audio/ogg";
            case "webm" -> "audio/webm";
            case "aac" -> "audio/aac";
            case "flac" -> "audio/flac";
            case "pdf" -> "application/pdf";
            case "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
            case "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
            case "csv" -> "text/csv; charset=utf-8";
            default -> "application/octet-stream";
        };
    }

    private String normalizeWhitespace(String s) {
        if (s == null) return "";
        return s.replace("\r\n", "\n").replace("\r", "\n").replaceAll("\n{3,}", "\n\n").trim();
    }

    private String truncateText(String s) {
        if (s == null) return "";
        return s.length() <= MAX_EXTRACTED_CHARS ? s : s.substring(0, MAX_EXTRACTED_CHARS) + "\n...(内容较长已自动截断)";
    }

    private String buildPreview(String s) {
        if (s == null || s.isBlank()) return "";
        String compact = s.replaceAll("\\s+", " ").trim();
        return compact.length() <= 160 ? compact : compact.substring(0, 160) + "...";
    }

    public record StoredMaterialFile(Path path, String mimeType, byte[] bytes) {}
}
