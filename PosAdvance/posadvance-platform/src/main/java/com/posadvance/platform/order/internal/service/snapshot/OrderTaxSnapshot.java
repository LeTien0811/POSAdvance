package com.posadvance.platform.order.internal.service.snapshot;

import com.posadvance.platform.accounting.api.tax.TaxRateBreakdownDto;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * Immutable Order Tax Snapshot stored as JSONB in order_schema.orders.tax_quote_snapshot.
 * Encapsulates full tax and financial snapshot with versioned schema for long-term auditability.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class OrderTaxSnapshot {

    public static final String CURRENT_SCHEMA_VERSION = "1.0.0";

    @Builder.Default
    private String schemaVersion = CURRENT_SCHEMA_VERSION;

    private String quoteId;
    private String orderId;
    private String merchantId;
    private String storeId;
    private String taxpayerProfileVersion;
    private String taxPolicyVersion;
    private String calculationMethod;
    private String calculationStatus;
    private String roundingPolicy;
    private String currency;

    private Instant quoteAt;
    private Instant taxPointAt;

    private BigDecimal totalTaxableBase;
    private BigDecimal totalVatAmount;
    private BigDecimal totalNonTaxableAmount;
    private BigDecimal totalOutsideScopeAmount;
    private BigDecimal totalOrderDiscount;
    private BigDecimal totalPayableAmount;
    private BigDecimal roundingDifference;

    private List<OrderItemMoneySnapshot> lines;
    private List<TaxRateBreakdownDto> taxBreakdowns;
    private TaxAuditMetadata auditMetadata;
}

