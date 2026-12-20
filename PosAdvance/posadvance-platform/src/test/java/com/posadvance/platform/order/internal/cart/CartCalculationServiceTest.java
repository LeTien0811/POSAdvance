package com.posadvance.platform.order.internal.cart;

import com.posadvance.platform.accounting.api.tax.TaxCalculationFacade;
import com.posadvance.platform.accounting.api.tax.TaxCategory;
import com.posadvance.platform.accounting.api.tax.TaxQuoteLineResult;
import com.posadvance.platform.accounting.api.tax.TaxQuoteRequest;
import com.posadvance.platform.accounting.api.tax.TaxQuoteResult;
import com.posadvance.platform.catalog.api.enums.PromotionPricingMethod;
import com.posadvance.platform.category.api.dto.CategorySummaryView;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.inventory.api.InventoryHoldApi;
import com.posadvance.platform.price.api.PricingQueryApi;
import com.posadvance.platform.price.api.PromotionEvaluationApi;
import com.posadvance.platform.product.api.ProductCatalogQueryApi;
import com.posadvance.platform.product.api.ProductUomQueryApi;
import com.posadvance.platform.product.api.VatClassificationApi;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 6A-3: calculation giỏ theo (productId, unitCode) — giá bốn tầng,
 * khuyến mãi đúng đơn vị, VAT động sau khuyến mãi, tồn cảnh báo.
 */
class CartCalculationServiceTest {

    private static final String MERCHANT = "merchant-1";
    private static final String STORE = "store-1";
    private static final String PRODUCT = "product-1";

    private ProductCatalogQueryApi catalog;
    private ProductUomQueryApi productUom;
    private PricingQueryApi pricing;
    private PromotionEvaluationApi promotions;
    private VatClassificationApi vats;
    private TaxCalculationFacade tax;
    private InventoryHoldApi inventory;
    private CartCalculationService service;

    @Test
    void legacyClassifiedCreditFreezeKeepsSnapshotButMustMatchCurrentMethod() {
        var quote = mock(com.posadvance.platform.order.api.cart.CartContracts.LineCalculation.class);
        when(quote.vatClassificationCode()).thenReturn("VAT_10");
        when(quote.vatTaxTreatment()).thenReturn("TAXABLE");
        when(quote.taxableBase()).thenReturn(BigDecimal.valueOf(100000));
        when(quote.vatAmount()).thenReturn(BigDecimal.valueOf(10000));
        var prep = legacyPreparation(quote);
        var credit = com.posadvance.platform.accounting.api.tax.TaxCalculationMethod.CREDIT_METHOD;
        service.validateFrozenTax(MERCHANT, STORE, prep);
        verify(tax).requireEffectiveMethod(eq(MERCHANT), any(), eq(credit));
        org.mockito.Mockito.doThrow(new com.posadvance.platform.accounting.api.tax.TaxResolutionException(
                "TAX_METHOD_MISMATCH", MERCHANT, "Current profile is Direct"))
                .when(tax).requireEffectiveMethod(eq(MERCHANT), any(), eq(credit));
        var ex = assertThrows(BusinessException.class, () -> service.validateFrozenTax(MERCHANT, STORE, prep));
        assertEquals("CART_PREPARATION_CHANGED", ex.getErrorCode());
        verify(tax, org.mockito.Mockito.never()).calculateTaxQuote(any());
    }

    @Test
    void legacyUnclassifiedQuoteIsNotGuessedAsCredit() {
        var quote = mock(com.posadvance.platform.order.api.cart.CartContracts.LineCalculation.class);
        var ex = assertThrows(BusinessException.class,
                () -> service.validateFrozenTax(MERCHANT, STORE, legacyPreparation(quote)));
        assertEquals("CART_PREPARATION_CHANGED", ex.getErrorCode());
        verify(tax, org.mockito.Mockito.never()).requireEffectiveMethod(any(), any(), any());
    }

