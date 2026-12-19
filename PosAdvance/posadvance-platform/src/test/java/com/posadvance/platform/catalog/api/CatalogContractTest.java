package com.posadvance.platform.catalog.api;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.posadvance.platform.catalog.api.dto.EffectiveProductPriceDto;
import com.posadvance.platform.catalog.api.dto.OrderPromotionContracts;
import com.posadvance.platform.catalog.api.dto.PriceQuoteResponse;
import com.posadvance.platform.catalog.api.dto.ProductSummaryDto;
import com.posadvance.platform.catalog.api.enums.PriceSource;
import com.posadvance.platform.catalog.api.enums.PromotionPricingMethod;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CatalogContractTest {

    @Test
    void permissionConstantsKeepExistingCallSiteCodes() {
        assertEquals("PRICE_MANAGEMENT", CatalogPermissions.PRICE_MANAGEMENT);
        assertEquals("INVENTORY_OVERVIEW", CatalogPermissions.INVENTORY_OVERVIEW);
        assertEquals("STOCK_TRANSFER_REVERSAL", CatalogPermissions.STOCK_TRANSFER_REVERSAL);
    }

    @Test
    void productSummaryRequiresMerchantCategoryTrackingAndKnownStatus() {
        ProductSummaryDto product = new ProductSummaryDto(
                "product-1", "merchant-1", null, "category-1", "Coffee", "SKU-1",
                "PCS", true, "ACTIVE", "initial-1", "GOODS", "RATE_8");

        assertTrue(product.isActive());
        assertEquals("initial-1", product.getSourceTemplateId());
        assertEquals("GOODS", product.productKind());
        assertEquals("RATE_8", product.vatClassification());
        assertThrows(IllegalArgumentException.class, () -> new ProductSummaryDto(
                "product-1", "merchant-1", null, null, "Coffee", null,
                "PCS", true, "ACTIVE", null));
        assertThrows(IllegalArgumentException.class, () -> new ProductSummaryDto(
                "product-1", "merchant-1", null, "category-1", "Coffee", null,
                "PCS", true, "active", null));
        assertThrows(IllegalArgumentException.class, () -> new ProductSummaryDto(
                "product-1", "merchant-1", null, "category-1", "Coffee", null,
                "PCS", false, "ACTIVE", null, "UNKNOWN_KIND", "RATE_8"));
    }

    @Test
    void unconfiguredEffectivePriceCannotMasqueradeAsZeroPrice() {
        EffectiveProductPriceDto unconfigured = EffectiveProductPriceDto.builder()
                .merchantProductId("product-1")
                .currencyCode("VND")
                .priceConfigured(false)
                .build();

        assertFalse(unconfigured.priceConfigured());
        // Gia 0 da cau hinh la hop le (hang mien phi/tang, ADR Dot 4),
        // phan biet voi chua cau hinh gia.
        EffectiveProductPriceDto configuredZero = EffectiveProductPriceDto.builder()
                .merchantProductId("product-1")
                .baseSalePrice(BigDecimal.ZERO)
                .effectivePrice(BigDecimal.ZERO)
                .currencyCode("VND")
                .priceConfigured(true)
                .priceSource(PriceSource.MERCHANT_BASE)
                .priceVersion(0L)
                .sourcePriceId("price-1")
                .build();
        assertTrue(configuredZero.priceConfigured());
        assertEquals(0, configuredZero.effectivePrice().signum());
        // Chua cau hinh thi khong duoc mang gia nao, ke ca 0.
        assertThrows(IllegalArgumentException.class, () -> EffectiveProductPriceDto.builder()
                .merchantProductId("product-1")
                .baseSalePrice(BigDecimal.ZERO)
                .effectivePrice(BigDecimal.ZERO)
                .currencyCode("VND")
                .priceConfigured(false)
                .build());
    }

    @Test
    void frozenQuoteRoundTripsThroughJson() throws Exception {
        PriceQuoteResponse quote = PriceQuoteResponse.builder()
                .merchantId("merchant-1")
                .storeId("store-1")
                .merchantProductId("product-1")
                .quantity(new BigDecimal("2"))
                .baseUnitPrice(new BigDecimal("10000"))
                .unitPriceAfterDiscount(new BigDecimal("9000"))
                .lineSubtotal(new BigDecimal("20000"))
                .lineDiscountTotal(new BigDecimal("2000"))
                .lineTotal(new BigDecimal("18000"))
                .currencyCode("VND")
                .priceSource(PriceSource.MERCHANT_BASE)
                .sourcePriceId("price-1")
                .priceVersion(3L)
                .calculatedAt(LocalDateTime.of(2026, 12, 12, 7, 0))
                .appliedPromotions(List.of(PriceQuoteResponse.PromotionDetails.builder()
                        .promotionId("promotion-1")
                        .promotionVersion(1L)
                        .promotionItemId("item-1")
                        .name("Sale")
                        .pricingMethod(PromotionPricingMethod.PERCENT_OFF)
                        .value(BigDecimal.TEN)
                        .minQuantity(BigDecimal.ONE)
                        .unitPriceBefore(new BigDecimal("10000"))
                        .unitPriceAfter(new BigDecimal("9000"))
                        .applied(true)
                        .reason("APPLIED")
                        .build()))
                .build();
        ObjectMapper mapper = new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

        PriceQuoteResponse restored = mapper.readValue(
                mapper.writeValueAsString(quote), PriceQuoteResponse.class);

        assertEquals("merchant-1", restored.getMerchantId());
        assertEquals(PriceSource.MERCHANT_BASE, restored.getPriceSource());
        assertEquals(0, new BigDecimal("18000").compareTo(restored.getLineTotal()));
        assertEquals("promotion-1", restored.getAppliedPromotions().get(0).getPromotionId());
    }

    @Test
    void orderPromotionRuleDefensivelyCopiesScopeSets() {
        Set<String> stores = new HashSet<>(Set.of("store-1"));
        OrderPromotionContracts.Rule rule = new OrderPromotionContracts.Rule(
                "promotion-1", 1L, "merchant-1", true, stores, Set.of(), false,
                new BigDecimal("100000"), PromotionPricingMethod.AMOUNT_OFF,
                new BigDecimal("10000"), null, "VND",
                LocalDateTime.of(2026, 12, 12, 0, 0),
                LocalDateTime.of(2026, 12, 13, 0, 0),
                OrderPromotionContracts.Policy.BEST_PRICE, 0);

        stores.add("store-2");

        assertEquals(Set.of("store-1"), rule.storeIds());
        assertThrows(UnsupportedOperationException.class, () -> rule.storeIds().add("store-3"));
    }
}
