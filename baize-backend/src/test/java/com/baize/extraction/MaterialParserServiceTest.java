package com.baize.extraction;

import com.baize.security.UserContext;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class MaterialParserServiceTest {

    @TempDir
    Path tempDir;

    private MaterialParserService parserService;
    private UserContext mockCtx;

    @BeforeEach
    void setUp() {
        parserService = new MaterialParserService(new ObjectMapper());
        ReflectionTestUtils.setField(parserService, "uploadDir", tempDir.toString());
        ReflectionTestUtils.setField(parserService, "asrUrl", "");
        ReflectionTestUtils.setField(parserService, "asrApiKey", "");
        ReflectionTestUtils.setField(parserService, "asrModel", "whisper-1");

        mockCtx = new UserContext();
        mockCtx.setUserCode("admin");
        mockCtx.setDepotId("DEPOT_WEST");
        mockCtx.setDepotName("城西场站");
    }

    @Test
    void shouldParsePlainTextAndCsvMaterials() {
        MockMultipartFile txt = new MockMultipartFile(
                "file", "policy.txt", "text/plain",
                "安全规程第5条：水泵温度超过75度必须切换备用机组。".getBytes(StandardCharsets.UTF_8)
        );
        Map<String, Object> txtRes = parserService.parseUploadedMaterial(txt, mockCtx);
        assertThat(txtRes.get("category")).isEqualTo("DOCUMENT");
        assertThat(String.valueOf(txtRes.get("extractedText"))).contains("75度");

        String csvContent = "车牌号,故障描述,所属场站\n粤A88210,高压告警,\n\n粤A88210,重复行,\n";
        MockMultipartFile csv = new MockMultipartFile(
                "file", "ledger.csv", "text/csv", csvContent.getBytes(StandardCharsets.UTF_8)
        );
        Map<String, Object> csvRes = parserService.parseUploadedMaterial(csv, mockCtx);
        assertThat(csvRes.get("category")).isEqualTo("SPREADSHEET");
        @SuppressWarnings("unchecked")
        Map<String, Object> report = (Map<String, Object>) csvRes.get("excelReport");
        assertThat(report.get("validRows")).isEqualTo(1);
        assertThat(report.get("blankRowCount")).isEqualTo(1);
        assertThat(report.get("duplicateCount")).isEqualTo(1);
        assertThat(report.get("autoFilledDepotCount")).isEqualTo(1);
    }

    @Test
    void shouldParseDocxParagraphsAndTables() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (XWPFDocument doc = new XWPFDocument()) {
            XWPFParagraph p = doc.createParagraph();
            p.createRun().setText("冷链仓库巡检规程：冷库温度不得高于-18℃。");
            XWPFTable table = doc.createTable(2, 2);
            table.getRow(0).getCell(0).setText("字段");
            table.getRow(0).getCell(1).setText("说明");
            table.getRow(1).getCell(0).setText("tempC");
            table.getRow(1).getCell(1).setText("冷库实时温度");
            doc.write(out);
        }

        MockMultipartFile docx = new MockMultipartFile(
                "file", "sop.docx",
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                out.toByteArray()
        );
        Map<String, Object> res = parserService.parseUploadedMaterial(docx, mockCtx);
        assertThat(res.get("category")).isEqualTo("DOCUMENT");
        assertThat(String.valueOf(res.get("extractedText"))).contains("冷链仓库巡检规程", "tempC | 冷库实时温度");
    }

    @Test
    void shouldParsePdfText() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (PDDocument doc = new PDDocument()) {
            PDPage page = new PDPage();
            doc.addPage(page);
            try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                cs.beginText();
                cs.setFont(PDType1Font.HELVETICA, 12);
                cs.newLineAtOffset(50, 700);
                cs.showText("Baize Extraction PDF Rule: SOC must be >= 60");
                cs.endText();
            }
            doc.save(out);
        }

        MockMultipartFile pdf = new MockMultipartFile("file", "rule.pdf", "application/pdf", out.toByteArray());
        Map<String, Object> res = parserService.parseUploadedMaterial(pdf, mockCtx);
        assertThat(res.get("category")).isEqualTo("DOCUMENT");
        assertThat(res.get("pageCount")).isEqualTo(1);
        assertThat(String.valueOf(res.get("extractedText"))).contains("SOC must be >= 60");
    }

    @Test
    void shouldStoreAndReloadWavAudioMaterial() {
        byte[] wavBytes = buildMinimalWav(16000, 2);
        MockMultipartFile wav = new MockMultipartFile("file", "interview.wav", "audio/wav", wavBytes);

        Map<String, Object> res = parserService.parseUploadedMaterial(wav, mockCtx);
        assertThat(res.get("category")).isEqualTo("AUDIO");
        assertThat(res.get("durationSeconds")).isEqualTo(2);
        String materialId = String.valueOf(res.get("materialId"));

        org.assertj.core.api.Assertions.assertThatThrownBy(() ->
                parserService.loadStoredMaterial(materialId, UserContext.builder().userCode("another").build()))
                .isInstanceOf(com.baize.common.BizException.class);
        MaterialParserService.StoredMaterialFile loaded = parserService.loadStoredMaterial(materialId, mockCtx);
        assertThat(loaded.mimeType()).isEqualTo("audio/wav");
        assertThat(loaded.bytes()).hasSize(wavBytes.length);
    }

    private byte[] buildMinimalWav(int sampleRate, int seconds) {
        int byteRate = sampleRate * 2;
        int dataSize = byteRate * seconds;
        ByteBuffer buf = ByteBuffer.allocate(44 + dataSize).order(ByteOrder.LITTLE_ENDIAN);
        buf.put("RIFF".getBytes(StandardCharsets.US_ASCII));
        buf.putInt(36 + dataSize);
        buf.put("WAVE".getBytes(StandardCharsets.US_ASCII));
        buf.put("fmt ".getBytes(StandardCharsets.US_ASCII));
        buf.putInt(16);
        buf.putShort((short) 1);
        buf.putShort((short) 1);
        buf.putInt(sampleRate);
        buf.putInt(byteRate);
        buf.putShort((short) 2);
        buf.putShort((short) 16);
        buf.put("data".getBytes(StandardCharsets.US_ASCII));
        buf.putInt(dataSize);
        return buf.array();
    }
    @Test void csvKeepsAllRowsAndQuotedValues() {
        var body=new StringBuilder("编号,备注\n");
        for(int i=0;i<51;i++) body.append(i).append(",\"一,二\n三\"\n");
        var result=parserService.inspectExcelBytes("items.csv",body.toString().getBytes(StandardCharsets.UTF_8),mockCtx);
        assertThat((java.util.List<?>)result.get("cleanedRows")).hasSize(51);
        assertThat(result.get("validRows")).isEqualTo(51);
    }

    @Test void workbookRetainsSheetBoundariesAndCounts() throws Exception {
        try(var wb=new org.apache.poi.xssf.usermodel.XSSFWorkbook();var out=new ByteArrayOutputStream()){
            for(String name:java.util.List.of("车辆","班组")){
                var sheet=wb.createSheet(name);
                sheet.createRow(0).createCell(0).setCellValue("编号");
                for(int i=1;i<=51;i++) sheet.createRow(i).createCell(0).setCellValue(i);
            }
            wb.write(out);
            var result=parserService.inspectExcelBytes("清单.xlsx",out.toByteArray(),mockCtx);
            assertThat(result.get("validRows")).isEqualTo(102);
            assertThat((java.util.List<?>)result.get("sheets")).hasSize(2);
        }
    }
}
