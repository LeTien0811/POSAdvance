package com.posadvance.platform.product.internal.service;

import com.posadvance.platform.category.api.CategoryQueryApi;
import com.posadvance.platform.category.api.ProductCategoryAssignmentQueryApi;
import com.posadvance.platform.category.api.dto.CategorySummaryView;
import com.posadvance.platform.category.api.dto.ProductCategoryDto;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.context.MembershipDomain;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.inventory.api.InventoryTransactionQueryApi;
import com.posadvance.platform.order.api.OrderTransactionQueryApi;
import com.posadvance.platform.product.api.ProductCatalogQueryApi.ProductUomKey;
import com.posadvance.platform.product.api.ProductCatalogQueryApi.ProductUnitCandidateQuery;
import com.posadvance.platform.product.api.ProductCatalogQueryApi.StoreCatalogQuery;
import com.posadvance.platform.product.api.UnitOfMeasureApi;
import com.posadvance.platform.product.api.UnitOfMeasureApi.UnitDto;
import com.posadvance.platform.product.api.VatClassificationApi;
import com.posadvance.platform.product.api.VatClassificationApi.VatSummaryView;
import com.posadvance.platform.price.api.PricingQueryApi;
import com.posadvance.platform.product.api.spi.ProductPricingLookupSpi;
import com.posadvance.platform.product.api.spi.ProductPricingLookupSpi.EffectivePriceSummary;
import com.posadvance.platform.product.api.enums.PriceSource;
import com.posadvance.platform.product.internal.uom.UnitOfMeasureStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Dot 3B Commit 2a: ProductCatalogQueryApi query/POS/dependency.
 * Mock JdbcTemplate + Query API module so huu; chua chay phia Muse
 * (NOT_RUN), Owner chay local theo lenh nghiem thu checkpoint.
 */
class ProductCatalogQueryApiImplTest {

    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final ProductCategoryAssignmentQueryApi categoryAssignments =
            mock(ProductCategoryAssignmentQueryApi.class);
    private final CategoryQueryApi categories = mock(CategoryQueryApi.class);
    private final UnitOfMeasureApi uoms = mock(UnitOfMeasureApi.class);
    private final VatClassificationApi vats = mock(VatClassificationApi.class);
    private final ProductPricingLookupSpi pricing = mock(ProductPricingLookupSpi.class);
    private final UnitOfMeasureStore unitStore = mock(UnitOfMeasureStore.class);
    private final OrderTransactionQueryApi orderTx = mock(OrderTransactionQueryApi.class);
    private final InventoryTransactionQueryApi inventoryTx =
            mock(InventoryTransactionQueryApi.class);
    private final CurrentActorContextProvider actors =
            mock(CurrentActorContextProvider.class);
    private final PricingQueryApi pricingQuery = mock(PricingQueryApi.class);
    private final ProductUomQueryApiImpl uomQuery = new ProductUomQueryApiImpl(
            jdbc, categoryAssignments, categories, uoms, vats, actors);
    private final ProductCatalogQueryApiImpl service = new ProductCatalogQueryApiImpl(
            jdbc, categoryAssignments, categories, pricing,
            unitStore, orderTx, inventoryTx, uomQuery);

    {
        // Đợt 4 Commit 2a: giá đúng đơn vị qua PricingQueryApi.
        ReflectionTestUtils.setField(service, "pricingQueryApi", pricingQuery);
    }

