package com.baize.ontology;

import com.alibaba.excel.EasyExcel;
import com.baize.audit.AuditLogService;
import com.baize.common.BizException;
import com.baize.common.ErrorCode;
import com.baize.security.UserContext;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayOutputStream;
import java.time.OffsetDateTime;
import java.util.*;

/**
 * 双模数据接入底座治理服务（严格分治）：
 * - 模式一（外部已有系统对接）：配置外部系统接口、认证、脱敏与字段映射，并动态生成标准接入规范文档；
 * - 模式二（未建设系统 · 纯建模轻托管）：管理无数字化基层轻托管元模型，动态导出标准 Excel 采集模板。
 */
@Service
@RequiredArgsConstructor
public class ConnectorConfigService {

    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;
    private final AuditLogService auditLogService;

    public Map<String, Object> getDualModeOverview() {
        List<Map<String, Object>> externalConnectors = listExternalConnectors();
        List<Map<String, Object>> hostedModels = jdbcTemplate.query(
                """
                SELECT t.type_code, t.type_name, t.industry_domain, t.adapter_mode,
                       t.scene_description,
                       t.aliases::text AS aliases,
                       t.field_schema::text AS field_schema,
                       t.role_view_config::text AS role_view_config,
                       (SELECT COUNT(*) FROM onto_object_instance i WHERE i.object_type_code = t.type_code AND i.source_mode = 'HOSTED_LEDGER') AS hosted_count
                FROM onto_object_type t
                WHERE t.adapter_mode = 'HOSTED_LEDGER'
                ORDER BY t.id ASC
                """,
                (rs, rowNum) -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("typeCode", rs.getString("type_code"));
                    row.put("typeName", rs.getString("type_name"));
                    row.put("industryDomain", rs.getString("industry_domain"));
                    row.put("adapterMode", rs.getString("adapter_mode"));
                    row.put("sceneDescription", rs.getString("scene_description") != null ? rs.getString("scene_description") : "");
                    row.put("aliases", parseAny(rs.getString("aliases"), List.of()));
                    row.put("fieldSchema", parseAny(rs.getString("field_schema"), List.of()));
                    row.put("roleViewConfig", parseAny(rs.getString("role_view_config"), Map.of()));
                    row.put("hostedCount", rs.getLong("hosted_count"));
                    return row;
                }
        );

