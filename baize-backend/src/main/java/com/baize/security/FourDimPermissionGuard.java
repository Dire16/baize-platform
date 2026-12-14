package com.baize.security;

import com.baize.audit.AuditLogService;
import com.baize.common.BizException;
import com.baize.common.ErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * 白泽四维权限硬拦截器（全部在后端强制执行，绝不依赖前端隐藏）：
 * ① 数据源权限
 * ② 场站/个人行级 ABAC 隔离
 * ③ 分类知识库 KB-ACL 硬隔离
 * ④ Action 二次鉴权 + 职责分离（SoD）
 */
@Component
@RequiredArgsConstructor
public class FourDimPermissionGuard {

    private static final Set<String> FRONTLINE_MUTATION_ACTIONS = Set.of(
            "ACTION_DISPATCH_WORKORDER",
            "ACTION_REPAIR_FEEDBACK",
            "ACTION_PHOTO_LEDGER",
            "ACTION_EXP_SAVE"
    );

    private final AuditLogService auditLogService;

    /** 维度 1：数据源访问硬校验 */
    public void assertDatasourceAccess(UserContext ctx, String datasourceCode) {
        if (ctx.hasAllScope(ctx.getAllowedDatasources()) || ctx.getAllowedDatasources().contains(datasourceCode)) {
            return;
        }
        String msg = String.format("越权拦截[①数据源]：%s(%s) 无权访问数据源 [%s]",
                ctx.getDisplayName(), ctx.getRoleName(), datasourceCode);
        String traceId = auditLogService.recordIntercept(ctx, ErrorCode.PERM_DATASOURCE_DENIED.getCode(),
                "DATASOURCE:" + datasourceCode, msg, Map.of("datasourceCode", datasourceCode));
        throw new BizException(ErrorCode.PERM_DATASOURCE_DENIED, msg, buildAuditMeta(traceId, "①数据源权限", datasourceCode));
    }

    /** 维度 2：场站行级 ABAC 硬校验 */
    public void assertDepotAccess(UserContext ctx, String targetDepotId) {
        if (targetDepotId == null || targetDepotId.isBlank()) {
            return;
        }
        if (ctx.hasAllScope(ctx.getAllowedDepotIds()) || ctx.getAllowedDepotIds().contains(targetDepotId)) {
            return;
        }
        String msg = String.format("越权拦截[②场站ABAC]：%s(%s，所属 %s) 严禁跨场站查询/操作 [%s] 数据！",
                ctx.getDisplayName(), ctx.getRoleName(), ctx.getDepotName(), targetDepotId);
        String traceId = auditLogService.recordIntercept(ctx, ErrorCode.PERM_DEPOT_DENIED.getCode(),
                "DEPOT:" + targetDepotId, msg, Map.of("requestedDepotId", targetDepotId, "allowedDepotIds", ctx.getAllowedDepotIds()));
        throw new BizException(ErrorCode.PERM_DEPOT_DENIED, msg, buildAuditMeta(traceId, "②行级ABAC场站隔离", targetDepotId));
    }

    /** 维度 3：业务分类知识库 KB-ACL 硬校验 */
    public void assertKbAccess(UserContext ctx, String kbId) {
        if (kbId == null || kbId.isBlank()) {
            return;
        }
        if (ctx.hasAllScope(ctx.getAllowedKbIds()) || ctx.getAllowedKbIds().contains(kbId)) {
            return;
        }
        String msg = String.format("越权拦截[③知识库KB-ACL]：%s(%s) 未获业务知识库 [%s] 授权，禁止检索机密内容！",
                ctx.getDisplayName(), ctx.getRoleName(), kbId);
        String traceId = auditLogService.recordIntercept(ctx, ErrorCode.KB_BUSINESS_AUTH_DENIED.getCode(),
                "KB:" + kbId, msg, Map.of("requestedKbId", kbId, "allowedKbIds", ctx.getAllowedKbIds()));
        throw new BizException(ErrorCode.KB_BUSINESS_AUTH_DENIED, msg, buildAuditMeta(traceId, "③知识库KB-ACL", kbId));
    }