    private com.posadvance.platform.order.api.cart.CartContracts.Preparation legacyPreparation(
            com.posadvance.platform.order.api.cart.CartContracts.LineCalculation quote) {
        var line = new com.posadvance.platform.order.api.cart.CartContracts.PreparedLine(
                UUID.randomUUID(), PRODUCT, BigDecimal.ONE, "s", "e", 1L, null, null, "PIECE", quote);
        return new com.posadvance.platform.order.api.cart.CartContracts.Preparation(UUID.randomUUID(),
                UUID.randomUUID(), 1L, "VND", BigDecimal.valueOf(110000), java.time.Instant.now(), List.of(line));
    }

    @BeforeEach
    void setUp() {
        catalog = mock(ProductCatalogQueryApi.class);
        productUom = mock(ProductUomQueryApi.class);
        pricing = mock(PricingQueryApi.class);
        promotions = mock(PromotionEvaluationApi.class);
        vats = mock(VatClassificationApi.class);
        tax = mock(TaxCalculationFacade.class);
        inventory = mock(InventoryHoldApi.class);
        service = new CartCalculationService(catalog, productUom, pricing,
                promotions, vats, tax, inventory);

        when(productUom.findSummariesByIds(eq(MERCHANT), anyCollection()))
                .thenReturn(Map.of(PRODUCT, summary("ACTIVE", "ACTIVE", "VAT_10")));
        when(catalog.findStoreSellableSettings(eq(MERCHANT), eq(STORE), anyCollection()))
                .thenReturn(Map.of(PRODUCT,
                        new ProductCatalogQueryApi.StoreSellableSetting(
                                PRODUCT, true, true, null)));
        when(productUom.validateProductUomForTransaction(eq(MERCHANT), anyCollection()))
                .thenAnswer(invocation -> {
                    Map<ProductCatalogQueryApi.ProductUomKey,
                            ProductCatalogQueryApi.ProductUomView> result = new java.util.HashMap<>();
                    for (var key : (Iterable<ProductCatalogQueryApi.ProductUomKey>)
                            invocation.getArgument(1)) {
                        boolean thung = "THUNG".equals(key.uomCode());
                        result.put(key, new ProductCatalogQueryApi.ProductUomView(
                                PRODUCT, MERCHANT, key.uomCode(), "LON",
                                thung ? new BigDecimal("24") : BigDecimal.ONE,
                                !thung, null, "ACTIVE", "GOODS", "VAT_10", 1L, 1L));
                    }
                    return result;
                });
        when(vats.findSummariesByCodes(anyCollection())).thenReturn(Map.of(
                "VAT_10", vat("VAT_10", "TAXABLE", "10", "0.10", "10"),
                "KCT", vat("KCT", "EXEMPT", null, null, "KCT"),
                "KKKNT", vat("KKKNT", "NOT_DECLARED", null, null, "KKKNT")));
        when(promotions.evaluateBatch(eq(MERCHANT), eq(STORE), any(), any()))
                .thenReturn(Map.of());
        when(inventory.availabilityByUnit(eq(MERCHANT), eq(STORE), any()))
                .thenAnswer(invocation -> ((List<InventoryHoldApi.UnitKey>)
                        invocation.getArgument(2)).stream()
                        .map(key -> new InventoryHoldApi.UnitAvailability(
                                key.productId(), key.unitCode(), "LON",
                                "THUNG".equals(key.unitCode())
                                        ? new BigDecimal("24") : BigDecimal.ONE,
                                new BigDecimal("100"), BigDecimal.ZERO,
                                new BigDecimal("100"),
                                "THUNG".equals(key.unitCode())
                                        ? new BigDecimal("4.1666")
                                        : new BigDecimal("100")))
                        .toList());
        when(tax.calculateTaxQuote(any())).thenAnswer(invocation -> {
            TaxQuoteRequest request = invocation.getArgument(0);
            var lines = request.getLines().stream().map(line -> {
                boolean exempt = !"TAXABLE".equals(line.getVatTaxTreatment());
                return TaxQuoteLineResult.builder()
                        .lineId(line.getLineId())
                        .merchantProductId(line.getMerchantProductId())
                        .lineAmount(line.getLineAmount())
                        .taxCategory(exempt ? TaxCategory.NON_TAXABLE
                                : TaxCategory.TAXABLE_RATE)
                        .taxRateCode(line.getVatEinvoiceTaxCode())
                        .vatRate(line.getVatRateFraction())
                        .taxableBase(exempt ? BigDecimal.ZERO : line.getLineAmount())
                        .vatAmount(BigDecimal.ZERO)
                        .linePayable(line.getLineAmount())
                        .build();
            }).toList();
            return TaxQuoteResult.builder().lines(lines).build();
        });
    }

