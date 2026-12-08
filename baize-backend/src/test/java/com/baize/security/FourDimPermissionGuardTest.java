package com.baize.security;

import com.baize.audit.AuditLogService;
import com.baize.common.BizException;
import com.baize.common.ErrorCode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

class FourDimPermissionGuardTest {

    private AuditLogService auditLogService;
    private FourDimPermissionGuard guard;
    private ViewProjectionService projectionService;

    private UserContext dispatcherZhang;
    private UserContext supervisorWang;

    @BeforeEach
    void setUp() {
        auditLogService = Mockito.mock(AuditLogService.class);
        when(auditLogService.recordIntercept(any(), anyString(), anyString(), anyString(), any()))
                .thenReturn("TRC-DENY-TEST001");
        guard = new FourDimPermissionGuard(auditLogService);
        projectionService = new ViewProjectionService();

        dispatcherZhang = UserContext.builder()
                .userCode("EMP_ZHANG")
                .displayName("张调度")
                .roleCode("DEPOT_DISPATCHER")
                .roleName("场站调度员")
                .depotId("DEPOT_WEST")
                .depotName("公交城西场站")
                .allowedMenus(List.of("workspace", "events", "knowledge"))
                .allowedDatasources(List.of("DS_HOSTED_BUS", "DS_MOCK_OA"))
                .allowedDepotIds(List.of("DEPOT_WEST"))
                .rowScopeMode("DEPOT")
                .allowedKbIds(List.of("KB_BUS_SAFE", "KB_OA_HR"))
                .allowedActions(List.of("ACTION_DISPATCH_WORKORDER", "ACTION_OA_LEAVE"))
                .sodReadonly(false)
                .build();

        supervisorWang = UserContext.builder()
                .userCode("EMP_WANG")
                .displayName("王主管")
                .roleCode("GROUP_SUPERVISOR")
                .roleName("集团运营监管")
                .depotId("GROUP_HQ")
                .depotName("集团总部监管中心")
                .allowedMenus(List.of("workspace", "events", "knowledge", "audit"))
                .allowedDatasources(List.of("DS_HOSTED_BUS", "DS_WATER_SCADA"))
                .allowedDepotIds(List.of("DEPOT_WEST", "DEPOT_EAST", "STATION_WATER_N1"))
                .rowScopeMode("GROUP_READONLY")
                .allowedKbIds(List.of("KB_BUS_SAFE", "KB_FIN_SECRET"))
                .allowedActions(List.of("ACTION_GROUP_SUPERVISE", "ACTION_AUDIT_REPLAY"))
                .sodReadonly(true)
                .build();
    }

    @Test
    void dispatcherBlockedFromCrossDepotAccess() {
        assertDoesNotThrow(() -> guard.assertDepotAccess(dispatcherZhang, "DEPOT_WEST"));
        BizException ex = assertThrows(BizException.class,
                () -> guard.assertDepotAccess(dispatcherZhang, "DEPOT_EAST"));
        assertEquals(ErrorCode.PERM_DEPOT_DENIED, ex.getErrorCode());
    }

    @Test
    void dispatcherBlockedFromConfidentialFinanceKb() {
        assertDoesNotThrow(() -> guard.assertKbAccess(dispatcherZhang, "KB_BUS_SAFE"));
        BizException ex = assertThrows(BizException.class,
                () -> guard.assertKbAccess(dispatcherZhang, "KB_FIN_SECRET"));
        assertEquals(ErrorCode.KB_BUSINESS_AUTH_DENIED, ex.getErrorCode());
    }

    @Test
    void supervisorBlockedBySodFromFrontlineWorkOrderMutation() {
        BizException ex = assertThrows(BizException.class,
                () -> guard.assertActionAccess(supervisorWang, "ACTION_DISPATCH_WORKORDER", "DEPOT_WEST", null));
        assertEquals(ErrorCode.PERM_SOD_VIOLATION, ex.getErrorCode());
    }

    @Test
    void dispatcherBlockedFromProxyOaLeaveForOthers() {
        assertDoesNotThrow(() -> guard.assertActionAccess(dispatcherZhang, "ACTION_OA_LEAVE", "DEPOT_WEST", "EMP_ZHANG"));
        BizException ex = assertThrows(BizException.class,
                () -> guard.assertActionAccess(dispatcherZhang, "ACTION_OA_LEAVE", "DEPOT_WEST", "EMP_LI"));
        assertEquals(ErrorCode.PERM_ACTION_DENIED, ex.getErrorCode());
    }

    @Test
    void viewProjectionPrunesColumnsByRole() {
        Map<String, Object> raw = Map.of(
                "assetCode", "粤A·88210",
                "faultCode", "BMS-HVIL-04",
                "estimatedCost", 120
        );
        Map<String, Object> roleViewConfig = Map.of(
                "DEPOT_DISPATCHER", Map.of(
                        "visibleFields", List.of("assetCode", "estimatedCost"),
                        "actions", List.of("ACTION_DISPATCH_WORKORDER", "ACTION_REPAIR_FEEDBACK")
                )
        );
        Map<String, Object> projected = projectionService.projectProperties(raw, roleViewConfig, dispatcherZhang);
        assertEquals(2, projected.size());
        assertFalse(projected.containsKey("faultCode"));

        List<String> actions = projectionService.resolveAuthorizedActions(roleViewConfig, dispatcherZhang);
        assertEquals(List.of("ACTION_DISPATCH_WORKORDER"), actions);
    }
}
