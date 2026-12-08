package com.baize.adapter;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 双模数据适配路由器：按 onto_object_type.adapter_mode 自动选择内置轻托管或外部系统适配器。
 */
@Component
@RequiredArgsConstructor
public class DataSourceAdapterRouter {

    private final JdbcTemplate jdbcTemplate;
    private final HostedLedgerAdapter hostedLedgerAdapter;
    private final MockLegacyAdapter mockLegacyAdapter;

    public DataSourceAdapter resolveByObjectType(String objectTypeCode) {
        if (objectTypeCode == null || objectTypeCode.isBlank()) {
            return hostedLedgerAdapter;
        }
        List<String> modes = jdbcTemplate.query(
                "SELECT adapter_mode FROM onto_object_type WHERE type_code = ?",
                (rs, rowNum) -> rs.getString(1),
                objectTypeCode
        );
        String mode = modes.isEmpty() ? "HOSTED_LEDGER" : modes.get(0);
        return resolveByMode(mode);
    }

    public DataSourceAdapter resolveByMode(String adapterMode) {
        if ("MOCK_LEGACY".equalsIgnoreCase(adapterMode) || "HTTP_REST".equalsIgnoreCase(adapterMode)) {
            return mockLegacyAdapter;
        }
        return hostedLedgerAdapter;
    }
}