    @Test
    void lonPromotionDoesNotApplyToThungAndTotalsUseBackendMoney() {
        UUID lonLine = UUID.randomUUID();
        UUID thungLine = UUID.randomUUID();
        when(pricing.resolveEffectivePrices(eq(MERCHANT), eq(STORE), anyCollection(), any()))
                .thenReturn(Map.of(
                        key("LON"), price("LON", "10000"),
                        key("THUNG"), price("THUNG", "220000")));
        when(promotions.evaluateBatch(eq(MERCHANT), eq(STORE), any(), any()))
                .thenReturn(Map.of(lonLine.toString(),
                        new PromotionEvaluationApi.PromotionEvaluationView(
                                lonLine.toString(), PRODUCT, "LON", "promo-1", 1L,
                                "item-1", "Giảm Lon", PromotionPricingMethod.PERCENT_OFF,
                                new BigDecimal("10"), BigDecimal.ONE,
                                new BigDecimal("10000"), new BigDecimal("1000"),
                                new BigDecimal("1000"), new BigDecimal("2000"),
                                new BigDecimal("9000"), false, false)));

        var result = service.calculate(MERCHANT, STORE, List.of(
                new CartCalculationService.Input(lonLine, PRODUCT, "LON", new BigDecimal("2")),
                new CartCalculationService.Input(thungLine, PRODUCT, "THUNG", BigDecimal.ONE)));

        var lon = result.lines().get(lonLine);
        var thung = result.lines().get(thungLine);
        assertEquals("promo-1", lon.promotionId());
        assertNull(thung.promotionId());
        assertEquals(0, thung.baseQuantity().compareTo(new BigDecimal("24")));
        assertEquals(0, result.totals().subtotal().compareTo(new BigDecimal("240000")));
        assertEquals(0, result.totals().promotionDiscountTotal()
                .compareTo(new BigDecimal("2000")));
        assertEquals(0, result.totals().payableTotal().compareTo(new BigDecimal("238000")));
        // Batch: mỗi API liên module một lượt cho cả giỏ hai dòng.
        verify(pricing, times(1)).resolveEffectivePrices(any(), any(), anyCollection(), any());
        verify(promotions, times(1)).evaluateBatch(any(), any(), any(), any());
        verify(tax, times(1)).calculateTaxQuote(any());
        verify(inventory, times(1)).availabilityByUnit(any(), any(), any());
    }

    @Test
    void configuredZeroPriceIsSellable() {
        UUID line = UUID.randomUUID();
        when(pricing.resolveEffectivePrices(eq(MERCHANT), eq(STORE), anyCollection(), any()))
                .thenReturn(Map.of(key("LON"), price("LON", "0")));

        var result = service.calculate(MERCHANT, STORE, List.of(
                new CartCalculationService.Input(line, PRODUCT, null, BigDecimal.ONE)));

        assertEquals("LON", result.lines().get(line).unitCode());
        assertEquals(0, result.totals().payableTotal().compareTo(BigDecimal.ZERO));
    }

    @Test
    void unconfiguredPriceBlocksWithExplicitCode() {
        when(pricing.resolveEffectivePrices(eq(MERCHANT), eq(STORE), anyCollection(), any()))
                .thenReturn(Map.of(key("LON"),
                        PricingQueryApi.EffectivePriceView.notConfigured(STORE, PRODUCT, "LON")));

        var ex = assertThrows(BusinessException.class, () -> service.calculate(
                MERCHANT, STORE, List.of(new CartCalculationService.Input(
                        UUID.randomUUID(), PRODUCT, "LON", BigDecimal.ONE))));
        assertEquals("PRICE_NOT_CONFIGURED", ex.getErrorCode());
    }

