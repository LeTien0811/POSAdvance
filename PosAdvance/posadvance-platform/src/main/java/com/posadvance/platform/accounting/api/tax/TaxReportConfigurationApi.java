package com.posadvance.platform.accounting.api.tax;

import java.time.Instant;

/** Minimal effective configuration for an already-authorized merchant report. */
public interface TaxReportConfigurationApi {
    record Configuration(String filingPeriod, String calculationMethod) { }
    Configuration effectiveConfiguration(String merchantId, Instant asOf);
}
