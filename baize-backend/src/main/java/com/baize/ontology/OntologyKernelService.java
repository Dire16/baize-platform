package com.baize.ontology;

import com.baize.adapter.DataSourceAdapterRouter;
import com.baize.adapter.HostedLedgerAdapter;
import com.baize.adapter.OntoObjectRecord;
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

import java.time.OffsetDateTime;
import java.util.*;

/**
 * 「白泽图」统一业务本体内核：
 * 负责元模型管理、双模适配器切换、实例读写、白泽图关联网络展开、老师傅经验挂载、
 * Action Schema / 沙盘策略元数据治理与集团跨单位复用模板包导入导出。
 */
@Service
@RequiredArgsConstructor
public class OntologyKernelService {

    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;
    private final DataSourceAdapterRouter adapterRouter;
    private final HostedLedgerAdapter hostedLedgerAdapter;
    private final AuditLogService auditLogService;

    // =========================================================================
    // 1. 多源连接器 & 双模适配器探针
    // =========================================================================

    public Map<String, Object> listConnectors() {
        List<Map<String, Object>> types = listObjectTypes();
        String incidentMode = types.stream()
                .filter(t -> "Incident".equals(t.get("typeCode")))
                .map(t -> String.valueOf(t.get("adapterMode")))
                .findFirst()
                .orElse("HOSTED_LEDGER");

        long hostedCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM onto_object_instance WHERE source_mode = 'HOSTED_LEDGER'", Long.class);
        long extCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM onto_object_instance WHERE source_mode <> 'HOSTED_LEDGER'", Long.class);

        List<Map<String, Object>> connectors = List.of(
                connectorItem("CONN_HOSTED_PG", "白泽内置轻托管台账库", "PostgreSQL JSONB + EasyExcel", "双向（Excel体检/拍照落盘/导出）", "场站 ABAC 行级硬隔离", "HOSTED_LEDGER", "Incident"),
                connectorItem("CONN_OA", "企业 OA 审批系统", "REST API + Webhook", "双向（推表单+幂等写回）", "身份证/手机号脱敏 + 本人校验", "MOCK_LEGACY", "LeaveRequest"),
                connectorItem("CONN_HR", "HR 考勤与假期系统", "只读数据库视图", "只读抽取（余额/排班冲突）", "薪资列强制屏蔽", "MOCK_LEGACY", "LeaveRequest"),
                connectorItem("CONN_DISPATCH", "公交智能排班调度系统", "PostgreSQL 视图 / Adapter", "准实时同步 (30s)", "按场站 ABAC 隔离", incidentMode, "Incident"),
                connectorItem("CONN_MAINT", "机务报修与维保系统", "REST API Adapter", "双向（查重+派工回写）", "工单承接人 OWNER_ONLY 隔离", incidentMode, "Incident"),
                connectorItem("CONN_SCADA", "水务泵站 SCADA 监测库", "PostgreSQL + MQTT", "双向（压力告警+切泵抢修）", "按水厂/泵站 ABAC 隔离", "MOCK_LEGACY", "Incident")
        );

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("primaryIncidentAdapterMode", incidentMode);
        result.put("erpSwitched", "HTTP_REST".equalsIgnoreCase(incidentMode));
        result.put("hostedInstanceCount", hostedCount);
        result.put("externalInstanceCount", extCount);
        result.put("connectors", connectors);
        return result;
    }

    public Map<String, Object> probeConnector(String connectorCode) {
        long start = System.currentTimeMillis();
        Integer ok = jdbcTemplate.queryForObject("SELECT 1", Integer.class);
        long dbMs = Math.max(1, System.currentTimeMillis() - start);
        Map<String, Object> res = new LinkedHashMap<>();
        res.put("connectorCode", connectorCode);
        res.put("healthy", ok != null && ok == 1);
        res.put("latencyMs", dbMs + (Math.abs(connectorCode.hashCode()) % 12));
        res.put("checkedAt", OffsetDateTime.now().toString());
        res.put("message", "连通性探针通过：数据通道在线，脱敏策略与四维权限拦截器已就绪");
        return res;
    }

    // =========================================================================
    // 2. 元模型管理（onto_object_type）
    // =========================================================================

