package com.baize.adapter;

import com.baize.security.UserContext;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 外部连接器模拟器（一期模拟 OA/排班/机务/SCADA，二期无缝替换为真实 HttpRestAdapter）。
 */
@Component
public class MockLegacyAdapter implements DataSourceAdapter {

    @Override
    public String adapterMode() {
        return "MOCK_LEGACY";
    }

    @Override
    public List<OntoObjectRecord> query(String objectType, Map<String, Object> filters, UserContext ctx) {
        return Collections.emptyList();
    }

    @Override
    public Map<String, Object> executeWrite(String actionCode, Map<String, Object> formData, UserContext ctx) {
        return Map.of(
                "adapterMode", adapterMode(),
                "actionCode", actionCode,
                "externalRefNo", "OA-2026-" + UUID.randomUUID().toString().substring(0, 4).toUpperCase(),
                "status", "MOCK_WRITTEN"
        );
    }
}