    @BeforeEach
    void setUp() {
        when(actors.current()).thenReturn(new CurrentActorContext(
                "MERCHANT", "subject-1", "member-1", "m1", "OWNER",
                MembershipDomain.MERCHANT, "s1", null, null, null, null, null,
                "issuer", "ACTIVE", null, null, "g1", null, "role-1"));
        when(categoryAssignments.getByProductIds(any())).thenReturn(List.of(
                new ProductCategoryDto("pca-1", "cat-1", "p1", null, null, null, null)));
        when(categories.findSummariesByIds(any())).thenReturn(Map.of(
                "cat-1", new CategorySummaryView(
                        "cat-1", "CAT", "Danh muc", "ACTIVE", true, 1, null)));
        when(uoms.findSummariesByCodes(eq("m1"), any())).thenReturn(Map.of(
                "LON", new UnitDto("LON", "Lon", "lon", "COUNT", "ACTIVE", 0, false,
                        null, null, 0L, OffsetDateTime.now(), "SYSTEM", null, false)));
        when(vats.findSummariesByCodes(any())).thenReturn(Map.of(
                "VAT_8", new VatSummaryView("VAT_8", "RATE_8", "VAT 8%", null,
                        "TAXABLE", new BigDecimal("8.00"), new BigDecimal("0.08"), null,
                        LocalDate.of(2026, 1, 1), null, "ACTIVE", 0L, false, true)));
    }

    private Map<String, Object> productRow(String productId) {
        Map<String, Object> row = new HashMap<>();
        row.put("product_id", productId);
        row.put("name", "Bia lon");
        row.put("description", null);
        row.put("image_url", null);
        row.put("base_uom_code", "LON");
        row.put("vat_classification_code", "VAT_8");
        row.put("product_kind", "GOODS");
        row.put("status", "ACTIVE");
        row.put("version", 3L);
        row.put("merchant_id", "m1");
        row.put("sku", "SKU-1");
        row.put("track_inventory", true);
        row.put("source_product_id", "tpl-1");
        row.put("base_barcode", "8930001");
        return row;
    }

    @SuppressWarnings("unchecked")
    private void stubQueryForList(java.util.function.Function<String, List<Map<String, Object>>> bySql) {
        when(jdbc.queryForList(anyString(), any(Object[].class)))
                .thenAnswer(invocation -> bySql.apply(invocation.getArgument(0)));
    }

    @Test
    void emptyGuardsNeverTouchSql() {
        assertTrue(service.findSummariesByIds("m1", List.of()).isEmpty());
        assertTrue(service.findSummariesByIds("m1", null).isEmpty());
        assertTrue(service.validateProductUomForTransaction("m1", List.of()).isEmpty());
        assertTrue(service.findPosSellableByScanCode("m1", "s1", "  ").isEmpty());
        verify(jdbc, never()).queryForList(anyString(), any(Object[].class));
    }

    @Test
    void summariesEnrichCategoryUomVatAndRejectOtherMerchantActor() {
        stubQueryForList(sql -> List.of(productRow("p1")));
        var summaries = service.findSummariesByIds("m1", List.of("p1", "p1"));
        assertEquals(1, summaries.size());
        assertEquals("Danh muc", summaries.get("p1").category().name());
        assertEquals("Lon", summaries.get("p1").baseUom().displayName());
        assertEquals(new BigDecimal("8.00"), summaries.get("p1").vat().ratePercent());
        assertEquals("8930001", summaries.get("p1").baseBarcode());

        assertThrows(BusinessException.class,
                () -> service.findSummariesByIds("m2", List.of("p1")));
    }

    @Test
    void scanBarcodeSubUnitWithoutExplicitPriceIsPriceNotConfiguredNotZero() {
        Map<String, Object> row = productRow("p1");
        row.put("scanned_uom_code", "THUNG");
        row.put("conversion_factor", new BigDecimal("24"));
        row.put("scanned_barcode", "8930024");
        row.put("scanned_is_base", false);
        row.put("conversion_status", "ACTIVE");
        row.put("selling_enabled", true);
        row.put("pos_visible", true);
        stubQueryForList(sql -> List.of(row));
        var thungKey = new PricingQueryApi.ProductUnitKey("p1", "THUNG");
        when(pricingQuery.resolveEffectivePrices(eq("m1"), eq("s1"), any(), any()))
                .thenReturn(Map.of(thungKey,
                        PricingQueryApi.EffectivePriceView.notConfigured(
                                "s1", "p1", "THUNG")));

        var view = service.findPosSellableByScanCode("m1", "s1", " 8930024 ").orElseThrow();
        assertEquals("THUNG", view.scannedUomCode());
        assertEquals(new BigDecimal("24"), view.conversionFactor());
        assertTrue(view.effectiveSellable());
        assertFalse(view.priceConfigured());
        assertEquals("PRICE_NOT_CONFIGURED", view.priceStatus());
        assertEquals("PRICE_NOT_CONFIGURED", view.priceReason());
        assertNull(view.priceTier());
        assertNull(view.effectivePrice());
    }

