package com.posadvance.platform.accounting.internal.tax.service;

import com.posadvance.platform.accounting.api.tax.TaxReportConfigurationApi;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.sql.Timestamp;
import java.time.Instant;

@Component
public class TaxReportConfigurationReader implements TaxReportConfigurationApi {
    private final JdbcTemplate jdbc;
    public TaxReportConfigurationReader(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override
    public Configuration effectiveConfiguration(String merchantId, Instant asOf) {
        var point = Timestamp.from(asOf);
        return jdbc.query("""
                SELECT v.filing_period,v.calculation_method
                FROM accounting_schema.tax_profile_effective_timeline t
                JOIN accounting_schema.taxpayer_profile_versions v
                  ON v.merchant_id=t.merchant_id AND v.profile_version_id=t.profile_version_id
                WHERE t.merchant_id=? AND t.effective_from<=?
                  AND (t.effective_to IS NULL OR t.effective_to>?)
                """, (rs,n)->new Configuration(rs.getString(1),rs.getString(2)),
                merchantId,point,point).stream().findFirst().orElse(new Configuration(null,null));
    }
}
