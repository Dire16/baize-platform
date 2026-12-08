package com.baize.ontology;

import com.baize.adapter.OntoObjectRecord;
import com.baize.common.ApiResponse;
import com.baize.security.FourDimPermissionGuard;
import com.baize.security.UserContext;
import com.baize.security.UserContextHolder;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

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
    private final FourDimPermissionGuard permissionGuard;

    // -------------------------------------------------------------------------
    // 1. 多源连接器 & 双模适配器切换
    // -------------------------------------------------------------------------

    @GetMapping("/connectors")
    public ApiResponse<Map<String, Object>> listConnectors() {
        UserContextHolder.require();
        return ApiResponse.ok(kernelService.listConnectors());
    }

    @PostMapping("/connectors/probe")
    public ApiResponse<Map<String, Object>> probeConnector(@RequestBody Map<String, String> body) {
        UserContextHolder.require();
        String code = body.getOrDefault("connectorCode", "CONN_HOSTED_PG");
        return ApiResponse.ok(kernelService.probeConnector(code));
    }

    @PutMapping("/types/{typeCode}/adapter-mode")
    public ApiResponse<Map<String, Object>> switchAdapterMode(
            @PathVariable String typeCode,
            @RequestBody Map<String, Object> body) {
        UserContext ctx = UserContextHolder.require();
        permissionGuard.assertMenuAccess(ctx, "ontology");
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
    public ApiResponse<List<Map<String, Object>>> listObjectTypes() {
        UserContextHolder.require();
        return ApiResponse.ok(kernelService.listObjectTypes());
    }

    @PostMapping("/types")
    public ApiResponse<Map<String, Object>> createObjectType(@RequestBody Map<String, Object> body) {
        UserContext ctx = UserContextHolder.require();
        permissionGuard.assertMenuAccess(ctx, "ontology");
        return ApiResponse.ok(kernelService.upsertObjectType(body, ctx));
    }

    @PutMapping("/types/{typeCode}")
    public ApiResponse<Map<String, Object>> updateObjectType(
            @PathVariable String typeCode,
            @RequestBody Map<String, Object> body) {
        UserContext ctx = UserContextHolder.require();
        permissionGuard.assertMenuAccess(ctx, "ontology");
        Map<String, Object> merged = new LinkedHashMap<>(body);
        merged.put("typeCode", typeCode);
        return ApiResponse.ok(kernelService.upsertObjectType(merged, ctx));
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
        return ApiResponse.ok(kernelService.createInstance(body, ctx));
    }

    @PutMapping("/instances/{instanceCode}")
    public ApiResponse<OntoObjectRecord> updateInstance(
            @PathVariable String instanceCode,
            @RequestBody Map<String, Object> body) {
        UserContext ctx = UserContextHolder.require();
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

    @PutMapping("/schemas/{actionCode}")
    public ApiResponse<Map<String, Object>> upsertActionSchema(
            @PathVariable String actionCode,
            @RequestBody Map<String, Object> body) {
        UserContext ctx = UserContextHolder.require();
        permissionGuard.assertMenuAccess(ctx, "ontology");
        return ApiResponse.ok(kernelService.upsertActionDefinition(actionCode, body, ctx));
    }

    @GetMapping("/simulations")
    public ApiResponse<List<Map<String, Object>>> listSimulations() {
        UserContextHolder.require();
        return ApiResponse.ok(kernelService.listSimulationStrategies());
    }

    @PutMapping("/simulations/{simCode}")
    public ApiResponse<Map<String, Object>> upsertSimulation(
            @PathVariable String simCode,
            @RequestBody Map<String, Object> body) {
        UserContext ctx = UserContextHolder.require();
        permissionGuard.assertMenuAccess(ctx, "ontology");
        return ApiResponse.ok(kernelService.upsertSimulationStrategy(simCode, body, ctx));
    }

    // -------------------------------------------------------------------------
    // 6. 集团跨单位场景复用模板包 导出 / 导入
    // -------------------------------------------------------------------------

    @GetMapping("/template/export")
    public ApiResponse<Map<String, Object>> exportTemplatePack(
            @RequestParam(defaultValue = "ALL") String industryDomain) {
        UserContext ctx = UserContextHolder.require();
        permissionGuard.assertMenuAccess(ctx, "ontology");
        return ApiResponse.ok(kernelService.exportTemplatePack(industryDomain));
    }

    @PostMapping("/template/import")
    public ApiResponse<Map<String, Object>> importTemplatePack(@RequestBody Map<String, Object> body) {
        UserContext ctx = UserContextHolder.require();
        permissionGuard.assertMenuAccess(ctx, "ontology");
        return ApiResponse.ok(kernelService.importTemplatePack(body, ctx));
    }
}