    @Test
    void storeSettingOffOrPosHiddenBlocksCart() {
        when(catalog.findStoreSellableSettings(eq(MERCHANT), eq(STORE), anyCollection()))
                .thenReturn(Map.of(PRODUCT,
                        new ProductCatalogQueryApi.StoreSellableSetting(
                                PRODUCT, true, false, null)));

        var ex = assertThrows(BusinessException.class, () -> service.calculate(
                MERCHANT, STORE, List.of(new CartCalculationService.Input(
                        UUID.randomUUID(), PRODUCT, "LON", BigDecimal.ONE))));
        assertEquals("CART_PRODUCT_NOT_SELLABLE_AT_STORE", ex.getErrorCode());
    }

    @Test
    void inactiveCategoryBlocksCart() {
        when(productUom.findSummariesByIds(eq(MERCHANT), anyCollection()))
                .thenReturn(Map.of(PRODUCT, summary("ACTIVE", "INACTIVE", "VAT_10")));

        var ex = assertThrows(BusinessException.class, () -> service.calculate(
                MERCHANT, STORE, List.of(new CartCalculationService.Input(
                        UUID.randomUUID(), PRODUCT, "LON", BigDecimal.ONE))));
        assertEquals("CART_CATEGORY_UNAVAILABLE", ex.getErrorCode());
    }

    @Test
    void exemptVatAndInsufficientStockOnlyWarnsInCart() {
        UUID line = UUID.randomUUID();
        when(productUom.findSummariesByIds(eq(MERCHANT), anyCollection()))
                .thenReturn(Map.of(PRODUCT, summary("ACTIVE", "ACTIVE", "KCT")));
        when(pricing.resolveEffectivePrices(eq(MERCHANT), eq(STORE), anyCollection(), any()))
                .thenReturn(Map.of(key("THUNG"), price("THUNG", "220000")));

        var result = service.calculate(MERCHANT, STORE, List.of(
                new CartCalculationService.Input(line, PRODUCT, "THUNG", new BigDecimal("5"))));

        var calculation = result.lines().get(line);
        assertEquals("EXEMPT", calculation.vatTaxTreatment());
        assertNull(calculation.vatRatePercent());
        assertFalse(calculation.sufficientStock());
        assertTrue(calculation.sellableQuantity().compareTo(new BigDecimal("5")) < 0);
    }

    @Test
    void sufficientStockSumsBaseQuantityAcrossUnitsOfSameProduct() {
        // 6B-1A-FIX2: ton 30 Lon, gio 1 Thung (24) + 7 Lon = 31 vuot
        // quy base dung chung du tung dong rieng khong vuot; ca hai
        // dong deu canh bao. Dung 24 + 6 = 30 thi du.
        when(inventory.availabilityByUnit(eq(MERCHANT), eq(STORE), any()))
                .thenAnswer(invocation -> ((List<InventoryHoldApi.UnitKey>)
                        invocation.getArgument(2)).stream()
                        .map(key -> new InventoryHoldApi.UnitAvailability(
                                key.productId(), key.unitCode(), "LON",
                                "THUNG".equals(key.unitCode())
                                        ? new BigDecimal("24") : BigDecimal.ONE,
                                new BigDecimal("30"), BigDecimal.ZERO,
                                new BigDecimal("30"),
                                "THUNG".equals(key.unitCode())
                                        ? new BigDecimal("1.25")
                                        : new BigDecimal("30")))
                        .toList());
        when(pricing.resolveEffectivePrices(eq(MERCHANT), eq(STORE), anyCollection(), any()))
                .thenReturn(Map.of(
                        key("LON"), price("LON", "10000"),
                        key("THUNG"), price("THUNG", "220000")));
        UUID thungLine = UUID.randomUUID();
        UUID lonLine = UUID.randomUUID();

        var over = service.calculate(MERCHANT, STORE, List.of(
                new CartCalculationService.Input(thungLine, PRODUCT, "THUNG", BigDecimal.ONE),
                new CartCalculationService.Input(lonLine, PRODUCT, "LON", new BigDecimal("7"))));
        assertFalse(over.lines().get(thungLine).sufficientStock());
        assertFalse(over.lines().get(lonLine).sufficientStock());

        var exact = service.calculate(MERCHANT, STORE, List.of(
                new CartCalculationService.Input(thungLine, PRODUCT, "THUNG", BigDecimal.ONE),
                new CartCalculationService.Input(lonLine, PRODUCT, "LON", new BigDecimal("6"))));
        assertTrue(exact.lines().get(thungLine).sufficientStock());
        assertTrue(exact.lines().get(lonLine).sufficientStock());
    }