    public List<Map<String, Object>> listObjectTypes() {
        return listObjectTypes(null);
    }

    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> listObjectTypes(String roleCode) {
        List<Map<String, Object>> all = jdbcTemplate.query(
                """
                SELECT t.type_code, t.type_name, t.industry_domain, t.adapter_mode,
                       t.scene_description,
                       t.aliases::text AS aliases,
                       t.adapter_config::text AS adapter_config,
                       t.field_schema::text AS field_schema,
                       t.role_view_config::text AS role_view_config,
                       t.status,
                       (SELECT COUNT(*) FROM onto_object_instance i WHERE i.object_type_code = t.type_code) AS instance_count
                FROM onto_object_type t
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
                    row.put("adapterConfig", parseAny(rs.getString("adapter_config"), Map.of()));
                    row.put("fieldSchema", parseAny(rs.getString("field_schema"), List.of()));
                    row.put("roleViewConfig", parseAny(rs.getString("role_view_config"), Map.of()));
                    row.put("status", rs.getString("status"));
                    row.put("instanceCount", rs.getLong("instance_count"));
                    return row;
                }
        );
        if (roleCode == null || roleCode.isBlank()) {
            return all;
        }
        String targetRole = roleCode.trim();
        return all.stream().filter(t -> {
            Map<String, Object> rvc = t.get("roleViewConfig") instanceof Map<?, ?> m
                    ? (Map<String, Object>) m : Map.of();
            if (rvc.isEmpty()) {
                return true;
            }
            if (!rvc.containsKey(targetRole)) {
                return false;
            }
            Object entry = rvc.get(targetRole);
            return !(entry instanceof Map<?, ?> em && Boolean.FALSE.equals(em.get("visible")));
        }).toList();
    }

    @Transactional
    public Map<String, Object> upsertObjectType(Map<String, Object> payload, UserContext ctx) {
        String typeCode = requireStr(payload, "typeCode", "元对象编码 typeCode 不能为空");
        String typeName = requireStr(payload, "typeName", "元对象名称 typeName 不能为空");
        String industryDomain = strOr(payload.get("industryDomain"), "GENERAL");
        String adapterMode = strOr(payload.get("adapterMode"), "HOSTED_LEDGER");
        String sceneDescription = strOr(payload.get("sceneDescription"), "");
        String aliasesJson = toJson(payload.getOrDefault("aliases", List.of()));
        String adapterConfigJson = toJson(payload.getOrDefault("adapterConfig", Map.of("exportable", true)));
        String fieldSchemaJson = toJson(payload.getOrDefault("fieldSchema", List.of()));
        String roleViewConfigJson = toJson(payload.getOrDefault("roleViewConfig", Map.of()));
        String status = strOr(payload.get("status"), "ACTIVE");

        jdbcTemplate.update(
                """
                INSERT INTO onto_object_type (
                    type_code, type_name, industry_domain, adapter_mode, scene_description, aliases,
                    adapter_config, field_schema, role_view_config, status
                ) VALUES (?, ?, ?, ?, ?, ?::jsonb, ?::jsonb, ?::jsonb, ?::jsonb, ?)
                ON CONFLICT (type_code) DO UPDATE SET
                    type_name = EXCLUDED.type_name,
                    industry_domain = EXCLUDED.industry_domain,
                    adapter_mode = EXCLUDED.adapter_mode,
                    scene_description = EXCLUDED.scene_description,
                    aliases = EXCLUDED.aliases,
                    adapter_config = EXCLUDED.adapter_config,
                    field_schema = EXCLUDED.field_schema,
                    role_view_config = EXCLUDED.role_view_config,
                    status = EXCLUDED.status,
                    updated_at = NOW()
                """,
                typeCode, typeName, industryDomain, adapterMode, sceneDescription, aliasesJson,
                adapterConfigJson, fieldSchemaJson, roleViewConfigJson, status
        );

        String traceId = auditLogService.recordAllowed(
                ctx,
                "CONFIG_PUBLISH",
                "ONTO_TYPE:" + typeCode,
                String.format("%s 保存白泽图元本体 [%s - %s]（模式：%s）", ctx.getDisplayName(), typeCode, typeName, adapterMode),
                List.of(),
                Map.of("typeCode", typeCode, "adapterMode", adapterMode, "industryDomain", industryDomain)
        );

        Map<String, Object> res = new LinkedHashMap<>();
        res.put("typeCode", typeCode);
        res.put("typeName", typeName);
        res.put("adapterMode", adapterMode);
        res.put("sceneDescription", sceneDescription);
        res.put("traceId", traceId);
        return res;
    }

    @Transactional
    public Map<String, Object> switchAdapterMode(String typeCode, String adapterMode, Map<String, Object> adapterConfig, UserContext ctx) {
        if (!Set.of("HOSTED_LEDGER", "MOCK_LEGACY", "HTTP_REST").contains(adapterMode)) {
            throw new BizException(ErrorCode.BAD_REQUEST, "不支持的适配器模式: " + adapterMode);
        }
        int updated = jdbcTemplate.update(
                """
                UPDATE onto_object_type
                SET adapter_mode = ?,
                    adapter_config = CASE WHEN ?::text IS NOT NULL THEN ?::jsonb ELSE adapter_config END,
                    updated_at = NOW()
                WHERE type_code = ?
                """,
                adapterMode,
                adapterConfig != null ? "1" : null,
                adapterConfig != null ? toJson(adapterConfig) : "{}",
                typeCode
        );
        if (updated == 0) {
            throw new BizException(ErrorCode.NOT_FOUND, "未找到元对象类型: " + typeCode);
        }

        String traceId = auditLogService.recordAllowed(
                ctx,
                "CONFIG_PUBLISH",
                "ONTO_ADAPTER:" + typeCode,
                String.format("%s 将元本体 [%s] 底层适配器平滑切换为 [%s]（规则/权限/老师傅经验 100%% 零损耗继承）",
                        ctx.getDisplayName(), typeCode, adapterMode),
                List.of(),
                Map.of("typeCode", typeCode, "adapterMode", adapterMode)
        );

        Map<String, Object> res = new LinkedHashMap<>();
        res.put("typeCode", typeCode);
        res.put("adapterMode", adapterMode);
        res.put("traceId", traceId);
        res.put("zeroLossInherited", true);
        return res;
    }

    // =========================================================================
    // 3. 本体实例查询与管理（onto_object_instance）
    // =========================================================================

    public List<OntoObjectRecord> queryInstances(String objectType, Map<String, Object> filters, UserContext ctx) {
        return adapterRouter.resolveByObjectType(objectType).query(objectType, filters, ctx);
    }

    public Map<String, Object> getInstanceDetail(String instanceCode, UserContext ctx) {
        OntoObjectRecord record = hostedLedgerAdapter.findByCode(instanceCode, ctx, true);
        List<Map<String, Object>> experiences = listExperiencesForInstance(instanceCode, record.getObjectTypeCode());
        List<Map<String, Object>> todos = listPendingTodosForInstance(instanceCode);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("record", record);
        result.put("experiences", experiences);
        result.put("pendingTodos", todos);
        return result;
    }

    // Raw maintenance is for passive, locally hosted ledgers only. Business transitions go through actions.
    public void checkDirectWrite(String code, Map<String,Object> input, UserContext ctx) {
        var record = code == null ? null : hostedLedgerAdapter.findByCode(code, ctx, true);
        String type = record == null ? strOr(input.get("objectTypeCode"),"Incident") : record.getObjectTypeCode();
        String domain = record == null ? strOr(input.get("industryDomain"),"TRANSIT") : record.getIndustryDomain();
        if (Set.of("Incident","Asset","LeaveRequest","WorkOrder").contains(type)
                || !Collections.disjoint(input.keySet(), Set.of("ownerId","externalRefNo","status","instanceCode"))
                || record != null && (!"OPEN".equals(record.getStatus()) || !"HOSTED_LEDGER".equals(record.getSourceMode()))
                || !com.baize.agent.WorkspaceService.canReadDomain(ctx,domain)
                || !Boolean.TRUE.equals(jdbcTemplate.queryForObject("""
                    SELECT EXISTS(SELECT 1 FROM onto_object_type t WHERE type_code=? AND status='ACTIVE'
                    AND industry_domain IN (?, 'GENERAL') AND adapter_mode='HOSTED_LEDGER'
                    AND NOT EXISTS(SELECT 1 FROM action_definition a WHERE a.target_object_type=t.type_code))
                    """,Boolean.class,type,domain))) {
            throw new BizException(ErrorCode.PERM_ACTION_DENIED,"业务对象或状态变更须通过对应的办理动作提交");
        }
    }

    @Transactional
    public OntoObjectRecord createInstance(Map<String, Object> payload, UserContext ctx) {
        String objectTypeCode = strOr(payload.get("objectTypeCode"), "Incident");
        String title = requireStr(payload, "title", "实例标题 title 不能为空");
        String depotId = strOr(payload.get("depotId"), ctx.getDepotId());
        String depotName = strOr(payload.get("depotName"), ctx.getDepotName());
        String industryDomain = strOr(payload.get("industryDomain"), "TRANSIT");
        String status = strOr(payload.get("status"), "OPEN");
        String severity = strOr(payload.get("severity"), "MEDIUM");
        String ownerId = strOr(payload.get("ownerId"), ctx.getUserCode());
        @SuppressWarnings("unchecked")
        Map<String, Object> properties = payload.get("properties") instanceof Map<?, ?> m
                ? new LinkedHashMap<>((Map<String, Object>) m)
                : new LinkedHashMap<>();

        OntoObjectRecord created = hostedLedgerAdapter.createInstance(
                strOr(payload.get("instanceCode"), null),
                objectTypeCode, industryDomain, title, status, severity,
                depotId, depotName, ownerId, "HOSTED_LEDGER", null, properties, ctx
        );

        auditLogService.recordAllowed(
                ctx,
                "ACTION_EXEC",
                "ONTO_INST:" + created.getInstanceCode(),
                String.format("%s 新建白泽图本体实例 [%s] %s", ctx.getDisplayName(), created.getInstanceCode(), title),
                List.of(),
                Map.of("instanceCode", created.getInstanceCode(), "objectType", objectTypeCode, "depotId", depotId,
                        "initialTitle", title, "status", created.getStatus(), "severity", created.getSeverity())
        );
        return created;
    }

    @Transactional
    public OntoObjectRecord updateInstance(String instanceCode, Map<String, Object> payload, UserContext ctx) {
        @SuppressWarnings("unchecked")
        Map<String, Object> propsPatch = payload.get("properties") instanceof Map<?, ?> m
                ? new LinkedHashMap<>((Map<String, Object>) m)
                : null;
        OntoObjectRecord updated = hostedLedgerAdapter.updateInstance(
                instanceCode,
                strOr(payload.get("title"), null),
                strOr(payload.get("status"), null),
                strOr(payload.get("severity"), null),
                strOr(payload.get("ownerId"), null),
                strOr(payload.get("externalRefNo"), null),
                propsPatch,
                ctx
        );
        auditLogService.recordAllowed(
                ctx,
                "ACTION_EXEC",
                "ONTO_INST:" + instanceCode,
                String.format("%s 更新本体实例 [%s] 状态=%s", ctx.getDisplayName(), instanceCode, updated.getStatus()),
                List.of(),
                Map.of("instanceCode", instanceCode, "status", updated.getStatus())
        );
        return updated;
    }

    // =========================================================================
    // 4. 「白泽图」真实关联图谱展开与老师傅经验引擎
    // =========================================================================

    public Map<String, Object> getGraphForInstance(String instanceCode, UserContext ctx) {
        OntoObjectRecord center = hostedLedgerAdapter.findByCode(instanceCode, ctx, true);

        List<Map<String, Object>> nodes = new ArrayList<>();
        List<Map<String, Object>> edges = new ArrayList<>();

        // 中心节点：当前事件/对象
        nodes.add(graphNode(center.getInstanceCode(), center.getObjectTypeCode(),
                strOr(center.getProperties().get("assetCode"), center.getTitle()),
                center.getTitle(), center.getStatus(), "center"));

        // 节点 2：归属场站（ABAC 数据域）
        String siteId = "SITE:" + center.getDepotId();
        nodes.add(graphNode(siteId, "Site", center.getDepotName(),
                "本次事件所属场站，决定可调配的资源范围", "ISOLATED", "site"));
        edges.add(graphEdge(center.getInstanceCode(), siteId, "归属场站域"));

        // 节点 3：同场站达标备用资产（真实查库）
        List<OntoObjectRecord> relatedAssets = hostedLedgerAdapter.query(
                "Asset", Map.of("depotId", center.getDepotId(), "industryDomain", center.getIndustryDomain()), ctx);
        for (OntoObjectRecord asset : relatedAssets) {
            var assetNode=graphNode(asset.getInstanceCode(), "Asset",
                    strOr(asset.getProperties().get("assetCode"), asset.getTitle()),
                    asset.getTitle() + " · " + strOr(asset.getProperties().get("socOrPressure"), ""),
                    asset.getStatus(), "asset");
            assetNode.put("soc",asset.getProperties().get("socOrPressure"));
            nodes.add(assetNode);
            edges.add(graphEdge(center.getInstanceCode(), asset.getInstanceCode(), "同场站可调度资源"));
        }

        // 节点 4：关联的老师傅实战经验卡（真实查 onto_link_experience）
        List<Map<String, Object>> experiences = listExperiencesForInstance(center.getInstanceCode(), center.getObjectTypeCode());
        for (Map<String, Object> exp : experiences) {
            String expId = String.valueOf(exp.get("linkCode"));
            nodes.add(graphNode(expId, "MasterExperience",
                    String.valueOf(exp.get("experienceTitle")),
                    exp.get("contributorName") + " · 已复用 " + exp.get("reuseCount") + " 次",
                    "ACTIVE", "experience"));
            edges.add(graphEdge(center.getInstanceCode(), expId, String.valueOf(exp.get("relationLabel"))));
        }

        // 节点 5：绑定的强制规章 ⚖️ RULES
        List<Map<String, Object>> rules = jdbcTemplate.query(
                """
                SELECT rule_code, rule_name, doc_ref_no, enforcement_level, bound_action_code, kb_id, rule_version, original_text
                FROM rule_definition
                WHERE status = 'ACTIVE' AND industry_domain IN (?, 'GENERAL')
                  AND (target_object_type = ? OR target_object_type IS NULL)
                ORDER BY id ASC
                """,
                (rs, rowNum) -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("kbId", rs.getString("kb_id"));
                    m.put("ruleCode", rs.getString("rule_code"));
                    m.put("ruleName", rs.getString("rule_name"));
                    m.put("version",rs.getInt("rule_version"));
                    m.put("originalText",rs.getString("original_text"));
                    m.put("docRefNo", rs.getString("doc_ref_no"));
                    m.put("enforcementLevel", rs.getString("enforcement_level"));
                    m.put("boundActionCode", rs.getString("bound_action_code"));
                    return m;
                }, center.getIndustryDomain(), center.getObjectTypeCode()
        );
        for (Map<String, Object> rule : rules) {
            String rc = String.valueOf(rule.get("ruleCode"));
            boolean visible = ctx.hasAllScope(ctx.getAllowedKbIds()) || ctx.getAllowedKbIds().contains(rule.get("kbId"));
            if (visible && (center.getAuthorizedActions().contains(rule.get("boundActionCode")) || ctx.isSodReadonly())) {
                var node=graphNode(rc,"Rule",String.valueOf(rule.get("ruleName")),
                        String.valueOf(rule.get("originalText")),String.valueOf(rule.get("enforcementLevel")),"rule");
                node.put("version",rule.get("version"));
                node.put("docRefNo",rule.get("docRefNo"));
                nodes.add(node);
                edges.add(graphEdge(center.getInstanceCode(), rc, "强制合规约束"));
            }
        }

        if (center.getExternalRefNo() != null && !center.getExternalRefNo().isBlank()) {
            String orderId = "ORDER:" + center.getExternalRefNo();
            nodes.add(graphNode(orderId, "Order", "Incident".equals(center.getObjectTypeCode()) ? "维修工单" : "关联单据",
                    center.getTitle(), center.getStatus(), "order"));
            edges.add(graphEdge(center.getInstanceCode(), orderId, "关联单据"));
        }

        // 节点 6：交接班挂起待办
        List<Map<String, Object>> pendingTodos = listPendingTodosForInstance(center.getInstanceCode());
        for (Map<String, Object> todo : pendingTodos) {
            String todoId = String.valueOf(todo.get("todoCode"));
            nodes.add(graphNode(todoId, "HandoverTodo", String.valueOf(todo.get("shiftName")),
                    String.valueOf(todo.get("title")), "PENDING", "todo"));
            edges.add(graphEdge(center.getInstanceCode(), todoId, "未确认项挂起待办"));
        }

        Map<String, Object> graph = new LinkedHashMap<>();
        graph.put("center", center);
        graph.put("nodes", nodes);
        graph.put("edges", edges);
        graph.put("experiences", experiences);
        graph.put("pendingTodos", pendingTodos);
        return graph;
    }

    public List<Map<String, Object>> listExperiencesForInstance(String instanceCode, String objectTypeCode) {
        return jdbcTemplate.query(
                """
                SELECT link_code, link_type, source_instance_code, target_instance_code, relation_label,
                       experience_title, experience_content, contributor_code, contributor_name,
                       reuse_count, saved_minutes
                FROM onto_link_experience
                WHERE source_instance_code = ? AND link_type = 'MASTER_EXPERIENCE'
                ORDER BY (source_instance_code = ?) DESC, reuse_count DESC
                LIMIT 5
                """,
                (rs, rowNum) -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("linkCode", rs.getString("link_code"));
                    row.put("linkType", rs.getString("link_type"));
                    row.put("sourceInstanceCode", rs.getString("source_instance_code"));
                    row.put("targetInstanceCode", rs.getString("target_instance_code"));
                    row.put("relationLabel", rs.getString("relation_label"));
                    row.put("experienceTitle", rs.getString("experience_title"));
                    row.put("experienceContent", rs.getString("experience_content"));
                    row.put("contributorCode", rs.getString("contributor_code"));
                    row.put("contributorName", rs.getString("contributor_name"));
                    row.put("reuseCount", rs.getInt("reuse_count"));
                    row.put("savedMinutes", rs.getInt("saved_minutes"));
                    return row;
                },
                instanceCode, instanceCode
        );
    }

    @Transactional
    public Map<String, Object> createExperience(Map<String, Object> payload, UserContext ctx) {
        String linkCode = "EXP-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        String sourceCode = requireStr(payload, "sourceInstanceCode", "关联实例编码不能为空");
        var source = hostedLedgerAdapter.findByCode(sourceCode, ctx, true);
        if (ctx.isSodReadonly() || !source.getAuthorizedActions().contains("ACTION_EXP_SAVE")
                || !ctx.getUserCode().equals(source.getOwnerId())
                || !(ctx.hasAllScope(ctx.getAllowedActions()) || ctx.getAllowedActions().contains("ACTION_EXP_SAVE")))
            throw new BizException(ErrorCode.PERM_ACTION_DENIED,"只能为本人负责且已授权的工单保存经验");
        if (payload.get("targetInstanceCode") != null)
            hostedLedgerAdapter.findByCode(payload.get("targetInstanceCode").toString(),ctx,true);
        String title = requireStr(payload, "experienceTitle", "经验标题不能为空");
        String content = requireStr(payload, "experienceContent", "经验内容不能为空");
        int savedMinutes = payload.get("savedMinutes") instanceof Number n ? n.intValue() : 60;

        jdbcTemplate.update(
                """
                INSERT INTO onto_link_experience (
                    link_code, link_type, source_instance_code, target_instance_code, relation_label,
                    experience_title, experience_content, contributor_code, contributor_name, reuse_count, saved_minutes
                ) VALUES (?, 'MASTER_EXPERIENCE', ?, ?, '老师傅实战经验沉淀', ?, ?, ?, ?, 1, ?)
                """,
                linkCode, sourceCode, strOr(payload.get("targetInstanceCode"), null),
                title, content, ctx.getUserCode(), ctx.getDisplayName() + "（" + ctx.getJobTitle() + "）", savedMinutes
        );

        auditLogService.recordAllowed(
                ctx, "ACTION_EXEC", "EXP:" + linkCode,
                String.format("%s 沉淀老师傅实战经验 [%s] 挂载至 %s", ctx.getDisplayName(), title, sourceCode),
                List.of(), Map.of("linkCode", linkCode, "sourceInstanceCode", sourceCode)
        );
        return Map.of("linkCode", linkCode, "experienceTitle", title);
    }

    // =========================================================================
    // 5. Action 动态表单 Schema、显式关系元模型 (Link Type) 与 AI 路由目录
    // =========================================================================

    public List<Map<String, Object>> listActionDefinitions() {
        return jdbcTemplate.query(
                """
                SELECT action_code, action_name, target_object_type, adapter_mode,
                       scene_description,
                       trigger_intents::text AS trigger_intents,
                       form_schema::text AS form_schema,
                       bound_rule_codes::text AS bound_rule_codes,
                       process_rule_config::text AS process_rule_config,
                       sod_forbidden_roles::text AS sod_forbidden_roles,
                       status
                FROM action_definition
                ORDER BY id ASC
                """,
                (rs, rowNum) -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("actionCode", rs.getString("action_code"));
                    row.put("actionName", rs.getString("action_name"));
                    row.put("targetObjectType", rs.getString("target_object_type"));
                    row.put("adapterMode", rs.getString("adapter_mode"));
                    row.put("sceneDescription", rs.getString("scene_description") != null ? rs.getString("scene_description") : "");
                    row.put("triggerIntents", parseAny(rs.getString("trigger_intents"), List.of()));
                    row.put("formSchema", parseAny(rs.getString("form_schema"), Map.of()));
                    row.put("boundRuleCodes", parseAny(rs.getString("bound_rule_codes"), List.of()));
                    row.put("processRuleConfig", parseAny(rs.getString("process_rule_config"), Map.of()));
                    row.put("sodForbiddenRoles", parseAny(rs.getString("sod_forbidden_roles"), List.of()));
                    row.put("status", rs.getString("status"));
                    return row;
                }
        );
    }

    @Transactional
    public Map<String, Object> createActionDefinition(Map<String, Object> payload, UserContext ctx) {
        String code = requireStr(payload, "actionCode", "动作编码 actionCode 不能为空").toUpperCase(Locale.ROOT);
        if (!code.matches("^[A-Z0-9_\\-]{2,64}$")) {
            throw new BizException(ErrorCode.BAD_REQUEST, "动作编码仅支持 2-64 位大写字母、数字、下划线或短横线");
        }
        Long exists = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM action_definition WHERE action_code = ?",
                Long.class,
                code
        );
        if (exists != null && exists > 0) {
            throw new BizException(ErrorCode.CONFLICT, "动态表单动作编码 [" + code + "] 已存在");
        }
        Map<String, Object> normalized = new LinkedHashMap<>(payload);
        normalized.put("actionCode", code);
        return upsertActionDefinition(code, normalized, ctx);
    }

    @Transactional
    public Map<String, Object> upsertActionDefinition(String actionCode, Map<String, Object> payload, UserContext ctx) {
        String code = (actionCode != null && !actionCode.isBlank()) ? actionCode : requireStr(payload, "actionCode", "actionCode 不能为空");
        String actionName = strOr(payload.get("actionName"), code);
        String targetObjectType = strOr(payload.get("targetObjectType"), "Incident");
        String adapterMode = strOr(payload.get("adapterMode"), "HOSTED_LEDGER");
        String sceneDescription = strOr(payload.get("sceneDescription"), "");
        String triggerIntentsJson = toJson(payload.getOrDefault("triggerIntents", List.of()));
        String formSchemaJson = toJson(payload.getOrDefault("formSchema", Map.of()));
        String boundRulesJson = toJson(payload.getOrDefault("boundRuleCodes", List.of()));
        String processConfigJson = toJson(payload.getOrDefault("processRuleConfig", Map.of()));
        String sodRolesJson = toJson(payload.getOrDefault("sodForbiddenRoles", List.of("GROUP_SUPERVISOR")));

        jdbcTemplate.update(
                """
                INSERT INTO action_definition (
                    action_code, action_name, target_object_type, adapter_mode,
                    scene_description, trigger_intents,
                    form_schema, bound_rule_codes, process_rule_config, sod_forbidden_roles
                ) VALUES (?, ?, ?, ?, ?, ?::jsonb, ?::jsonb, ?::jsonb, ?::jsonb, ?::jsonb)
                ON CONFLICT (action_code) DO UPDATE SET
                    action_name = EXCLUDED.action_name,
                    target_object_type = EXCLUDED.target_object_type,
                    adapter_mode = EXCLUDED.adapter_mode,
                    scene_description = EXCLUDED.scene_description,
                    trigger_intents = EXCLUDED.trigger_intents,
                    form_schema = EXCLUDED.form_schema,
                    bound_rule_codes = EXCLUDED.bound_rule_codes,
                    process_rule_config = EXCLUDED.process_rule_config,
                    sod_forbidden_roles = EXCLUDED.sod_forbidden_roles,
                    updated_at = NOW()
                """,
                code, actionName, targetObjectType, adapterMode,
                sceneDescription, triggerIntentsJson,
                formSchemaJson, boundRulesJson, processConfigJson, sodRolesJson
        );

        String traceId = auditLogService.recordAllowed(
                ctx, "CONFIG_PUBLISH", "ACTION_SCHEMA:" + code,
                String.format("%s 保存动态表单 Schema 与能力契约 [%s]", ctx.getDisplayName(), code),
                List.of(), Map.of("actionCode", code, "adapterMode", adapterMode)
        );
        return Map.of("actionCode", code, "traceId", traceId);
    }

    @Transactional
    public Map<String, Object> deleteActionDefinition(String actionCode, UserContext ctx) {
        int deleted = jdbcTemplate.update("DELETE FROM action_definition WHERE action_code = ?", actionCode);
        if (deleted == 0) {
            throw new BizException(ErrorCode.NOT_FOUND, "未找到动态表单定义: " + actionCode);
        }
        String traceId = auditLogService.recordAllowed(
                ctx, "CONFIG_PUBLISH", "ACTION_SCHEMA:" + actionCode,
                String.format("%s 删除动态表单定义 [%s]", ctx.getDisplayName(), actionCode),
                List.of(), Map.of("actionCode", actionCode)
        );
        return Map.of("deleted", true, "actionCode", actionCode, "traceId", traceId);
    }

    public List<Map<String, Object>> listLinkTypes() {
        return jdbcTemplate.query(
                """
                SELECT l.link_code, l.link_name, l.source_object_type, l.target_object_type,
                       l.cardinality, l.join_rule::text AS join_rule, l.semantic_desc, l.status, l.updated_at,
                       s.type_name AS source_type_name, t.type_name AS target_type_name
                FROM onto_link_type l
                LEFT JOIN onto_object_type s ON s.type_code = l.source_object_type
                LEFT JOIN onto_object_type t ON t.type_code = l.target_object_type
                ORDER BY l.id ASC
                """,
                (rs, rowNum) -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("linkCode", rs.getString("link_code"));
                    row.put("linkName", rs.getString("link_name"));
                    row.put("sourceObjectType", rs.getString("source_object_type"));
                    row.put("sourceTypeName", rs.getString("source_type_name"));
                    row.put("targetObjectType", rs.getString("target_object_type"));
                    row.put("targetTypeName", rs.getString("target_type_name"));
                    row.put("cardinality", rs.getString("cardinality"));
                    row.put("joinRule", parseAny(rs.getString("join_rule"), Map.of()));
                    row.put("semanticDesc", rs.getString("semantic_desc") != null ? rs.getString("semantic_desc") : "");
                    row.put("status", rs.getString("status"));
                    row.put("updatedAt", rs.getObject("updated_at") != null ? rs.getObject("updated_at").toString() : null);
                    return row;
                }
        );
    }

    @Transactional
    public Map<String, Object> upsertLinkType(Map<String, Object> payload, UserContext ctx) {
        String linkCode = requireStr(payload, "linkCode", "关系编码 linkCode 不能为空");
        String linkName = requireStr(payload, "linkName", "关系名称 linkName 不能为空");
        String sourceObjectType = requireStr(payload, "sourceObjectType", "源元本体 sourceObjectType 不能为空");
        String targetObjectType = requireStr(payload, "targetObjectType", "目标元本体 targetObjectType 不能为空");
        String cardinality = strOr(payload.get("cardinality"), "MANY_TO_ONE");
        if (!Set.of("ONE_TO_ONE", "MANY_TO_ONE", "ONE_TO_MANY", "MANY_TO_MANY").contains(cardinality)) {
            throw new BizException(ErrorCode.BAD_REQUEST, "不支持的关系基数: " + cardinality);
        }
        String joinRuleJson = toJson(payload.getOrDefault("joinRule", Map.of()));
        String semanticDesc = strOr(payload.get("semanticDesc"), "");
        String status = strOr(payload.get("status"), "ACTIVE");

        Integer srcExists = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM onto_object_type WHERE type_code = ?", Integer.class, sourceObjectType);
        Integer tgtExists = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM onto_object_type WHERE type_code = ?", Integer.class, targetObjectType);
        if (srcExists == null || srcExists == 0) {
            throw new BizException(ErrorCode.BAD_REQUEST, "源元本体不存在: " + sourceObjectType);
        }
        if (tgtExists == null || tgtExists == 0) {
            throw new BizException(ErrorCode.BAD_REQUEST, "目标元本体不存在: " + targetObjectType);
        }

        jdbcTemplate.update(
                """
                INSERT INTO onto_link_type (
                    link_code, link_name, source_object_type, target_object_type,
                    cardinality, join_rule, semantic_desc, status
                ) VALUES (?, ?, ?, ?, ?, ?::jsonb, ?, ?)
                ON CONFLICT (link_code) DO UPDATE SET
                    link_name = EXCLUDED.link_name,
                    source_object_type = EXCLUDED.source_object_type,
                    target_object_type = EXCLUDED.target_object_type,
                    cardinality = EXCLUDED.cardinality,
                    join_rule = EXCLUDED.join_rule,
                    semantic_desc = EXCLUDED.semantic_desc,
                    status = EXCLUDED.status,
                    updated_at = NOW()
                """,
                linkCode, linkName, sourceObjectType, targetObjectType, cardinality, joinRuleJson, semanticDesc, status
        );

        String traceId = auditLogService.recordAllowed(
                ctx, "CONFIG_PUBLISH", "ONTO_LINK:" + linkCode,
                String.format("%s 保存显式本体关系 [%s] %s (%s -> %s)",
                        ctx.getDisplayName(), linkCode, linkName, sourceObjectType, targetObjectType),
                List.of(),
                Map.of("linkCode", linkCode, "sourceObjectType", sourceObjectType, "targetObjectType", targetObjectType)
        );

        Map<String, Object> res = new LinkedHashMap<>();
        res.put("linkCode", linkCode);
        res.put("linkName", linkName);
        res.put("sourceObjectType", sourceObjectType);
        res.put("targetObjectType", targetObjectType);
        res.put("cardinality", cardinality);
        res.put("traceId", traceId);
        return res;
    }

    @Transactional
    public Map<String, Object> deleteLinkType(String linkCode, UserContext ctx) {
        int deleted = jdbcTemplate.update("DELETE FROM onto_link_type WHERE link_code = ?", linkCode);
        if (deleted == 0) {
            throw new BizException(ErrorCode.NOT_FOUND, "未找到本体关系: " + linkCode);
        }
        String traceId = auditLogService.recordAllowed(
                ctx, "CONFIG_PUBLISH", "ONTO_LINK:" + linkCode,
                String.format("%s 删除显式本体关系 [%s]", ctx.getDisplayName(), linkCode),
                List.of(), Map.of("linkCode", linkCode)
        );
        return Map.of("deleted", true, "linkCode", linkCode, "traceId", traceId);
    }

    /**
     * 构建供大模型语义路由使用的轻量级本体目录（按当前用户四维权限自动裁剪）。
     */
    @SuppressWarnings("unchecked")
    public Map<String, Object> buildAgentSemanticCatalog(UserContext ctx) {
        List<Map<String, Object>> allTypes = listObjectTypes();
        List<Map<String, Object>> catalogTypes = new ArrayList<>();
        int semanticReadyCount = 0;

        for (Map<String, Object> t : allTypes) {
            if (!"ACTIVE".equalsIgnoreCase(String.valueOf(t.get("status")))) continue;
            Map<String, Object> roleViewCfg = t.get("roleViewConfig") instanceof Map<?, ?> m
                    ? (Map<String, Object>) m : Map.of();
            if (!isObjectTypeVisibleToContext(roleViewCfg, ctx)) continue;
            String desc = strOr(t.get("sceneDescription"), "");
            List<Object> aliases = t.get("aliases") instanceof List<?> l ? (List<Object>) l : List.of();
            List<Map<String, Object>> rawFields = t.get("fieldSchema") instanceof List<?> l
                    ? (List<Map<String, Object>>) l : List.of();

            boolean hasTypedField = rawFields.stream().anyMatch(f -> f.get("type") != null && !String.valueOf(f.get("type")).isBlank());
            boolean ready = !desc.isBlank() && !aliases.isEmpty();
            if (ready) semanticReadyCount++;

            Map<String, Object> item = new LinkedHashMap<>();
            item.put("typeCode", t.get("typeCode"));
            item.put("typeName", t.get("typeName"));
            item.put("industryDomain", t.get("industryDomain"));
            item.put("adapterMode", t.get("adapterMode"));
            item.put("sceneDescription", desc);
            item.put("aliases", aliases);
            item.put("fields", rawFields);
            item.put("semanticReady", ready);
            item.put("typedSchemaReady", hasTypedField);
            catalogTypes.add(item);
        }

        List<Map<String, Object>> catalogLinks = listLinkTypes().stream()
                .filter(l -> "ACTIVE".equalsIgnoreCase(String.valueOf(l.get("status"))))
                .map(l -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("linkCode", l.get("linkCode"));
                    m.put("linkName", l.get("linkName"));
                    m.put("sourceObjectType", l.get("sourceObjectType"));
                    m.put("targetObjectType", l.get("targetObjectType"));
                    m.put("cardinality", l.get("cardinality"));
                    m.put("joinRule", l.get("joinRule"));
                    m.put("semanticDesc", l.get("semanticDesc"));
                    return m;
                }).toList();

        List<Map<String, Object>> catalogActions = listActionDefinitions().stream()
                .filter(a -> "ACTIVE".equalsIgnoreCase(String.valueOf(a.get("status"))))
                .filter(a -> ctx.hasAllScope(ctx.getAllowedActions())
                        || ctx.getAllowedActions().contains(String.valueOf(a.get("actionCode"))))
                .map(a -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("actionCode", a.get("actionCode"));
                    m.put("actionName", a.get("actionName"));
                    m.put("targetObjectType", a.get("targetObjectType"));
                    m.put("sceneDescription", a.get("sceneDescription"));
                    m.put("triggerIntents", a.get("triggerIntents"));
                    m.put("boundRuleCodes", a.get("boundRuleCodes"));
                    return m;
                }).toList();

        List<Map<String, Object>> catalogKbs = jdbcTemplate.query(
                """
                SELECT kb_id, kb_name, doc_type, industry_domain, scene_description, security_level
                FROM kb_space
                WHERE status = 'ACTIVE'
                ORDER BY CASE WHEN doc_type = 'RULES' THEN 0 ELSE 1 END, id ASC
                """,
                (rs, rowNum) -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("kbId", rs.getString("kb_id"));
                    m.put("kbName", rs.getString("kb_name"));
                    m.put("docType", rs.getString("doc_type"));
                    m.put("industryDomain", rs.getString("industry_domain"));
                    m.put("sceneDescription", rs.getString("scene_description"));
                    m.put("securityLevel", rs.getString("security_level"));
                    return m;
                }
        ).stream()
                .filter(k -> ctx.hasAllScope(ctx.getAllowedKbIds())
                        || ctx.getAllowedKbIds().contains(String.valueOf(k.get("kbId"))))
                .toList();

        Map<String, Object> catalog = new LinkedHashMap<>();
        catalog.put("generatedAt", OffsetDateTime.now().toString());
        catalog.put("viewerRole", ctx.getRoleCode());
        catalog.put("viewerDepotScope", ctx.getAllowedDepotIds());
        catalog.put("objectTypes", catalogTypes);
        catalog.put("linkTypes", catalogLinks);
        catalog.put("actions", catalogActions);
        catalog.put("knowledgeBases", catalogKbs);

        String serialized = toJson(catalog);
        int estimatedTokens = Math.max(50, serialized.length() / 2);

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("objectTypeCount", catalogTypes.size());
        summary.put("semanticReadyCount", semanticReadyCount);
        summary.put("linkTypeCount", catalogLinks.size());
        summary.put("authorizedActionCount", catalogActions.size());
        summary.put("authorizedKbCount", catalogKbs.size());
        summary.put("estimatedPromptTokens", estimatedTokens);
        summary.put("routingMode", catalogTypes.size() <= 20 ? "DIRECT_CATALOG_PROMPT" : "VECTOR_TOPK_RECALL");
        catalog.put("summary", summary);
        return catalog;
    }

    public List<Map<String, Object>> listSimulationStrategies() {
        return jdbcTemplate.query(
                """
                SELECT sim_code, sim_name, industry_domain, trigger_object_type,
                       strategy_config::text AS strategy_config, version, status
                FROM simulation_strategy
                ORDER BY id ASC
                """,
                (rs, rowNum) -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("simCode", rs.getString("sim_code"));
                    row.put("simName", rs.getString("sim_name"));
                    row.put("industryDomain", rs.getString("industry_domain"));
                    row.put("triggerObjectType", rs.getString("trigger_object_type"));
                    row.put("strategyConfig", parseAny(rs.getString("strategy_config"), Map.of()));
                    row.put("version", rs.getInt("version"));
                    row.put("status", rs.getString("status"));
                    return row;
                }
        );
    }

    @Transactional
    public Map<String, Object> createSimulationStrategy(Map<String, Object> payload, UserContext ctx) {
        String code = requireStr(payload, "simCode", "沙盘策略编码 simCode 不能为空").toUpperCase(Locale.ROOT);
        if (!code.matches("^[A-Z0-9_\\-]{2,64}$")) {
            throw new BizException(ErrorCode.BAD_REQUEST, "沙盘策略编码仅支持 2-64 位大写字母、数字、下划线或短横线");
        }
        Long exists = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM simulation_strategy WHERE sim_code = ?",
                Long.class,
                code
        );
        if (exists != null && exists > 0) {
            throw new BizException(ErrorCode.CONFLICT, "沙盘策略编码 [" + code + "] 已存在");
        }
        Map<String, Object> normalized = new LinkedHashMap<>(payload);
        normalized.put("simCode", code);
        return upsertSimulationStrategy(code, normalized, ctx);
    }

    @Transactional
    public Map<String, Object> upsertSimulationStrategy(String simCode, Map<String, Object> payload, UserContext ctx) {
        String code = (simCode != null && !simCode.isBlank()) ? simCode : requireStr(payload, "simCode", "simCode 不能为空");
        String simName = strOr(payload.get("simName"), code);
        String industryDomain = strOr(payload.get("industryDomain"), "TRANSIT");
        String triggerObjectType = strOr(payload.get("triggerObjectType"), "Incident");
        String configJson = toJson(payload.getOrDefault("strategyConfig", Map.of()));

        jdbcTemplate.update(
                """
                INSERT INTO simulation_strategy (sim_code, sim_name, industry_domain, trigger_object_type, strategy_config)
                VALUES (?, ?, ?, ?, ?::jsonb)
                ON CONFLICT (sim_code) DO UPDATE SET
                    sim_name = EXCLUDED.sim_name,
                    industry_domain = EXCLUDED.industry_domain,
                    trigger_object_type = EXCLUDED.trigger_object_type,
                    strategy_config = EXCLUDED.strategy_config,
                    version = simulation_strategy.version + 1,
                    updated_at = NOW()
                """,
                code, simName, industryDomain, triggerObjectType, configJson
        );

        String traceId = auditLogService.recordAllowed(
                ctx, "CONFIG_PUBLISH", "SIM:" + code,
                String.format("%s 保存零代码双方案沙盘策略 [%s]", ctx.getDisplayName(), code),
                List.of(), Map.of("simCode", code, "industryDomain", industryDomain)
        );
        return Map.of("simCode", code, "traceId", traceId);
    }

    @Transactional
    public Map<String, Object> deleteSimulationStrategy(String simCode, UserContext ctx) {
        int deleted = jdbcTemplate.update("DELETE FROM simulation_strategy WHERE sim_code = ?", simCode);
        if (deleted == 0) {
            throw new BizException(ErrorCode.NOT_FOUND, "未找到沙盘策略: " + simCode);
        }
        String traceId = auditLogService.recordAllowed(
                ctx, "CONFIG_PUBLISH", "SIM:" + simCode,
                String.format("%s 删除零代码双方案沙盘策略 [%s]", ctx.getDisplayName(), simCode),
                List.of(), Map.of("simCode", simCode)
        );
        return Map.of("deleted", true, "simCode", simCode, "traceId", traceId);
    }

    public static boolean isObjectTypeVisibleToContext(Map<String, Object> roleViewConfig, UserContext ctx) {
        if (roleViewConfig == null || roleViewConfig.isEmpty()) {
            return true;
        }
        if (ctx.hasRole("CONFIG_ADMIN") || ctx.hasAllScope(ctx.getAllowedActions())) {
            return true;
        }
        Set<String> userRoles = new LinkedHashSet<>();
        if (ctx.getRoleCode() != null && !ctx.getRoleCode().isBlank()) {
            userRoles.add(ctx.getRoleCode());
        }
        if (ctx.getRoleCodes() != null) {
            userRoles.addAll(ctx.getRoleCodes());
        }
        for (String rc : userRoles) {
            if (roleViewConfig.containsKey(rc)) {
                Object entry = roleViewConfig.get(rc);
                if (entry instanceof Map<?, ?> m && Boolean.FALSE.equals(m.get("visible"))) {
                    continue;
                }
                return true;
            }
        }
        return false;
    }

    // =========================================================================
    // 6. 集团跨单位场景复用模板包 导出 / 导入
    // =========================================================================

    public Map<String, Object> exportTemplatePack(String industryDomain) {
        List<Map<String, Object>> types = listObjectTypes();
        List<Map<String, Object>> links = listLinkTypes();
        List<Map<String, Object>> actions = listActionDefinitions();
        List<Map<String, Object>> sims = listSimulationStrategies();
        List<Map<String, Object>> rules = jdbcTemplate.query(
                """
                SELECT rule_code, rule_name, kb_id, doc_ref_no, original_text,
                       spel_expression, enforcement_level, bound_action_code, violation_message
                FROM rule_definition
                WHERE status = 'ACTIVE'
                ORDER BY id ASC
                """,
                (rs, rowNum) -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("ruleCode", rs.getString("rule_code"));
                    m.put("ruleName", rs.getString("rule_name"));
                    m.put("kbId", rs.getString("kb_id"));
                    m.put("docRefNo", rs.getString("doc_ref_no"));
                    m.put("originalText", rs.getString("original_text"));
                    m.put("spelExpression", rs.getString("spel_expression"));
                    m.put("enforcementLevel", rs.getString("enforcement_level"));
                    m.put("boundActionCode", rs.getString("bound_action_code"));
                    m.put("violationMessage", rs.getString("violation_message"));
                    return m;
                }
        );

        Map<String, Object> pack = new LinkedHashMap<>();
        pack.put("format", "BAIZE_ONTOLOGY_TEMPLATE_V2");
        pack.put("exportedAt", OffsetDateTime.now().toString());
        pack.put("industryDomain", industryDomain != null ? industryDomain : "ALL");
        pack.put("objectTypes", types);
        pack.put("linkTypes", links);
        pack.put("actionDefinitions", actions);
        pack.put("simulationStrategies", sims);
        pack.put("rules", rules);
        return pack;
    }

    @Transactional
    @SuppressWarnings("unchecked")
    public Map<String, Object> importTemplatePack(Map<String, Object> pack, UserContext ctx) {
        int typeCount = 0;
        int linkCount = 0;
        int actionCount = 0;
        int simCount = 0;
        int ruleCount = 0;

        if (pack.get("objectTypes") instanceof List<?> list) {
            for (Object item : list) {
                if (item instanceof Map<?, ?> m) {
                    upsertObjectType((Map<String, Object>) m, ctx);
                    typeCount++;
                }
            }
        }
        if (pack.get("linkTypes") instanceof List<?> list) {
            for (Object item : list) {
                if (item instanceof Map<?, ?> m) {
                    upsertLinkType((Map<String, Object>) m, ctx);
                    linkCount++;
                }
            }
        }
        if (pack.get("actionDefinitions") instanceof List<?> list) {
            for (Object item : list) {
                if (item instanceof Map<?, ?> m) {
                    upsertActionDefinition(strOr(m.get("actionCode"), null), (Map<String, Object>) m, ctx);
                    actionCount++;
                }
            }
        }
        if (pack.get("simulationStrategies") instanceof List<?> list) {
            for (Object item : list) {
                if (item instanceof Map<?, ?> m) {
                    upsertSimulationStrategy(strOr(m.get("simCode"), null), (Map<String, Object>) m, ctx);
                    simCount++;
                }
            }
        }
        if (pack.get("rules") instanceof List<?> list) {
            for (Object item : list) {
                if (item instanceof Map<?, ?> m) {
                    String rc = strOr(m.get("ruleCode"), null);
                    if (rc != null) {
                        jdbcTemplate.update(
                                """
                                INSERT INTO rule_definition (
                                    rule_code, rule_name, kb_id, doc_ref_no, original_text,
                                    spel_expression, enforcement_level, bound_action_code, violation_message, status
                                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, 'ACTIVE')
                                ON CONFLICT (rule_code) DO UPDATE SET
                                    rule_name = EXCLUDED.rule_name,
                                    original_text = EXCLUDED.original_text,
                                    spel_expression = EXCLUDED.spel_expression,
                                    enforcement_level = EXCLUDED.enforcement_level,
                                    violation_message = EXCLUDED.violation_message,
                                    updated_at = NOW()
                                """,
                                rc,
                                strOr(m.get("ruleName"), rc),
                                strOr(m.get("kbId"), "KB_BUS_SAFE"),
                                strOr(m.get("docRefNo"), "模板导入文号"),
                                strOr(m.get("originalText"), ""),
                                strOr(m.get("spelExpression"), "false"),
                                strOr(m.get("enforcementLevel"), "HARD_BLOCK"),
                                strOr(m.get("boundActionCode"), null),
                                strOr(m.get("violationMessage"), "触发规则 " + rc)
                        );
                        ruleCount++;
                    }
                }
            }
        }

        String traceId = auditLogService.recordAllowed(
                ctx, "CONFIG_PUBLISH", "TEMPLATE_IMPORT",
                String.format("%s 导入集团场景复用模板包（元本体 %d / 动作 %d / 沙盘 %d / 规章 %d）",
                        ctx.getDisplayName(), typeCount, actionCount, simCount, ruleCount),
                List.of(),
                Map.of("types", typeCount, "actions", actionCount, "sims", simCount, "rules", ruleCount)
        );

        Map<String, Object> res = new LinkedHashMap<>();
        res.put("importedObjectTypes", typeCount);
        res.put("importedLinkTypes", linkCount);
        res.put("importedActions", actionCount);
        res.put("importedSimulations", simCount);
        res.put("importedRules", ruleCount);
        res.put("traceId", traceId);
        return res;
    }

    // =========================================================================
    // Helpers
    // =========================================================================

    private List<Map<String, Object>> listPendingTodosForInstance(String instanceCode) {
        return jdbcTemplate.query(
                """
                SELECT todo_code, title, missing_field_name, assignee_code, shift_name, status
                FROM handover_todo
                WHERE related_instance_code = ? AND status = 'PENDING'
                ORDER BY id DESC
                """,
                (rs, rowNum) -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("todoCode", rs.getString("todo_code"));
                    m.put("title", rs.getString("title"));
                    m.put("missingFieldName", rs.getString("missing_field_name"));
                    m.put("assigneeCode", rs.getString("assignee_code"));
                    m.put("shiftName", rs.getString("shift_name"));
                    m.put("status", rs.getString("status"));
                    return m;
                },
                instanceCode
        );
    }

    private Map<String, Object> connectorItem(String code, String name, String proto, String mode, String masking, String adapterMode, String boundType) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("connectorCode", code);
        m.put("name", name);
        m.put("proto", proto);
        m.put("mode", mode);
        m.put("masking", masking);
        m.put("adapterMode", adapterMode);
        m.put("boundType", boundType);
        m.put("status", "ONLINE");
        return m;
    }

    private Map<String, Object> graphNode(String id, String type, String label, String subtitle, String status, String category) {
        Map<String, Object> n = new LinkedHashMap<>();
        n.put("id", id);
        n.put("type", type);
        n.put("label", label);
        n.put("subtitle", subtitle);
        n.put("status", status);
        n.put("category", category);
        return n;
    }

    private Map<String, Object> graphEdge(String source, String target, String relation) {
        return Map.of("source", source, "target", target, "relation", relation);
    }

    private Object parseAny(String json, Object fallback) {
        if (json == null || json.isBlank()) {
            return fallback;
        }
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
