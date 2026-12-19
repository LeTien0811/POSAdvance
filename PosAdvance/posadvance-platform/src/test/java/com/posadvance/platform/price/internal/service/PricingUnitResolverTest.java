package com.posadvance.platform.price.internal.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.product.api.ProductCatalogQueryApi;
import com.posadvance.platform.product.api.ProductUomQueryApi;

/**
 * Đợt 4 Commit 1: phân giải đơn vị ghi giá — caller cũ không truyền
 * unitCode nhận đơn vị cơ sở, unitCode tường minh phải thuộc sản phẩm,
 * đường đọc cũ chỉ giữ dòng đơn vị cơ sở. Chưa chạy phía Muse
 * (tests NOT_RUN), Owner chạy mvn -Dtest=PricingUnitResolverTest test.
 */
class PricingUnitResolverTest {

    private ProductUomQueryApi catalog() {
        return mock(ProductUomQueryApi.class);
    }

    private ProductCatalogQueryApi.ProductSummaryView summary(String baseUom) {
        return new ProductCatalogQueryApi.ProductSummaryView(
                "prod-1", "merchant-1", "Sản phẩm", null, null, "SKU1", null,
                baseUom, null, "GOODS", "ACTIVE", true, null, null, null,
                null, null, 0L);
    }

    private void stubValidatedUnit(ProductUomQueryApi catalog, String unitCode) {
        var key = new ProductCatalogQueryApi.ProductUomKey("prod-1", unitCode);
        when(catalog.validateProductUomForTransaction("merchant-1", List.of(key)))
                .thenReturn(Map.of(key, new ProductCatalogQueryApi.ProductUomView(
                        "prod-1", "merchant-1", unitCode, "CAN",
                        java.math.BigDecimal.ONE, true, null,
                        "ACTIVE", "GOODS", null, 0L, 0L)));
    }

    @Test
    void absentUnitCodeResolvesBaseUnit() {
        ProductUomQueryApi catalog = catalog();
        when(catalog.findSummariesByIds(eq("merchant-1"), anyCollection()))
                .thenReturn(Map.of("prod-1", summary("CAN")));
        stubValidatedUnit(catalog, "CAN");
        PricingUnitResolver resolver = new PricingUnitResolver(catalog);

        assertEquals("CAN", resolver.resolveUnitCode("merchant-1", "prod-1", null, null));
        assertEquals("CAN", resolver.resolveUnitCode("merchant-1", "prod-1", "  ", "BOX"));
    }

    @Test
    void explicitUnitCodeMustBelongToProduct() {
        ProductUomQueryApi catalog = catalog();
        when(catalog.findSummariesByIds(eq("merchant-1"), anyCollection()))
                .thenReturn(Map.of("prod-1", summary("CAN")));
        var key = new ProductCatalogQueryApi.ProductUomKey("prod-1", "CARTON");
        when(catalog.validateProductUomForTransaction("merchant-1", List.of(key)))
                .thenReturn(Map.of(key, new ProductCatalogQueryApi.ProductUomView(
                        "prod-1", "merchant-1", "CARTON", "CAN",
                        java.math.BigDecimal.valueOf(24), false, null,
                        "ACTIVE", "GOODS", null, 0L, 0L)));
        PricingUnitResolver resolver = new PricingUnitResolver(catalog);

        assertEquals("CARTON",
                resolver.resolveUnitCode("merchant-1", "prod-1", " carton ", null));

        when(catalog.validateProductUomForTransaction("merchant-1",
                List.of(new ProductCatalogQueryApi.ProductUomKey("prod-1", "KG"))))
                .thenReturn(Map.of());
        BusinessException ex = assertThrows(BusinessException.class,
                () -> resolver.resolveUnitCode("merchant-1", "prod-1", "KG", null));
        assertEquals("PRICE_UNIT_NOT_ON_PRODUCT", ex.getErrorCode());
    }

    @Test
    void unresolvableBaseUnitFailsClosed() {
        ProductUomQueryApi catalog = catalog();
        // Lan 1: catalog khong tra san pham -> fail-closed. Lan 2:
        // fallback base unit + summary ACTIVE + validate FOR SHARE.
        when(catalog.findSummariesByIds(eq("merchant-1"), anyCollection()))
                .thenReturn(Map.of(), Map.of("prod-1", summary("CAN")),
                        Map.of("prod-1", summary("CAN")));
        stubValidatedUnit(catalog, "CAN");
        PricingUnitResolver resolver = new PricingUnitResolver(catalog);

        assertThrows(BusinessException.class,
                () -> resolver.resolveUnitCode("merchant-1", "prod-1", null, null));
        assertEquals("CAN", resolver.resolveUnitCode("merchant-1", "prod-1", null, "can"));
    }

    private record Row(String productId, String unitCode) {
    }

    @Test
    void baseUnitRowsKeepsOnlyBaseUnitPerProduct() {
        List<Row> rows = List.of(
                new Row("prod-1", "CARTON"),
                new Row("prod-1", "CAN"),
                new Row("prod-2", null),
                new Row("prod-3", "BOX"),
                new Row("prod-3", "PACK"));
        List<Row> kept = PriceCalculationService.baseUnitRows(
                rows, Map.of("prod-1", "CAN"), Row::productId, Row::unitCode);

        // prod-1 giữ CAN; prod-2 dòng duy nhất; prod-3 không biết base
        // và nhiều dòng khác đơn vị thì fail-closed bỏ cả hai.
        assertEquals(List.of(new Row("prod-1", "CAN"), new Row("prod-2", null)), kept);
    }
}
