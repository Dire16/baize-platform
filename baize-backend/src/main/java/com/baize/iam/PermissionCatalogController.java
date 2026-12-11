package com.baize.iam;

import com.baize.common.ApiResponse;
import com.baize.security.FourDimPermissionGuard;
import com.baize.security.UserContext;
import com.baize.security.UserContextHolder;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.*;

/**
 * 权限字典聚合接口：
 * 动态汇总平台菜单、数据源、部门组织树、知识库与 Action 清单，供角色/用户授权弹窗可视化勾选。
 */
@RestController
@RequestMapping("/api/iam")
@RequiredArgsConstructor
public class PermissionCatalogController {

    private final JdbcTemplate jdbcTemplate;
    private final DepartmentService departmentService;
    private final FourDimPermissionGuard permissionGuard;

    @GetMapping("/permission-catalog")
    public ApiResponse<Map<String, Object>> catalog() {
        UserContext ctx = UserContextHolder.require();
        permissionGuard.assertMenuAccess(ctx, "iam");

        List<Map<String, String>> menus = List.of(
                item("workspace", "智能协同工作台", "日常对话研判与协同处置"),
                item("events", "事件与工单中心", "台账列表与交接待办"),
                item("knowledge", "知识库与规章", "SOP 手册与 SpEL 强制规章"),
                item("audit", "审计与监管复盘", "全链路审计账本与耗时 X 光"),
                item("extraction", "萃取工作台", "多源素材萃取四合一草稿发布"),
                item("ontology", "本体与能力编排", "元本体、关系、动作与连接器编排"),
                item("iam", "系统管理", "组织部门、角色模板、用户账号与行业域配置"),
                item("governance", "权限治理与优化", "四维权限全景与 L1-L3 过程改进")
        );

        List<Map<String, String>> datasources = new ArrayList<>(List.of(
                item("ALL", "全平台数据源", "允许访问所有已接入与轻托管数据源"),
                item("DS_HOSTED_BUS", "公交轻托管台账库", "白泽内置轻托管本体实例"),
                item("DS_MOCK_OA", "集团 OA 考勤系统", "请假与排班外部连接器"),
                item("DS_MOCK_DISPATCH", "公交调度派工系统", "车辆调度外部连接器"),
                item("DS_WATER_SCADA", "水务 SCADA 监测库", "泵站压力与机组实时监测")
        ));
        Set<String> seenDs = new LinkedHashSet<>(List.of("ALL", "DS_HOSTED_BUS", "DS_MOCK_OA", "DS_MOCK_DISPATCH", "DS_WATER_SCADA"));
        try {
            jdbcTemplate.query(
                    "SELECT connector_code, connector_name FROM sys_connector_config WHERE status = 'ACTIVE' ORDER BY id ASC",
                    rs -> {
                        String code = rs.getString("connector_code");
                        if (seenDs.add(code)) {
                            datasources.add(item(code, rs.getString("connector_name"), "已注册外部连接器"));
                        }
                    }
            );
        } catch (Exception ignored) {
            // 容错：若连接器表尚未初始化数据不影响字典返回
        }

        List<Map<String, String>> knowledgeBases = new ArrayList<>();
        knowledgeBases.add(item("ALL", "全部业务知识库", "不限分类检索所有知识库"));
        jdbcTemplate.query(
                """
                SELECT kb_id, kb_name, doc_type, security_level
                FROM kb_space
                WHERE status = 'ACTIVE'
                ORDER BY CASE WHEN doc_type = 'RULES' THEN 0 ELSE 1 END, id ASC
                """,
                rs -> {
                    String desc = ("RULES".equals(rs.getString("doc_type")) ? "强制规章库" : "参考技术手册")
                            + " · " + rs.getString("security_level");
                    knowledgeBases.add(item(rs.getString("kb_id"), rs.getString("kb_name"), desc));
                }
        );

        List<Map<String, String>> actions = new ArrayList<>();
        actions.add(item("ALL", "全部受控动作", "允许执行全平台已发布 Action"));
        Set<String> seenAct = new LinkedHashSet<>(List.of("ALL"));
        jdbcTemplate.query(
                """
                SELECT action_code, action_name, target_object_type
                FROM action_definition
                WHERE status = 'ACTIVE'
                ORDER BY id ASC
                """,
                rs -> {
                    String code = rs.getString("action_code");
                    if (seenAct.add(code)) {
                        actions.add(item(code, rs.getString("action_name"), "目标本体：" + rs.getString("target_object_type")));
                    }
                }
        );
        // 补齐内置特殊动作编码
        for (Map<String, String> extra : List.of(
                item("ACTION_PHOTO_LEDGER", "拍照轻托管建单", "一线纸质单拍照建单"),
                item("ACTION_EXP_SAVE", "沉淀老师傅实战经验", "挂载排障秘籍经验卡"),
                item("ACTION_GROUP_SUPERVISE", "集团督办催办", "监管督办（不篡改一线单）"),
                item("ACTION_AUDIT_REPLAY", "审计账本复盘调阅", "全链路审计快照调阅")
        )) {
            if (seenAct.add(extra.get("code"))) {
                actions.add(extra);
            }
        }

        List<Map<String, String>> rowScopeModes = List.of(
                item("OWNER_ONLY", "仅本人责任单 (OWNER_ONLY)", "仅可见分派给本人或本人发起的实例"),
                item("DEPOT", "本部门/场站域 (DEPOT)", "可见授权部门及下级子部门的业务台账"),
                item("GROUP_READONLY", "跨场站监管只读 (GROUP_READONLY)", "跨多部门只读督办，配合 SoD 防篡改"),
                item("ALL", "全集团全域 (ALL)", "不限部门范围访问全平台数据")
        );

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("menus", menus);
        result.put("datasources", datasources);
        result.put("departments", departmentService.listDepartmentsWithTree(true));
        result.put("knowledgeBases", knowledgeBases);
        result.put("actions", actions);
        result.put("rowScopeModes", rowScopeModes);
        return ApiResponse.ok(result);
    }

    private Map<String, String> item(String code, String label, String desc) {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("code", code);
        m.put("label", label);
        m.put("description", desc);
        return m;
    }
}