    @Test
    void serviceKeepsNullSellableQuantityAndNoFalseStockWarning() {
        // 6B-1A-FIX2: SERVICE/khong theo doi ton giu sellableQuantity
        // null va khong canh bao thieu ton gia.
        UUID line = UUID.randomUUID();
        when(productUom.findSummariesByIds(eq(MERCHANT), anyCollection()))
                .thenReturn(Map.of(PRODUCT,
                        new ProductCatalogQueryApi.ProductSummaryView(
                                PRODUCT, MERCHANT, "Dich vu", null, null,
                                "SKU-SVC", null, "LON", "VAT_10", "SERVICE",
                                "ACTIVE", false, null, "category-1",
                                new CategorySummaryView("category-1", "DM01",
                                        "Dich vu", "ACTIVE", false, 1, null),
                                null, null, 1L)));
        when(inventory.availabilityByUnit(eq(MERCHANT), eq(STORE), any()))
                .thenAnswer(invocation -> ((List<InventoryHoldApi.UnitKey>)
                        invocation.getArgument(2)).stream()
                        .map(key -> new InventoryHoldApi.UnitAvailability(
                                key.productId(), key.unitCode(), "LON",
                                BigDecimal.ONE, null, null, null, null))
                        .toList());
        when(pricing.resolveEffectivePrices(eq(MERCHANT), eq(STORE), anyCollection(), any()))
                .thenReturn(Map.of(key("LON"), price("LON", "50000")));

        var result = service.calculate(MERCHANT, STORE, List.of(
                new CartCalculationService.Input(line, PRODUCT, "LON",
                        new BigDecimal("999"))));

        assertNull(result.lines().get(line).sellableQuantity());
        assertTrue(result.lines().get(line).sufficientStock());
    }

    private static PricingQueryApi.ProductUnitKey key(String unit) {
        return new PricingQueryApi.ProductUnitKey(PRODUCT, unit);
    }

    private static PricingQueryApi.EffectivePriceView price(String unit, String amount) {
        return new PricingQueryApi.EffectivePriceView(STORE, PRODUCT, unit, true, null,
                new BigDecimal(amount), "VND", "MANUAL",
                PricingQueryApi.AppliedTier.MERCHANT_BASE, "rule-" + unit,
                null, null, 1L);
    }

    private static ProductCatalogQueryApi.ProductSummaryView summary(
            String status, String categoryStatus, String vatCode) {
        return new ProductCatalogQueryApi.ProductSummaryView(
                PRODUCT, MERCHANT, "Nước ngọt", null, "https://img.example/p.jpg",
                "SKU-1", "8930001", "LON", vatCode, "GOODS", status, true, null,
                "category-1",
                new CategorySummaryView("category-1", "DM01", "Đồ uống",
                        categoryStatus, false, 1, null),
                null, null, 1L);
    }

    private static VatClassificationApi.VatSummaryView vat(
            String code, String treatment, String percent, String fraction, String einvoice) {
        return new VatClassificationApi.VatSummaryView(code, null, code, null, treatment,
                percent == null ? null : new BigDecimal(percent),
                fraction == null ? null : new BigDecimal(fraction),
                einvoice, null, null, "ACTIVE", 1L, false, false);
    }
}