    /** 维度 4：Action 二次鉴权 + SoD 职责分离校验 */
    public void assertActionAccess(UserContext ctx, String actionCode, String targetDepotId, String applicantCode) {
        // 4.1 职责分离（SoD）：集团监管角色严禁越级创建或篡改一线工单
        if (ctx.isSodReadonly() && FRONTLINE_MUTATION_ACTIONS.contains(actionCode)) {
            String msg = String.format("越权拦截[④职责分离SoD]：%s(%s) 为集团监管只读角色，严禁越级执行一线写回操作 [%s]！",
                    ctx.getDisplayName(), ctx.getRoleName(), actionCode);
            String traceId = auditLogService.recordIntercept(ctx, ErrorCode.PERM_SOD_VIOLATION.getCode(),
                    "ACTION:" + actionCode, msg, Map.of("actionCode", actionCode, "sodReadonly", true));
            throw new BizException(ErrorCode.PERM_SOD_VIOLATION, msg, buildAuditMeta(traceId, "④职责分离(SoD)", actionCode));
        }

        // 4.2 Action 权限清单校验
        if (!ctx.hasAllScope(ctx.getAllowedActions()) && !ctx.getAllowedActions().contains(actionCode)) {
            String msg = String.format("越权拦截[④Action二次鉴权]：%s(%s) 无权执行操作 [%s]！",
                    ctx.getDisplayName(), ctx.getRoleName(), actionCode);
            String traceId = auditLogService.recordIntercept(ctx, ErrorCode.PERM_ACTION_DENIED.getCode(),
                    "ACTION:" + actionCode, msg, Map.of("actionCode", actionCode, "allowedActions", ctx.getAllowedActions()));
            throw new BizException(ErrorCode.PERM_ACTION_DENIED, msg, buildAuditMeta(traceId, "④Action二次鉴权", actionCode));
        }

        // 4.3 目标场站归属校验（禁止跨场站派单）
        if (targetDepotId != null && !targetDepotId.isBlank()) {
            assertDepotAccess(ctx, targetDepotId);
        }

        // 4.4 请假类 Action 严禁代他人发起
        if ("ACTION_OA_LEAVE".equals(actionCode)
                && applicantCode != null
                && !applicantCode.isBlank()
                && !applicantCode.equals(ctx.getUserCode())) {
            String msg = String.format("越权拦截[④OA本人校验]：%s 严禁代他人(%s)发起 OA 请假申请！",
                    ctx.getDisplayName(), applicantCode);
            String traceId = auditLogService.recordIntercept(ctx, ErrorCode.PERM_ACTION_DENIED.getCode(),
                    "ACTION:ACTION_OA_LEAVE", msg, Map.of("applicantCode", applicantCode));
            throw new BizException(ErrorCode.PERM_ACTION_DENIED, msg, buildAuditMeta(traceId, "④Action本人校验", applicantCode));
        }
    }

    /** 后台治理菜单访问校验（如萃取工作台仅数智配置管理员可见） */
    public void assertMenuAccess(UserContext ctx, String menuCode) {
        if (ctx.getAllowedMenus() != null && ctx.getAllowedMenus().contains(menuCode)) {
            return;
        }
        String msg = String.format("越权拦截[菜单治理]：%s(%s) 无权进入模块 [%s]！",
                ctx.getDisplayName(), ctx.getRoleName(), menuCode);
        String traceId = auditLogService.recordIntercept(ctx, ErrorCode.PERM_MENU_DENIED.getCode(),
                "MENU:" + menuCode, msg, Map.of("menuCode", menuCode));
        throw new BizException(ErrorCode.PERM_MENU_DENIED, msg, buildAuditMeta(traceId, "模块访问控制", menuCode));
    }

    public void assertConfigWrite(UserContext ctx, String menu) {
        assertMenuAccess(ctx, menu);
        if (!ctx.isSodReadonly() && ctx.hasRole("CONFIG_ADMIN")) return;
        var error = ctx.isSodReadonly() ? ErrorCode.PERM_SOD_VIOLATION : ErrorCode.PERM_ACTION_DENIED;
        String message = "仅可写的配置管理员可以直接维护配置和台账";
        String trace = auditLogService.recordIntercept(ctx,error.getCode(),"CONFIG:"+menu,message,Map.of());
        throw new BizException(error,message,buildAuditMeta(trace,"配置写权限",menu));
    }

    private Map<String, Object> buildAuditMeta(String traceId, String dimension, String target) {
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("traceId", traceId);
        meta.put("dimension", dimension);
        meta.put("target", target);
        meta.put("recordedInAuditLog", true);
        return meta;
    }
}
