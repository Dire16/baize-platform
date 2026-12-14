package com.baize.ontology;

import com.baize.adapter.OntoObjectRecord;
import com.baize.common.ApiResponse;
import com.baize.security.FourDimPermissionGuard;
import com.baize.security.UserContext;
import com.baize.security.UserContextHolder;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 「白泽图」本体与能力编排台全栈 API（强制经由四维权限网关与三层视图投影）。
 */
@RestController
@RequestMapping("/api/ontology")
@RequiredArgsConstructor
public class OntologyController {

    private final OntologyKernelService kernelService;
    private final ConnectorConfigService connectorConfigService;
    private final FourDimPermissionGuard permissionGuard;

    // -------------------------------------------------------------------------
    // 1. 双模数据接入底座（模式一：外部系统接口与接入文档 ｜ 模式二：未建设系统轻托管建模）
    // -------------------------------------------------------------------------

    @GetMapping("/connectors")
    public ApiResponse<Map<String, Object>> listConnectors() {
        UserContextHolder.require();
        return ApiResponse.ok(connectorConfigService.getDualModeOverview());
    }

    @PostMapping("/connectors")
    public ApiResponse<Map<String, Object>> createConnector(@RequestBody Map<String, Object> body) {
        UserContext ctx = UserContextHolder.require();
        permissionGuard.assertConfigWrite(ctx, "ontology");
        return ApiResponse.ok(connectorConfigService.upsertConnector(body, ctx));
    }

    @PutMapping("/connectors/{connectorCode}")
    public ApiResponse<Map<String, Object>> updateConnector(
            @PathVariable String connectorCode,
            @RequestBody Map<String, Object> body) {
        UserContext ctx = UserContextHolder.require();
        permissionGuard.assertConfigWrite(ctx, "ontology");
        Map<String, Object> merged = new LinkedHashMap<>(body);
        merged.put("connectorCode", connectorCode);
        return ApiResponse.ok(connectorConfigService.upsertConnector(merged, ctx));
    }

    @DeleteMapping("/connectors/{connectorCode}")
    public ApiResponse<Map<String, Object>> deleteConnector(@PathVariable String connectorCode) {
        UserContext ctx = UserContextHolder.require();
        permissionGuard.assertConfigWrite(ctx, "ontology");
        return ApiResponse.ok(connectorConfigService.deleteConnector(connectorCode, ctx));
    }

    @PostMapping("/connectors/probe")
    public ApiResponse<Map<String, Object>> probeConnector(@RequestBody Map<String, String> body) {
        UserContextHolder.require();
        String code = body.getOrDefault("connectorCode", "CONN_OA_LEAVE");
        return ApiResponse.ok(connectorConfigService.probeConnector(code));
    }

    @GetMapping("/connectors/{connectorCode}/doc")
    public ApiResponse<Map<String, Object>> getConnectorIntegrationDoc(@PathVariable String connectorCode) {
        UserContextHolder.require();
        return ApiResponse.ok(connectorConfigService.generateIntegrationDoc(connectorCode));
    }

    @GetMapping("/hosted/{typeCode}/excel-template")
    public ResponseEntity<byte[]> downloadHostedExcelTemplate(@PathVariable String typeCode) {
        UserContextHolder.require();
        byte[] bytes = connectorConfigService.exportHostedExcelTemplate(typeCode);
        String filename = URLEncoder.encode("白泽轻托管标准采集模板-" + typeCode + ".xlsx", StandardCharsets.UTF_8)
                .replace("+", "%20");
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename*=UTF-8''" + filename)
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(bytes);
    }

    @PutMapping("/types/{typeCode}/adapter-mode")
    public ApiResponse<Map<String, Object>> switchAdapterMode(
            @PathVariable String typeCode,
            @RequestBody Map<String, Object> body) {
        UserContext ctx = UserContextHolder.require();
        permissionGuard.assertConfigWrite(ctx, "ontology");
        String adapterMode = String.valueOf(body.getOrDefault("adapterMode", "HOSTED_LEDGER"));
        @SuppressWarnings("unchecked")
        Map<String, Object> config = body.get("adapterConfig") instanceof Map<?, ?> m
                ? (Map<String, Object>) m : null;
        return ApiResponse.ok(kernelService.switchAdapterMode(typeCode, adapterMode, config, ctx));
    }

    // -------------------------------------------------------------------------
    // 2. 元模型管理（onto_object_type）
    // -------------------------------------------------------------------------

    @GetMapping("/types")
    public ApiResponse<List<Map<String, Object>>> listObjectTypes(
            @RequestParam(required = false) String roleCode) {
        UserContextHolder.require();
        return ApiResponse.ok(kernelService.listObjectTypes(roleCode));
    }

