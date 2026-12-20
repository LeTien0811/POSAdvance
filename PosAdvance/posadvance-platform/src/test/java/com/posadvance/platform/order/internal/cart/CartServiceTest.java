package com.posadvance.platform.order.internal.cart;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.order.internal.service.checkout.OrderCheckoutTransactionService;
import com.posadvance.platform.product.api.ProductCatalogQueryApi;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiFunction;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 6B-1A-FIX2: View gio tra availableUnits[] nap theo lo mot lenh
 * goi cho toan bo san pham trong gio (khong N+1), de FE dung
 * dropdown doi don vi sau F5 ke ca khi san pham khong nam tren
 * trang catalog hien tai.
 */
class CartServiceTest {

    private static final String MERCHANT = "merchant-1";
    private static final String STORE = "store-1";

    private OrderCartLineRepository lines;
    private CartAccess access;
    private CartCalculationService calculation;
    private ProductCatalogQueryApi catalog;
    private CartService service;
    private UUID cartId;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        lines = mock(OrderCartLineRepository.class);
        access = mock(CartAccess.class);
        calculation = mock(CartCalculationService.class);
        catalog = mock(ProductCatalogQueryApi.class);
        service = new CartService(
                mock(OrderCartRepository.class), lines,
                mock(OrderCartPreparationRepository.class),
                mock(OrderCartEventRepository.class), access, calculation,
                mock(ObjectProvider.class), mock(ObjectProvider.class),
                mock(OrderCheckoutTransactionService.class),
                new ObjectMapper(), mock(EntityManager.class));
        service.catalogContracts(catalog);
        cartId = UUID.randomUUID();

        var cart = mock(OrderCart.class);
        when(cart.getId()).thenReturn(cartId);
        when(cart.getMerchantId()).thenReturn(MERCHANT);
        when(cart.getStoreId()).thenReturn(STORE);
        when(cart.getStatus()).thenReturn("ACTIVE");
        when(cart.getVersion()).thenReturn(3L);
        when(cart.getCreatedAt()).thenReturn(Instant.now());
        when(cart.getUpdatedAt()).thenReturn(Instant.now());
        var actor = new CurrentActorContext("STORE", "user-1", "member-1",
                MERCHANT, "STAFF");
        when(access.locked(eq(cartId), any())).thenAnswer(invocation -> {
            BiFunction<OrderCart, CurrentActorContext, Object> action =
                    invocation.getArgument(1);
            return action.apply(cart, actor);
        });
        when(calculation.calculate(eq(MERCHANT), eq(STORE), any()))
                .thenReturn(new CartCalculationService.Result(Map.of(), null));
    }

    @Test
    void viewLoadsAvailableUnitsInOneBatchForWholeCart() {
        var lonLine = line("product-1", "LON");
        var thungLine = line("product-1", "THUNG");
        var otherLine = line("product-2", "CAI");
        when(lines.lockedLines(cartId))
                .thenReturn(List.of(lonLine, thungLine, otherLine));
        when(catalog.findActiveUnitsByProductIds(eq(MERCHANT), any()))
                .thenReturn(Map.of(
                        "product-1", List.of(
                                unit("LON", "Lon", "1"),
                                unit("THUNG", "Thung", "24")),
                        "product-2", List.of(unit("CAI", null, "1"))));

        var view = service.get(cartId);

        // Mot lenh goi lo duy nhat cho ca gio ba dong/hai san pham.
        verify(catalog, times(1))
                .findActiveUnitsByProductIds(eq(MERCHANT), any());
        assertEquals(3, view.lines().size());
        var first = view.lines().get(0).availableUnits();
        assertEquals(2, first.size());
        assertEquals("LON", first.get(0).unitCode());
        assertEquals("Lon", first.get(0).displayName());
        assertEquals(0, first.get(0).conversionFactor()
                .compareTo(BigDecimal.ONE));
        assertEquals("THUNG", first.get(1).unitCode());
        assertEquals("Thung", first.get(1).displayName());
        assertEquals(0, first.get(1).conversionFactor()
                .compareTo(new BigDecimal("24")));
        // Cung san pham hai dong dung chung danh sach don vi.
        assertEquals(first, view.lines().get(1).availableUnits());
        // displayName trong thi lui ve unitCode, khong hien null.
        assertEquals("CAI", view.lines().get(2).availableUnits()
                .get(0).displayName());
    }

    @Test
    void viewWithoutCatalogBeanStillReadableWithEmptyUnits() {
        // Fixture cu chua nap catalog: doc gio khong khoa duong
        // xoa dong/huy gio, availableUnits rong.
        service.catalogContracts(null);
        // Dung dong gio truoc khi khai bao stub de tranh
        // UnfinishedStubbing khi line() cung stub mock ben trong.
        var onlyLine = line("product-1", "LON");
        when(lines.lockedLines(cartId)).thenReturn(List.of(onlyLine));

        var view = service.get(cartId);

        assertEquals(1, view.lines().size());
        assertEquals(List.of(), view.lines().get(0).availableUnits());
    }

    private static OrderCartLine line(String productId, String unitCode) {
        var line = mock(OrderCartLine.class);
        when(line.getId()).thenReturn(UUID.randomUUID());
        when(line.getProductId()).thenReturn(productId);
        when(line.getQuantity()).thenReturn(BigDecimal.ONE);
        when(line.getStatus()).thenReturn("ACTIVE");
        when(line.getVersion()).thenReturn(1L);
        when(line.getUnitCode()).thenReturn(unitCode);
        return line;
    }

    private static ProductCatalogQueryApi.ProductUomLine unit(
            String code, String displayName, String factor) {
        return new ProductCatalogQueryApi.ProductUomLine(
                code, displayName, null, new BigDecimal(factor), null,
                "1".equals(factor), false, false, "ACTIVE", 1L);
    }
}
