package com.posadvance.platform.catalog.api.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;

/**
 * Internal price-quote request. Merchant/Store identifiers are scope claims
 * that the Pricing implementation must verify against the verified actor and
 * Product ownership; they are never sufficient authorization by themselves.
 * {@code systemProductId} is optional source-template evidence and does not
 * authorize a SYSTEM_BASE fallback.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PriceQuoteRequest {
    private String merchantId;
    private String storeId;
    private String merchantProductId;
    private String systemProductId;
    private BigDecimal quantity;
}
