package com.posadvance.platform.catalog.api.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/** Batch quote result with line evidence and BigDecimal totals. */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PriceBatchQuoteResponse {
    private String merchantId;
    private String storeId;
    private List<PriceQuoteResponse> items;
    private BigDecimal totalSubtotal;
    private BigDecimal totalDiscount;
    private BigDecimal totalFinal;
    private LocalDateTime calculatedAt;
}