    @Test
    void scanSkuFallbackBaseWithConfiguredZeroPriceStaysConfigured() {
        Map<String, Object> row = productRow("p1");
        row.put("scanned_uom_code", "LON");
        row.put("conversion_factor", BigDecimal.ONE);
        row.put("scanned_barcode", "8930001");
        row.put("scanned_is_base", true);
        row.put("conversion_status", "ACTIVE");
        row.put("selling_enabled", false);
        row.put("pos_visible", true);
        stubQueryForList(sql -> sql.contains("lower(c.barcode)") ? List.of() : List.of(row));
        var lonKey = new PricingQueryApi.ProductUnitKey("p1", "LON");
        when(pricingQuery.resolveEffectivePrices(eq("m1"), eq("s1"), any(), any()))
                .thenReturn(Map.of(lonKey, new PricingQueryApi.EffectivePriceView(
                        "s1", "p1", "LON", true, null, BigDecimal.ZERO, "VND",
                        "MANUAL", PricingQueryApi.AppliedTier.MERCHANT_BASE,
                        "mb-lon", null, null, 1L)));
        when(pricing.getEffectiveBatchPrices(eq("m1"), eq("s1"), any())).thenReturn(Map.of(
                "p1", new EffectivePriceSummary(
                        "p1", BigDecimal.ZERO, "VND", PriceSource.MERCHANT_BASE, false, null)));

        var view = service.findPosSellableByScanCode("m1", "s1", "sku-1").orElseThrow();
        assertTrue(view.baseUnit());
        assertFalse(view.effectiveSellable());
        assertTrue(view.priceConfigured());
        assertEquals(BigDecimal.ZERO, view.effectivePrice());
        assertEquals("MERCHANT_BASE", view.priceTier());
        assertNull(view.priceReason());
    }

    @Test
    void storeCatalogFiltersBeforePagingWithFixedQueryCount() {
        Map<String, Object> row1 = productRow("p1");
        row1.put("selling_enabled", true);
        row1.put("pos_visible", true);
        row1.put("display_order", 1);
        Map<String, Object> row2 = productRow("p2");
        row2.put("selling_enabled", true);
        row2.put("pos_visible", true);
        row2.put("display_order", 2);
        when(jdbc.queryForObject(anyString(), eq(Long.class), any(Object[].class)))
                .thenReturn(20L);
        stubQueryForList(sql -> sql.contains("product_unit_conversions c")
                && sql.contains("display_name")
                ? List.of(Map.of(
                        "product_id", "p1", "selling_unit_code", "LON",
                        "conversion_factor", BigDecimal.ONE, "is_base", true,
                        "is_default_selling", true, "is_default_purchasing", true,
                        "status", "ACTIVE", "version", 0L,
                        "display_name", "Lon", "symbol", "lon"))
                : List.of(row1, row2));
        when(pricing.getEffectiveBatchPrices(eq("m1"), eq("s1"), any())).thenReturn(Map.of());
        var lonKey = new PricingQueryApi.ProductUnitKey("p1", "LON");
        when(pricingQuery.resolveEffectivePrices(eq("m1"), eq("s1"), any(), any()))
                .thenReturn(Map.of(lonKey, new PricingQueryApi.EffectivePriceView(
                        "s1", "p1", "LON", true, null, new BigDecimal("10000"),
                        "VND", "MANUAL", PricingQueryApi.AppliedTier.STORE_BASE,
                        "sb-lon", null, null, 1L)));

        var page = service.searchStoreSellableCatalog(
                new StoreCatalogQuery("m1", "s1", null, null, 0, 20));
        assertEquals(20L, page.totalElements());
        assertEquals(2, page.content().size());
        assertEquals(1, page.content().get(0).uomLines().size());
        assertTrue(page.content().get(0).uomLines().get(0).base());
        // Giá theo đơn vị của trang qua một lệnh gọi lô PricingQueryApi.
        assertEquals(1, page.content().get(0).unitPrices().size());
        assertTrue(page.content().get(0).unitPrices().get(0).priceConfigured());
        assertEquals(new BigDecimal("10000"),
                page.content().get(0).unitPrices().get(0).effectivePrice());
        assertEquals("STORE_BASE", page.content().get(0).priceTier());
        verify(pricingQuery, times(1))
                .resolveEffectivePrices(eq("m1"), eq("s1"), any(), any());
        // count + trang + 1 quy doi: co dinh, khong tang theo so san pham.
        verify(jdbc, times(1)).queryForObject(anyString(), eq(Long.class), any(Object[].class));
        verify(jdbc, times(2)).queryForList(anyString(), any(Object[].class));
    }

