package com.baize.adapter;

import com.baize.security.UserContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.*;

/**
 * 外部连接器适配器（模拟企业 OA / 排班 / 机务 / SCADA / ERP 外部系统）。
 * 与 HostedLedgerAdapter 共享统一本体语义，支持平滑切换零损耗继承。
 */
@Component
@RequiredArgsConstructor
public class MockLegacyAdapter implements DataSourceAdapter {

    private final HostedLedgerAdapter hostedLedgerAdapter;

    @Override
    public String adapterMode() {
        return "MOCK_LEGACY";
    }

    @Override
    public List<OntoObjectRecord> query(String objectType, Map<String, Object> filters, UserContext ctx) {
        return hostedLedgerAdapter.query(objectType, filters, ctx);
    }

    @Override
    public Map<String, Object> executeWrite(String actionCode, Map<String, Object> formData, UserContext ctx) {
        String prefix = "ACTION_OA_LEAVE".equals(actionCode) ? "OA-2026-" : "ERP-2026-";
        String externalRefNo = prefix + UUID.randomUUID().toString().substring(0, 5).toUpperCase();

        Map<String, Object> mutable = new LinkedHashMap<>(formData != null ? formData : Map.of());
        String targetCode = mutable.get("instanceCode") != null ? String.valueOf(mutable.get("instanceCode"))
                : (mutable.get("incidentCode") != null ? String.valueOf(mutable.get("incidentCode")) : null);

        if (targetCode != null && !targetCode.isBlank()) {
            String newStatus = mutable.get("status") != null ? String.valueOf(mutable.get("status")) : null;
            String newOwner = mutable.get("assigneeCode") != null ? String.valueOf(mutable.get("assigneeCode")) : null;
            hostedLedgerAdapter.updateInstance(targetCode, null, newStatus, null, newOwner, externalRefNo, mutable, ctx);
        }

        Map<String, Object> receipt = new LinkedHashMap<>();
        receipt.put("adapterMode", adapterMode());
        receipt.put("actionCode", actionCode);
        receipt.put("externalRefNo", externalRefNo);
        receipt.put("receiptNo", externalRefNo);
        receipt.put("instanceCode", targetCode);
        receipt.put("status", "EXTERNAL_SYNCED");
        return receipt;
    }
}