    @PostMapping("/types")
    public ApiResponse<Map<String, Object>> createObjectType(@RequestBody Map<String, Object> body) {
        UserContext ctx = UserContextHolder.require();
        permissionGuard.assertConfigWrite(ctx, "ontology");
        return ApiResponse.ok(kernelService.upsertObjectType(body, ctx));
    }

    @PutMapping("/types/{typeCode}")
    public ApiResponse<Map<String, Object>> updateObjectType(
            @PathVariable String typeCode,
            @RequestBody Map<String, Object> body) {
        UserContext ctx = UserContextHolder.require();
        permissionGuard.assertConfigWrite(ctx, "ontology");
        Map<String, Object> merged = new LinkedHashMap<>(body);
        merged.put("typeCode", typeCode);
        return ApiResponse.ok(kernelService.upsertObjectType(merged, ctx));
    }

    // -------------------------------------------------------------------------
    // 2.5 显式本体关系元模型（onto_link_type）与 AI 语义路由目录
    // -------------------------------------------------------------------------

    @GetMapping("/links")
    public ApiResponse<List<Map<String, Object>>> listLinkTypes() {
        UserContextHolder.require();
        return ApiResponse.ok(kernelService.listLinkTypes());
    }

    @PostMapping("/links")
    public ApiResponse<Map<String, Object>> createLinkType(@RequestBody Map<String, Object> body) {
        UserContext ctx = UserContextHolder.require();
        permissionGuard.assertConfigWrite(ctx, "ontology");
        return ApiResponse.ok(kernelService.upsertLinkType(body, ctx));
    }

    @PutMapping("/links/{linkCode}")
    public ApiResponse<Map<String, Object>> updateLinkType(
            @PathVariable String linkCode,
            @RequestBody Map<String, Object> body) {
        UserContext ctx = UserContextHolder.require();
        permissionGuard.assertConfigWrite(ctx, "ontology");
        Map<String, Object> merged = new LinkedHashMap<>(body);
        merged.put("linkCode", linkCode);
        return ApiResponse.ok(kernelService.upsertLinkType(merged, ctx));
    }

    @DeleteMapping("/links/{linkCode}")
    public ApiResponse<Map<String, Object>> deleteLinkType(@PathVariable String linkCode) {
        UserContext ctx = UserContextHolder.require();
        permissionGuard.assertConfigWrite(ctx, "ontology");
        return ApiResponse.ok(kernelService.deleteLinkType(linkCode, ctx));
    }

    @GetMapping("/agent-catalog")
    public ApiResponse<Map<String, Object>> getAgentSemanticCatalog() {
        UserContext ctx = UserContextHolder.require();
        return ApiResponse.ok(kernelService.buildAgentSemanticCatalog(ctx));
    }

    // -------------------------------------------------------------------------
    // 3. 本体实例查询与增改（强制 ABAC + 三层视图投影）
    // -------------------------------------------------------------------------

    @GetMapping("/instances")
    public ApiResponse<Map<String, Object>> queryInstances(
            @RequestParam(defaultValue = "Incident") String objectType,
            @RequestParam(required = false) String depotId,
            @RequestParam(required = false) String industryDomain,
            @RequestParam(required = false) String status) {
        UserContext ctx = UserContextHolder.require();
        Map<String, Object> filters = new HashMap<>();
        if (depotId != null && !depotId.isBlank()) filters.put("depotId", depotId);
        if (industryDomain != null && !industryDomain.isBlank()) filters.put("industryDomain", industryDomain);
        if (status != null && !status.isBlank()) filters.put("status", status);

        List<OntoObjectRecord> records = kernelService.queryInstances(objectType, filters, ctx);
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("objectType", objectType);
        payload.put("rowScopeMode", ctx.getRowScopeMode());
        payload.put("allowedDepotIds", ctx.getAllowedDepotIds());
        payload.put("total", records.size());
        payload.put("records", records);
        return ApiResponse.ok(payload);
    }

    @GetMapping("/instances/{instanceCode}")
    public ApiResponse<Map<String, Object>> getInstanceDetail(@PathVariable String instanceCode) {
        UserContext ctx = UserContextHolder.require();
        return ApiResponse.ok(kernelService.getInstanceDetail(instanceCode, ctx));
    }

    @PostMapping("/instances")
    public ApiResponse<OntoObjectRecord> createInstance(@RequestBody Map<String, Object> body) {
        UserContext ctx = UserContextHolder.require();
        permissionGuard.assertConfigWrite(ctx, "ontology");
        kernelService.checkDirectWrite(null, body, ctx);
        return ApiResponse.ok(kernelService.createInstance(body, ctx));
    }

    @PutMapping("/instances/{instanceCode}")
    public ApiResponse<OntoObjectRecord> updateInstance(
            @PathVariable String instanceCode,
            @RequestBody Map<String, Object> body) {
        UserContext ctx = UserContextHolder.require();
        permissionGuard.assertConfigWrite(ctx, "ontology");
        kernelService.checkDirectWrite(instanceCode, body, ctx);
        return ApiResponse.ok(kernelService.updateInstance(instanceCode, body, ctx));
    }