    @Test
    void pageProductUnitCandidatesUsesPostgresPositionNotLocate() {
        List<String> sqls = new ArrayList<>();
        when(jdbc.queryForObject(anyString(), eq(Long.class), any(Object[].class)))
                .thenAnswer(invocation -> {
                    sqls.add(invocation.getArgument(0));
                    return 0L;
                });
        stubQueryForList(sql -> {
            sqls.add(sql);
            return List.of();
        });

        var page = service.pageProductUnitCandidates(
                new ProductUnitCandidateQuery("m1", "bia", null, 0, 20));

        assertEquals(0L, page.totalElements());
        assertEquals(2, sqls.size());
        assertTrue(sqls.stream().allMatch(sql ->
                sql.contains("position(cast(? as varchar) in lower(p.name)) > 0")
                        && !sql.contains("locate(")));
    }

    @Test
    void validateProductUomReturnsOnlyValidKeys() {
        stubQueryForList(sql -> sql.contains("FOR SHARE OF p")
                ? List.of(Map.of(
                        "product_id", "p1", "status", "ACTIVE", "product_kind", "GOODS",
                        "vat_classification_code", "VAT_8", "base_uom_code", "LON",
                        "version", 3L))
                : List.of(Map.of(
                        "product_id", "p1", "uom_code", "THUNG", "base_unit_code", "LON",
                        "conversion_factor", new BigDecimal("24"), "is_base", false,
                        "version", 1L)));
        var result = service.validateProductUomForTransaction("m1", List.of(
                new ProductUomKey("p1", "thung"),
                new ProductUomKey("p1", "KHONG_CO"),
                new ProductUomKey("p-other", "THUNG")));
        assertEquals(1, result.size());
        assertEquals(new BigDecimal("24"),
                result.get(new ProductUomKey("p1", "THUNG")).conversionFactor());
    }

    @Test
    void validateProductUomInReadOnlyTransactionDoesNotLockForShare() {
        // Bulk preview chay @Transactional(readOnly = true): PostgreSQL
        // cam SELECT ... FOR SHARE (25006) nen SQL validate khong duoc
        // chua menh de khoa, nhung van tra dung cap hop le.
        List<String> sqls = new ArrayList<>();
        stubQueryForList(sql -> {
            sqls.add(sql);
            return sql.contains("merchant_product_assignment")
                    ? List.of(Map.of(
                            "product_id", "p1", "status", "ACTIVE",
                            "product_kind", "GOODS",
                            "vat_classification_code", "VAT_8",
                            "base_uom_code", "LON", "version", 3L))
                    : List.of(Map.of(
                            "product_id", "p1", "uom_code", "THUNG",
                            "base_unit_code", "LON",
                            "conversion_factor", new BigDecimal("24"),
                            "is_base", false, "version", 1L));
        });
        TransactionSynchronizationManager.initSynchronization();
        TransactionSynchronizationManager.setCurrentTransactionReadOnly(true);
        try {
            var result = service.validateProductUomForTransaction("m1",
                    List.of(new ProductUomKey("p1", "THUNG")));
            assertEquals(1, result.size());
        } finally {
            TransactionSynchronizationManager.setCurrentTransactionReadOnly(false);
            TransactionSynchronizationManager.clearSynchronization();
        }
        assertEquals(2, sqls.size());
        assertTrue(sqls.stream().noneMatch(sql -> sql.contains("FOR SHARE")));
    }

