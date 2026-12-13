package com.posadvance.platform.catalog.api.product;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * Trusted Product-to-Pricing initialization SPI.
 *
 * <p>This is not a public API. The Product caller owns actor authorization,
 * Merchant/Store scope and the Product creation transaction; implementations
 * run in that transaction and revalidate target Product/Store scope. Initial
 * selling price must be positive BigDecimal money.</p>
 */
public interface ProductPricingInitializationApi {

    Map<String, SystemProductPriceSummary> getSystemBasePrices(
            Collection<String> productIds);

    void initializeMerchantBasePrices(
            String merchantId, List<ProductBasePriceInitItem> items);

    void initializeMerchantPricesWithAudit(
            String merchantId, List<InitMerchantPriceCommand> commands);

    void createInitialPrice(String merchantId, CreateInitialPriceCommand command);

    record SystemProductPriceSummary(
            String productId,
            BigDecimal baseSalePrice,
            String currencyCode,
            Long version) {
    }

    record ProductBasePriceInitItem(
            String merchantProductId,
            BigDecimal baseSalePrice,
            String currencyCode) {
    }

    record InitMerchantPriceCommand(
            String merchantProductId,
            BigDecimal baseSalePrice,
            String currencyCode,
            String updatedByMembershipId) {
    }

    record CreateInitialPriceCommand(
            String merchantProductId,
            String storeId,
            BigDecimal baseSalePrice,
            String currencyCode,
            String pricingMode,
            String updatedByMembershipId) {
    }
}
