package com.baize.ontology;

import com.baize.adapter.HostedLedgerAdapter;
import com.baize.adapter.OntoObjectRecord;
import com.baize.common.ApiResponse;
import com.baize.security.UserContext;
import com.baize.security.UserContextHolder;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 白泽图本体查询接口（强制经由四维权限网关与三层视图投影）。
 */
@RestController
@RequestMapping("/api/ontology")
@RequiredArgsConstructor
public class OntologyController {

    private final HostedLedgerAdapter hostedLedgerAdapter;
    private final JdbcTemplate jdbcTemplate;

    @GetMapping("/types")
    public ApiResponse<List<Map<String, Object>>> listObjectTypes() {
        UserContextHolder.require();
        List<Map<String, Object>> types = jdbcTemplate.query(
                """
                SELECT type_code, type_name, industry_domain, adapter_mode, status
                FROM onto_object_type
                ORDER BY id ASC
                """,
                (rs, rowNum) -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("typeCode", rs.getString("type_code"));
                    row.put("typeName", rs.getString("type_name"));
                    row.put("industryDomain", rs.getString("industry_domain"));
                    row.put("adapterMode", rs.getString("adapter_mode"));
                    row.put("status", rs.getString("status"));
                    return row;
                }
        );
        return ApiResponse.ok(types);
    }

    @GetMapping("/instances")
    public ApiResponse<Map<String, Object>> queryInstances(
            @RequestParam(defaultValue = "Incident") String objectType,
            @RequestParam(required = false) String depotId) {
        UserContext ctx = UserContextHolder.require();
        Map<String, Object> filters = new HashMap<>();
        if (depotId != null && !depotId.isBlank()) {
            filters.put("depotId", depotId);
        }
        List<OntoObjectRecord> records = hostedLedgerAdapter.query(objectType, filters, ctx);
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("objectType", objectType);
        payload.put("rowScopeMode", ctx.getRowScopeMode());
        payload.put("allowedDepotIds", ctx.getAllowedDepotIds());
        payload.put("total", records.size());
        payload.put("records", records);
        return ApiResponse.ok(payload);
    }
}