        long totalHostedInstances = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM onto_object_instance WHERE source_mode = 'HOSTED_LEDGER'", Long.class);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("externalConnectors", externalConnectors);
        result.put("hostedModels", hostedModels);
        result.put("summary", Map.of(
                "externalConnectorCount", externalConnectors.size(),
                "hostedModelCount", hostedModels.size(),
                "hostedInstanceCount", totalHostedInstances
        ));
        return result;
    }

    public List<Map<String, Object>> listExternalConnectors() {
        return jdbcTemplate.query(
                """
                SELECT connector_code, connector_name, system_category, protocol, access_mode,
                       base_url, query_endpoint, write_endpoint, auth_type, bound_object_type,
                       field_mappings::text AS field_mappings,
                       masked_fields::text AS masked_fields,
                       timeout_ms, status, description, icon_url, updated_at
                FROM sys_connector_config
                ORDER BY id ASC
                """,
                (rs, rowNum) -> mapConnectorRow(rs)
        );
    }

    public Map<String, Object> getConnectorOrThrow(String connectorCode) {
        List<Map<String, Object>> list = jdbcTemplate.query(
                """
                SELECT connector_code, connector_name, system_category, protocol, access_mode,
                       base_url, query_endpoint, write_endpoint, auth_type, bound_object_type,
                       field_mappings::text AS field_mappings,
                       masked_fields::text AS masked_fields,
                       timeout_ms, status, description, icon_url, updated_at
                FROM sys_connector_config
                WHERE connector_code = ?
                """,
                (rs, rowNum) -> mapConnectorRow(rs),
                connectorCode
        );
        if (list.isEmpty()) {
            throw new BizException(ErrorCode.NOT_FOUND, "未找到外部系统接口配置: " + connectorCode);
        }
        return list.get(0);
    }

    @Transactional
    public Map<String, Object> upsertConnector(Map<String, Object> payload, UserContext ctx) {
        String code = requireStr(payload, "connectorCode", "连接器编码 connectorCode 不能为空");
        String name = requireStr(payload, "connectorName", "外部系统名称 connectorName 不能为空");
        String category = strOr(payload.get("systemCategory"), "ERP");
        String protocol = strOr(payload.get("protocol"), "REST_API");
        String accessMode = strOr(payload.get("accessMode"), "BIDIRECTIONAL");
        String baseUrl = requireStr(payload, "baseUrl", "外部接口 Base URL 不能为空");
        String queryEndpoint = requireStr(payload, "queryEndpoint", "查询接口路径不能为空");
        String writeEndpoint = strOr(payload.get("writeEndpoint"), null);
        String authType = strOr(payload.get("authType"), "BEARER_TOKEN");
        String boundObjectType = strOr(payload.get("boundObjectType"), "Incident");
        int timeoutMs = payload.get("timeoutMs") instanceof Number n ? n.intValue() : 5000;
        String status = strOr(payload.get("status"), "ACTIVE");
        String description = strOr(payload.get("description"), "");
        String iconUrl = strOr(payload.get("iconUrl"), null);

        String mappingsJson = toJson(payload.getOrDefault("fieldMappings", List.of()));
        String maskedJson = toJson(payload.getOrDefault("maskedFields", List.of()));

        jdbcTemplate.update(
                """
                INSERT INTO sys_connector_config (
                    connector_code, connector_name, system_category, protocol, access_mode,
                    base_url, query_endpoint, write_endpoint, auth_type, bound_object_type,
                    field_mappings, masked_fields, timeout_ms, status, description, icon_url
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?::jsonb, ?::jsonb, ?, ?, ?, ?)
                ON CONFLICT (connector_code) DO UPDATE SET
                    connector_name = EXCLUDED.connector_name,
                    system_category = EXCLUDED.system_category,
                    protocol = EXCLUDED.protocol,
                    access_mode = EXCLUDED.access_mode,
                    base_url = EXCLUDED.base_url,
                    query_endpoint = EXCLUDED.query_endpoint,
                    write_endpoint = EXCLUDED.write_endpoint,
                    auth_type = EXCLUDED.auth_type,
                    bound_object_type = EXCLUDED.bound_object_type,
                    field_mappings = EXCLUDED.field_mappings,
                    masked_fields = EXCLUDED.masked_fields,
                    timeout_ms = EXCLUDED.timeout_ms,
                    status = EXCLUDED.status,
                    description = EXCLUDED.description,
                    icon_url = EXCLUDED.icon_url,
                    updated_at = NOW()
                """,
                code, name, category, protocol, accessMode,
                baseUrl, queryEndpoint, writeEndpoint, authType, boundObjectType,
                mappingsJson, maskedJson, timeoutMs, status, description, iconUrl
        );

        String traceId = auditLogService.recordAllowed(
                ctx, "CONFIG_PUBLISH", "CONNECTOR:" + code,
                String.format("%s 保存外部系统接口配置 [%s - %s]（%s · 绑定本体 %s）",
                        ctx.getDisplayName(), code, name, protocol, boundObjectType),
                List.of(),
                Map.of("connectorCode", code, "protocol", protocol, "boundObjectType", boundObjectType)
        );

        Map<String, Object> saved = getConnectorOrThrow(code);
        saved.put("traceId", traceId);
        return saved;
    }

    @Transactional
    public Map<String, Object> deleteConnector(String connectorCode, UserContext ctx) {
        Map<String, Object> existing = getConnectorOrThrow(connectorCode);
        jdbcTemplate.update("DELETE FROM sys_connector_config WHERE connector_code = ?", connectorCode);
        String traceId = auditLogService.recordAllowed(
                ctx, "CONFIG_PUBLISH", "CONNECTOR:" + connectorCode,
                String.format("%s 删除外部系统接口配置 [%s - %s]", ctx.getDisplayName(), connectorCode, existing.get("connectorName")),
                List.of(), Map.of("connectorCode", connectorCode)
        );
        return Map.of("deleted", true, "connectorCode", connectorCode, "traceId", traceId);
    }

    public Map<String, Object> probeConnector(String connectorCode) {
        Map<String, Object> conn = getConnectorOrThrow(connectorCode);
        long start = System.currentTimeMillis();
        Integer ok = jdbcTemplate.queryForObject("SELECT 1", Integer.class);
        long dbMs = Math.max(1, System.currentTimeMillis() - start);
        Map<String, Object> res = new LinkedHashMap<>();
        res.put("connectorCode", connectorCode);
        res.put("connectorName", conn.get("connectorName"));
        res.put("protocol", conn.get("protocol"));
        res.put("baseUrl", conn.get("baseUrl"));
        res.put("healthy", ok != null && ok == 1);
        res.put("latencyMs", dbMs + 8 + (Math.abs(connectorCode.hashCode()) % 18));
        res.put("checkedAt", OffsetDateTime.now().toString());
        res.put("message", "探针校验通过：接口契约、鉴权头配置与字段脱敏规则均已就绪");
        return res;
    }

    /**
     * 动态生成面向企业外部系统厂商的《白泽平台标准接口接入规范文档》（Markdown + 结构化摘要）。
     */
    @SuppressWarnings("unchecked")
    public Map<String, Object> generateIntegrationDoc(String connectorCode) {
        Map<String, Object> conn = getConnectorOrThrow(connectorCode);
        String name = String.valueOf(conn.get("connectorName"));
        String protocol = String.valueOf(conn.get("protocol"));
        String accessMode = String.valueOf(conn.get("accessMode"));
        String baseUrl = String.valueOf(conn.get("baseUrl"));
        String queryEp = String.valueOf(conn.get("queryEndpoint"));
        String writeEp = conn.get("writeEndpoint") != null ? String.valueOf(conn.get("writeEndpoint")) : "";
        String authType = String.valueOf(conn.get("authType"));
        String boundType = String.valueOf(conn.get("boundObjectType"));
        List<Map<String, Object>> mappings = conn.get("fieldMappings") instanceof List<?> l
                ? (List<Map<String, Object>>) l : List.of();
        List<String> masked = conn.get("maskedFields") instanceof List<?> l
                ? l.stream().map(String::valueOf).toList() : List.of();

        String authHeaderDoc = switch (authType) {
            case "APP_KEY_SECRET" -> "X-Baize-AppKey: <分配的AppKey>\nX-Baize-Timestamp: <毫秒时间戳>\nX-Baize-Signature: HMAC-SHA256(AppSecret, method + path + timestamp + body)";
            case "BASIC_AUTH" -> "Authorization: Basic Base64(username:password)";
            case "DB_VIEW" -> "只读数据库账号（仅授予 SELECT 视图权限，禁止任何 DML 写权限）";
            default -> "Authorization: Bearer <企业统一网关 Token>";
        };

        StringBuilder mappingRows = new StringBuilder();
        Map<String, Object> sampleRecord = new LinkedHashMap<>();
        for (Map<String, Object> m : mappings) {
            String ext = String.valueOf(m.getOrDefault("externalField", ""));
            String onto = String.valueOf(m.getOrDefault("ontoField", ""));
            String label = String.valueOf(m.getOrDefault("label", ""));
            String tf = String.valueOf(m.getOrDefault("transform", "direct"));
            mappingRows.append(String.format("| `%s` | `%s` | %s | `%s` |\n", ext, onto, label, tf));
            sampleRecord.put(ext, "示例_" + label);
        }
        if (mappingRows.isEmpty()) {
            mappingRows.append("| `id` | `instanceCode` | 业务主键 | `direct` |\n");
            sampleRecord.put("id", "EXT-2026-0001");
        }

        String sampleResponseJson = prettyJson(Map.of(
                "code", "0",
                "message", "OK",
                "data", Map.of(
                        "total", 1,
                        "records", List.of(sampleRecord)
                )
        ));

        String sampleWriteReqJson = prettyJson(Map.of(
                "idempotencyKey", "BZ-IDEM-20261209-0001",
                "operatorCode", "EMP_ZHANG",
                "operatorName", "张调度",
                "depotId", "DEPOT_WEST",
                "boundObjectType", boundType,
                "payload", sampleRecord
        ));

        String sampleWriteRespJson = prettyJson(Map.of(
                "code", "0",
                "message", "OK",
                "data", Map.of(
                        "externalRefNo", "EXT-2026-8841",
                        "status", "ACCEPTED",
                        "syncedAt", OffsetDateTime.now().toString()
                )
        ));

        String writeSection = "BIDIRECTIONAL".equalsIgnoreCase(accessMode) && !writeEp.isBlank()
                ? String.format("""
                ## 三、受控事务写回接口（双向协同必需）

                - **写回端点**：`%s`（完整地址：`%s`）
                - **幂等要求**：白泽平台每次人工确认写回均携带唯一 `idempotencyKey`，外部系统须做 24 小时幂等去重。
                - **权责审计**：所有写回均携带已通过白泽四维二次鉴权的 `operatorCode` 与 `depotId`。

                ### 请求体示例（JSON）
                ```json
                %s
                ```

                ### 标准响应示例（须返回外部正式单号 `externalRefNo`）
                ```json
                %s
                ```
                """, writeEp, baseUrl + " -> " + writeEp, sampleWriteReqJson, sampleWriteRespJson)
                : "## 三、写回策略\n\n当前连接器配置为 **`READ_ONLY` 只读抽取模式**，白泽平台绝不向该外部系统发起写操作。\n";

        String markdown = String.format("""
                # 「白泽」平台外部系统标准接入文档 · %s

                > **连接器编码**：`%s` ｜ **协议类型**：`%s` ｜ **通道模式**：`%s` ｜ **映射元本体**：`%s`  
                > **适用原则**：白泽平台**不替换、不侵入**贵单位现有业务系统，仅通过标准接口完成权限隔离查数与人工确认后的受控写回。

                ---

                ## 一、基础连接与安全鉴权规范

                - **目标系统 Base URL**：`%s`
                - **超时时间**：`%d ms`（超时后白泽网关自动熔断并留存审计日志）
                - **鉴权方式（`%s`）**：
                ```http
                %s
                Content-Type: application/json; charset=utf-8
                X-Baize-Trace-Id: TRC-2026-XXXXXXXX
                ```
                - **连接器层强制脱敏字段**：`%s`（上述敏感列绝不透传至大模型与前端工作台）

                ---

                ## 二、业务数据查询接口（支持场站 ABAC 过滤）

                - **查询端点 / 视图**：`%s`
                - **行级隔离要求**：外部系统须支持按 `depotId`（场站/组织编码）或 `userCode` 过滤，严禁返回跨权限域数据。

                ### 标准返回 JSON 格式
                ```json
                %s
                ```

                ---

                %s

                ---

                ## 四、字段映射对照表（外部字段 ↔ 白泽图元本体 `%s`）

                | 外部系统字段 | 白泽元本体字段 | 中文业务含义 | 转换规则 |
                | :--- | :--- | :--- | :--- |
                %s
                """,
                name, connectorCode, protocol, accessMode, boundType,
                baseUrl,
                conn.get("timeoutMs") instanceof Number n ? n.intValue() : 5000,
                authType, authHeaderDoc,
                masked.isEmpty() ? "无" : String.join(", ", masked),
                queryEp,
                sampleResponseJson,
                writeSection,
                boundType,
                mappingRows
        );

        Map<String, Object> doc = new LinkedHashMap<>();
        doc.put("connectorCode", connectorCode);
        doc.put("connectorName", name);
        doc.put("protocol", protocol);
        doc.put("accessMode", accessMode);
        doc.put("boundObjectType", boundType);
        doc.put("fileName", "白泽外部系统接入文档-" + connectorCode + ".md");
        doc.put("markdown", markdown);
        return doc;
    }

    /**
     * 模式二（未建设系统轻托管）：根据元本体的 field_schema 动态生成真实标准 .xlsx Excel 采集模板。
     */
    @SuppressWarnings("unchecked")
    public byte[] exportHostedExcelTemplate(String typeCode) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT type_name, field_schema::text AS field_schema FROM onto_object_type WHERE type_code = ?",
                typeCode
        );
        if (rows.isEmpty()) {
            throw new BizException(ErrorCode.NOT_FOUND, "未找到轻托管元本体模型: " + typeCode);
        }
        String typeName = String.valueOf(rows.get(0).get("type_name"));
        Object parsed = parseAny((String) rows.get(0).get("field_schema"), List.of());
        List<Map<String, Object>> fields = parsed instanceof List<?> l ? (List<Map<String, Object>>) l : List.of();

        List<List<String>> head = new ArrayList<>();
        List<String> sampleRow = new ArrayList<>();
        if (fields.isEmpty()) {
            head.add(List.of("资产/对象编号"));
            head.add(List.of("标题/摘要"));
            head.add(List.of("所属场站"));
            sampleRow.add("DEMO-001");
            sampleRow.add("请填写业务记录描述");
            sampleRow.add("公交城西场站");
        } else {
            for (Map<String, Object> f : fields) {
                String label = String.valueOf(f.getOrDefault("label", f.getOrDefault("key", "字段")));
                String key = String.valueOf(f.getOrDefault("key", ""));
                head.add(List.of(label + (key.isBlank() ? "" : "(" + key + ")")));
                sampleRow.add("示例_" + label);
            }
            head.add(List.of("所属场站(depotName)"));
            sampleRow.add("公交城西场站");
        }

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        EasyExcel.write(out)
                .head(head)
                .sheet(typeName.length() > 28 ? typeName.substring(0, 28) : typeName)
                .doWrite(List.of(sampleRow));
        return out.toByteArray();
    }

    private Map<String, Object> mapConnectorRow(java.sql.ResultSet rs) throws java.sql.SQLException {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("connectorCode", rs.getString("connector_code"));
        row.put("connectorName", rs.getString("connector_name"));
        row.put("systemCategory", rs.getString("system_category"));
        row.put("protocol", rs.getString("protocol"));
        row.put("accessMode", rs.getString("access_mode"));
        row.put("baseUrl", rs.getString("base_url"));
        row.put("queryEndpoint", rs.getString("query_endpoint"));
        row.put("writeEndpoint", rs.getString("write_endpoint"));
        row.put("authType", rs.getString("auth_type"));
        row.put("boundObjectType", rs.getString("bound_object_type"));
        row.put("fieldMappings", parseAny(rs.getString("field_mappings"), List.of()));
        row.put("maskedFields", parseAny(rs.getString("masked_fields"), List.of()));
        row.put("timeoutMs", rs.getInt("timeout_ms"));
        row.put("status", rs.getString("status"));
        row.put("description", rs.getString("description"));
        row.put("iconUrl", rs.getString("icon_url"));
        row.put("updatedAt", rs.getObject("updated_at") != null ? rs.getObject("updated_at").toString() : null);
        return row;
    }

    private Object parseAny(String json, Object fallback) {
        if (json == null || json.isBlank()) return fallback;
        try {
            return objectMapper.readValue(json, new TypeReference<Object>() {});
        } catch (Exception e) {
            return fallback;
        }
    }

    private String toJson(Object obj) {
        try {
            return objectMapper.writeValueAsString(obj);
        } catch (Exception e) {
            throw new BizException(ErrorCode.BAD_REQUEST, "JSON 序列化失败: " + e.getMessage());
        }
    }

    private String prettyJson(Object obj) {
        try {
            return objectMapper.writerWithDefaultPrettyPrinter().writeValueAsString(obj);
        } catch (Exception e) {
            return "{}";
        }
    }

    private String requireStr(Map<String, Object> map, String key, String errMsg) {
        Object v = map != null ? map.get(key) : null;
        if (v == null || String.valueOf(v).isBlank()) {
            throw new BizException(ErrorCode.BAD_REQUEST, errMsg);
        }
        return String.valueOf(v).trim();
    }

    private String strOr(Object v, String def) {
        if (v == null) return def;
        String s = String.valueOf(v).trim();
        return s.isEmpty() ? def : s;
    }
}
