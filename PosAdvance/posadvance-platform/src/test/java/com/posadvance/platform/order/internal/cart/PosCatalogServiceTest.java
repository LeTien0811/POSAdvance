package com.posadvance.platform.order.internal.cart;

import com.posadvance.platform.category.api.dto.CategorySummaryView;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.inventory.api.InventoryHoldApi;
import com.posadvance.platform.product.api.ProductCatalogQueryApi;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.BiFunction;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 6A-3: POS catalog/scan — đơn vị + giá + tồn từng đơn vị, quét
 * barcode Thùng ra đúng đơn vị, danh mục ngưng không hiện lưới POS.
 */
class PosCatalogServiceTest {

    private static final String MERCHANT = "merchant-1";
    private static final String STORE = "store-1";
    private static final String PRODUCT = "product-1";

    private CartAccess access;
    private ProductCatalogQueryApi catalog;
    private InventoryHoldApi inventory;
    private PosCatalogService service;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        access = mock(CartAccess.class);
        catalog = mock(ProductCatalogQueryApi.class);
        inventory = mock(InventoryHoldApi.class);
        service = new PosCatalogService(access, catalog, inventory);
        var actor = new CurrentActorContext("STORE", "user-1", "member-1",
                MERCHANT, "STAFF");
        when(access.store(anyString(), any())).thenAnswer(invocation -> {
            BiFunction<CurrentActorContext, String, Object> action =
                    invocation.getArgument(1);
            return action.apply(actor, invocation.getArgument(0));
        });
        when(inventory.availabilityByUnit(anyString(), anyString(), any()))
                .thenAnswer(invocation -> ((List<InventoryHoldApi.UnitKey>)
                        invocation.getArgument(2)).stream()
                        .map(key -> new InventoryHoldApi.UnitAvailability(
                                key.productId(), key.unitCode(), "LON",
                                "THUNG".equals(key.unitCode())
                                        ? new BigDecimal("24") : BigDecimal.ONE,
                                new BigDecimal("48"), BigDecimal.ZERO,
                                new BigDecimal("48"),
                                "THUNG".equals(key.unitCode())
                                        ? new BigDecimal("2") : new BigDecimal("48")))
                        .toList());
    }

    @Test
    void catalogReturnsUnitsPricesStockAndDefaultSellingUnit() {
        when(catalog.searchStoreSellableCatalog(any())).thenReturn(
                new ProductCatalogQueryApi.PageResult<>(
                        List.of(item("ACTIVE")), 1L, 0, 50));

        var page = service.search(STORE, null, null, 0, 50);

        assertEquals(1, page.content().size());
        var item = page.content().get(0);
        assertEquals("THUNG", item.defaultUnitCode());
        assertEquals(2, item.units().size());
        var thung = item.units().stream()
                .filter(u -> "THUNG".equals(u.unitCode())).findFirst().orElseThrow();
        assertEquals(0, thung.effectivePrice().compareTo(new BigDecimal("220000")));
        assertEquals(0, thung.sellableQuantity().compareTo(new BigDecimal("2")));
        assertEquals("IN_STOCK", thung.stockStatus());
    }

    @Test
    void inactiveCategoryFilteredBeforePaginationNotAfter() {
        // 6B-1-BE: loc danh muc ngung nam o tang query Product truoc
        // phan trang; catalog tra trang rong + total 0 thi POS giu
        // nguyen, khong loc lai sau phan trang lam sai total/trang.
        when(catalog.searchStoreSellableCatalog(any())).thenReturn(
                new ProductCatalogQueryApi.PageResult<>(List.of(), 0L, 0, 50));

        var page = service.search(STORE, null, "category-inactive", 0, 50);

        assertTrue(page.content().isEmpty());
        assertEquals(0L, page.totalElements());
    }

    @Test
    void categoriesOnlyActiveWithSellableProductsAtStore() {
        when(catalog.listStorePosCategories(MERCHANT, STORE)).thenReturn(List.of(
                new ProductCatalogQueryApi.PosCategoryView(
                        "category-1", "DM01", "Đồ uống", 1, 12L)));

        var categories = service.categories(STORE);

        assertEquals(1, categories.size());
        assertEquals("category-1", categories.get(0).categoryId());
        assertEquals(12L, categories.get(0).productCount());
    }

    @Test
    void scanThungBarcodeReturnsThungUnitAndFullUnits() {
        when(catalog.findPosSellableByScanCode(MERCHANT, STORE, "8930002"))
                .thenReturn(Optional.of(new ProductCatalogQueryApi.PosSellableView(
                        summary("ACTIVE"), "THUNG", new BigDecimal("24"), "8930002",
                        false, true, true, true, true, "CONFIGURED",
                        new BigDecimal("220000"), "VND", "MERCHANT_BASE", null)));
        when(catalog.findStoreSellableItem(MERCHANT, STORE, PRODUCT))
                .thenReturn(Optional.of(item("ACTIVE")));

        var result = service.scan(STORE, "8930002");

        assertTrue(result.effectiveSellable());
        assertEquals("THUNG", result.scannedUnitCode());
        assertEquals(2, result.item().units().size());
    }

    @Test
    void scanUnknownOrForeignCodeIsNotFound() {
        when(catalog.findPosSellableByScanCode(MERCHANT, STORE, "0000"))
                .thenReturn(Optional.empty());

        var ex = assertThrows(BusinessException.class, () -> service.scan(STORE, "0000"));
        assertEquals("POS_SCAN_NOT_FOUND", ex.getErrorCode());
    }

    @Test
    void scanPosHiddenProductReportsReasonInsteadOfSelling() {
        when(catalog.findPosSellableByScanCode(MERCHANT, STORE, "8930001"))
                .thenReturn(Optional.of(new ProductCatalogQueryApi.PosSellableView(
                        summary("ACTIVE"), "LON", BigDecimal.ONE, "8930001",
                        true, true, false, false, true, "CONFIGURED",
                        new BigDecimal("10000"), "VND", "MERCHANT_BASE", null)));
        when(catalog.findStoreSellableItem(MERCHANT, STORE, PRODUCT))
                .thenReturn(Optional.empty());

        var result = service.scan(STORE, "8930001");

        assertFalse(result.effectiveSellable());
        assertEquals("POS_HIDDEN", result.sellableReason());
    }

    @Test
    void scanAmbiguousCodePropagatesConflictWithoutFallback() {
        // 6B-1A-FIX2: trung barcode ke ca cung san pham khac don vi
        // la 409 PRODUCT_SCAN_CODE_AMBIGUOUS tu Product, POS khong
        // tu chon don vi co so hay nuot loi thanh not-found.
        when(catalog.findPosSellableByScanCode(MERCHANT, STORE, "8930001"))
                .thenThrow(new BusinessException(
                        "PRODUCT_SCAN_CODE_AMBIGUOUS",
                        org.springframework.http.HttpStatus.CONFLICT));

        var ex = assertThrows(BusinessException.class,
                () -> service.scan(STORE, "8930001"));
        assertEquals("PRODUCT_SCAN_CODE_AMBIGUOUS", ex.getErrorCode());
    }

    @Test
    void catalogShowsOutOfStockInsteadOfFailingWholePage() {
        // 6B-1A-FIX1: availability tra ton 0 cho san pham chua co
        // dong ton; catalog hien OUT_OF_STOCK, trang van tai du.
        // doAnswer de khong goi mock khi dang khai bao lai stub:
        // when(...) se kich hoat answer cu voi danh sach null.
        doAnswer(invocation -> ((List<InventoryHoldApi.UnitKey>)
                        invocation.getArgument(2)).stream()
                        .map(key -> new InventoryHoldApi.UnitAvailability(
                                key.productId(), key.unitCode(), "LON",
                                "THUNG".equals(key.unitCode())
                                        ? new BigDecimal("24") : BigDecimal.ONE,
                                BigDecimal.ZERO, BigDecimal.ZERO,
                                BigDecimal.ZERO, BigDecimal.ZERO))
                        .toList())
                .when(inventory).availabilityByUnit(
                        anyString(), anyString(), anyList());
        when(catalog.searchStoreSellableCatalog(any())).thenReturn(
                new ProductCatalogQueryApi.PageResult<>(
                        List.of(item("ACTIVE")), 1L, 0, 50));

        var page = service.search(STORE, null, null, 0, 50);

        assertEquals(1, page.content().size());
        assertTrue(page.content().get(0).units().stream()
                .allMatch(u -> "OUT_OF_STOCK".equals(u.stockStatus())));
    }

    @Test
    void catalogChunksAvailabilityKeysAtOneHundred() {
        // 60 san pham x 2 don vi = 120 khoa > gioi han 100/lan goi.
        var items = java.util.stream.IntStream.range(0, 60)
                .mapToObj(i -> item("ACTIVE")).toList();
        when(catalog.searchStoreSellableCatalog(any())).thenReturn(
                new ProductCatalogQueryApi.PageResult<>(items, 60L, 0, 50));

        var page = service.search(STORE, null, null, 0, 50);

        assertEquals(60, page.content().size());
        verify(inventory, times(2)).availabilityByUnit(anyString(), anyString(), any());
    }

    private static ProductCatalogQueryApi.StoreSellableItem item(String categoryStatus) {
        return new ProductCatalogQueryApi.StoreSellableItem(
                summary(categoryStatus),
                List.of(
                        new ProductCatalogQueryApi.ProductUomLine(
                                "LON", "Lon", "lon", BigDecimal.ONE, "8930001",
                                true, false, false, "ACTIVE", 1L),
                        new ProductCatalogQueryApi.ProductUomLine(
                                "THUNG", "Thùng", "thùng", new BigDecimal("24"),
                                "8930002", false, true, false, "ACTIVE", 1L)),
                true, true, null, true, true, "CONFIGURED",
                new BigDecimal("10000"), "VND", "MERCHANT_BASE", null,
                List.of(
                        new ProductCatalogQueryApi.UnitPriceView(
                                "LON", true, null, new BigDecimal("10000"),
                                "VND", "MERCHANT_BASE"),
                        new ProductCatalogQueryApi.UnitPriceView(
                                "THUNG", true, null, new BigDecimal("220000"),
                                "VND", "MERCHANT_BASE")));
    }

    private static ProductCatalogQueryApi.ProductSummaryView summary(String categoryStatus) {
        return new ProductCatalogQueryApi.ProductSummaryView(
                PRODUCT, MERCHANT, "Nước ngọt", null, "https://img.example/p.jpg",
                "SKU-1", "8930001", "LON", "VAT_10", "GOODS", "ACTIVE", true, null,
                "category-1",
                new CategorySummaryView("category-1", "DM01", "Đồ uống",
                        categoryStatus, false, 1, null),
                null, null, 1L);
    }
}
