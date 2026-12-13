package com.posadvance.platform.catalog.api.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.util.List;

/** Batch quote request; Pricing enforces the existing maximum of 100 items. */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PriceBatchQuoteRequest {
    private String merchantId;
    private String storeId;
    private List<ItemQuote> items;

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class ItemQuote {
        private String merchantProductId;
        private String systemProductId;
        private BigDecimal quantity;
    }
}
