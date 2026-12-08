package com.baize.extraction;

import com.baize.common.ApiResponse;
import com.baize.security.FourDimPermissionGuard;
import com.baize.security.UserContext;
import com.baize.security.UserContextHolder;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 萃取工作台接口（仅数智配置管理员赵工可见，后端强制校验菜单与角色权）。
 */
@RestController
@RequestMapping("/api/extraction")
@RequiredArgsConstructor
public class ExtractionController {

    private final JdbcTemplate jdbcTemplate;
    private final FourDimPermissionGuard permissionGuard;

    @GetMapping("/drafts")
    public ApiResponse<List<Map<String, Object>>> listDrafts() {
        UserContext ctx = UserContextHolder.require();
        permissionGuard.assertMenuAccess(ctx, "extraction");

        List<Map<String, Object>> drafts = jdbcTemplate.query(
                """
                SELECT draft_code, draft_title, industry_domain, source_materials::text AS source_materials,
                       impact_scan_result::text AS impact_scan_result, status, created_by
                FROM extraction_draft
                ORDER BY id DESC
                """,
                (rs, rowNum) -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("draftCode", rs.getString("draft_code"));
                    row.put("draftTitle", rs.getString("draft_title"));
                    row.put("industryDomain", rs.getString("industry_domain"));
                    row.put("sourceMaterials", rs.getString("source_materials"));
                    row.put("impactScanResult", rs.getString("impact_scan_result"));
                    row.put("status", rs.getString("status"));
                    row.put("createdBy", rs.getString("created_by"));
                    return row;
                }
        );
        return ApiResponse.ok(drafts);
    }
}