    @Test
    void countDependenciesAggregatesAdoptionAndTransactions() {
        stubQueryForList(sql -> List.of(Map.of(
                "initial_product", false, "merchant_id", "m1",
                "adoption_count", 0L, "conversion_count", 2L,
                "store_setting_count", 1L)));
        when(orderTx.countOrderItemsForProduct("m1", "p1")).thenReturn(5L);
        when(inventoryTx.countInventoryDependencies("m1", "p1")).thenReturn(3L);
        var deps = service.countProductDependencies("p1");
        assertTrue(deps.exists());
        assertEquals(5L, deps.orderItemCount());
        assertTrue(deps.hasTransactions());
        assertTrue(deps.inUse());

        stubQueryForList(sql -> List.of());
        assertFalse(service.countProductDependencies("missing").exists());
    }

    @Test
    void scanDuplicateBarcodeSameProductDifferentUnitIsAmbiguous() {
        // 6B-1A-FIX2: barcode Lon/Thung cung o product_unit_conversions;
        // hai dong ACTIVE cung ma, cung san pham khac don vi van 409,
        // khong lay dai dong dau, khong fallback SKU.
        Map<String, Object> lon = productRow("p1");
        lon.put("scanned_uom_code", "LON");
        Map<String, Object> thung = productRow("p1");
        thung.put("scanned_uom_code", "THUNG");
        stubQueryForList(sql -> List.of(lon, thung));

        var ex = assertThrows(BusinessException.class,
                () -> service.findPosSellableByScanCode("m1", "s1", "8930001"));
        assertEquals("PRODUCT_SCAN_CODE_AMBIGUOUS", ex.getErrorCode());
        verify(jdbc, times(1)).queryForList(anyString(), any(Object[].class));
    }

    @Test
    void activeUnitsByProductIdsIsOneBatchQueryScopedToMerchant() {
        // 6B-1A-FIX2: mot query quy doi ACTIVE cho ca lo san pham
        // trong gio, khoa theo productId, dung Chuoi o tham so dau.
        stubQueryForList(sql -> List.of(
                unitRow("p1", "LON", "Lon", "1", true),
                unitRow("p1", "THUNG", "Thung", "24", false),
                unitRow("p2", "CAI", "Cai", "1", true)));

        var result = service.findActiveUnitsByProductIds(
                "m1", List.of("p1", "p2", "p1"));

        verify(jdbc, times(1)).queryForList(anyString(), any(Object[].class));
        assertEquals(2, result.get("p1").size());
        assertEquals("LON", result.get("p1").get(0).uomCode());
        assertEquals("Lon", result.get("p1").get(0).displayName());
        assertEquals(0, result.get("p1").get(1).conversionFactor()
                .compareTo(new BigDecimal("24")));
        assertEquals(1, result.get("p2").size());

        var sql = ArgumentCaptor.forClass(String.class);
        var params = ArgumentCaptor.forClass(Object[].class);
        verify(jdbc).queryForList(sql.capture(), params.capture());
        assertTrue(sql.getValue().contains("c.status = 'ACTIVE'"));
        assertEquals("m1", params.getValue()[0]);
    }

    @Test
    void activeUnitsEmptyInputDoesNotQuery() {
        assertTrue(service.findActiveUnitsByProductIds("m1", List.of()).isEmpty());
        verify(jdbc, never()).queryForList(anyString(), any(Object[].class));
    }

    private Map<String, Object> unitRow(
            String productId, String unit, String displayName,
            String factor, boolean base) {
        Map<String, Object> row = new HashMap<>();
        row.put("product_id", productId);
        row.put("selling_unit_code", unit);
        row.put("display_name", displayName);
        row.put("conversion_factor", new BigDecimal(factor));
        row.put("is_base", base);
        row.put("status", "ACTIVE");
        row.put("version", 1L);
        return row;
    }
}