    // -------------------------------------------------------------------------
    // 4. 白泽图关联图谱 & 老师傅实战经验
    // -------------------------------------------------------------------------

    @GetMapping("/graph/{instanceCode}")
    public ApiResponse<Map<String, Object>> getGraph(@PathVariable String instanceCode) {
        UserContext ctx = UserContextHolder.require();
        return ApiResponse.ok(kernelService.getGraphForInstance(instanceCode, ctx));
    }

    @PostMapping("/experiences")
    public ApiResponse<Map<String, Object>> createExperience(@RequestBody Map<String, Object> body) {
        UserContext ctx = UserContextHolder.require();
        permissionGuard.assertActionAccess(ctx, "ACTION_EXP_SAVE", null, null);
        return ApiResponse.ok(kernelService.createExperience(body, ctx));
    }

    // -------------------------------------------------------------------------
    // 5. Action 动态表单 Schema & 沙盘策略元数据治理
    // -------------------------------------------------------------------------

    @GetMapping("/schemas")
    public ApiResponse<List<Map<String, Object>>> listActionSchemas() {
        UserContextHolder.require();
        return ApiResponse.ok(kernelService.listActionDefinitions());
    }

    @PostMapping("/schemas")
    public ApiResponse<Map<String, Object>> createActionSchema(@RequestBody Map<String, Object> body) {
        UserContext ctx = UserContextHolder.require();
        permissionGuard.assertConfigWrite(ctx, "ontology");
        return ApiResponse.ok(kernelService.createActionDefinition(body, ctx));
    }

    @PutMapping("/schemas/{actionCode}")
    public ApiResponse<Map<String, Object>> upsertActionSchema(
            @PathVariable String actionCode,
            @RequestBody Map<String, Object> body) {
        UserContext ctx = UserContextHolder.require();
        permissionGuard.assertConfigWrite(ctx, "ontology");
        return ApiResponse.ok(kernelService.upsertActionDefinition(actionCode, body, ctx));
    }

    @DeleteMapping("/schemas/{actionCode}")
    public ApiResponse<Map<String, Object>> deleteActionSchema(@PathVariable String actionCode) {
        UserContext ctx = UserContextHolder.require();
        permissionGuard.assertConfigWrite(ctx, "ontology");
        return ApiResponse.ok(kernelService.deleteActionDefinition(actionCode, ctx));
    }

    @GetMapping("/simulations")
    public ApiResponse<List<Map<String, Object>>> listSimulations() {
        UserContextHolder.require();
        return ApiResponse.ok(kernelService.listSimulationStrategies());
    }

    @PostMapping("/simulations")
    public ApiResponse<Map<String, Object>> createSimulation(@RequestBody Map<String, Object> body) {
        UserContext ctx = UserContextHolder.require();
        permissionGuard.assertConfigWrite(ctx, "ontology");
        return ApiResponse.ok(kernelService.createSimulationStrategy(body, ctx));
    }

    @PutMapping("/simulations/{simCode}")
    public ApiResponse<Map<String, Object>> upsertSimulation(
            @PathVariable String simCode,
            @RequestBody Map<String, Object> body) {
        UserContext ctx = UserContextHolder.require();
        permissionGuard.assertConfigWrite(ctx, "ontology");
        return ApiResponse.ok(kernelService.upsertSimulationStrategy(simCode, body, ctx));
    }

    @DeleteMapping("/simulations/{simCode}")
    public ApiResponse<Map<String, Object>> deleteSimulation(@PathVariable String simCode) {
        UserContext ctx = UserContextHolder.require();
        permissionGuard.assertConfigWrite(ctx, "ontology");
        return ApiResponse.ok(kernelService.deleteSimulationStrategy(simCode, ctx));
    }

    // -------------------------------------------------------------------------
    // 6. 集团跨单位场景复用模板包 导出 / 导入
    // -------------------------------------------------------------------------

    @GetMapping("/template/export")
    public ApiResponse<Map<String, Object>> exportTemplatePack(
            @RequestParam(defaultValue = "ALL") String industryDomain) {
        UserContext ctx = UserContextHolder.require();
        permissionGuard.assertConfigWrite(ctx, "ontology");
        return ApiResponse.ok(kernelService.exportTemplatePack(industryDomain));
    }

    @PostMapping("/template/import")
    public ApiResponse<Map<String, Object>> importTemplatePack(@RequestBody Map<String, Object> body) {
        UserContext ctx = UserContextHolder.require();
        permissionGuard.assertConfigWrite(ctx, "ontology");
        return ApiResponse.ok(kernelService.importTemplatePack(body, ctx));
    }
}
