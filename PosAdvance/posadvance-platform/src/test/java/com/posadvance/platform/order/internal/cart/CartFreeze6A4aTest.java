package com.posadvance.platform.order.internal.cart;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.MembershipDomain;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.inventory.api.InventoryHoldApi;
import com.posadvance.platform.order.api.cart.CartContracts.Checkout;
import com.posadvance.platform.order.api.cart.CartContracts.LineCalculation;
import com.posadvance.platform.order.api.cart.CartContracts.Payment;
import com.posadvance.platform.order.api.cart.CartContracts.Preparation;
import com.posadvance.platform.order.api.cart.CartContracts.Totals;
import com.posadvance.platform.order.internal.entity.Order;
import com.posadvance.platform.order.internal.service.checkout.OrderCheckoutTransactionService;
import com.posadvance.platform.price.api.PromotionClaimApi;
import com.posadvance.platform.product.api.ProductConfigurationApi;
import com.posadvance.platform.product.api.VatClassificationApi;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.ObjectProvider;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiFunction;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** 6A-4a: Freeze giu ton + claim, Unfreeze/expire nha dung mot lan. */
class CartFreeze6A4aTest {

    private static final String MERCHANT = "merchant-1";
    private static final String STORE = "store-1";
    private static final String PRODUCT = "product-1";

    private OrderCartRepository carts;
    private OrderCartLineRepository lines;
    private OrderCartPreparationRepository preparations;
    private OrderCartEventRepository events;
    private CartAccess access;
    private CartCalculationService calculation;
    private InventoryHoldApi holds;
    private PromotionClaimApi claims;
    private VatClassificationApi vats;
    private OrderCheckoutTransactionService checkoutService;
    private CartService service;
    private OrderCart cart;
    private OrderCartLine line;
    private UUID configId;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        carts = mock(OrderCartRepository.class);
        lines = mock(OrderCartLineRepository.class);
        preparations = mock(OrderCartPreparationRepository.class);
        events = mock(OrderCartEventRepository.class);
        access = mock(CartAccess.class);
        calculation = mock(CartCalculationService.class);
        holds = mock(InventoryHoldApi.class);
        claims = mock(PromotionClaimApi.class);
        vats = mock(VatClassificationApi.class);
        ObjectProvider<ProductConfigurationApi> configProvider = mock(ObjectProvider.class);
        ProductConfigurationApi configurations = mock(ProductConfigurationApi.class);
        when(configProvider.getIfUnique()).thenReturn(configurations);
        configId = UUID.randomUUID();
        when(configurations.requirePinned(eq(MERCHANT), eq(STORE), eq(PRODUCT), eq(configId)))
                .thenReturn(new ProductConfigurationApi.Snapshot(configId,
                        com.posadvance.platform.product.api.enums.InventoryTrackingMode.TRACKED,
                        "LON", null, "GOODS"));
        ObjectProvider<com.posadvance.platform.order.api.cart.CartCustomerAuthorityApi> customers =
                mock(ObjectProvider.class);
        checkoutService = mock(OrderCheckoutTransactionService.class);
        service = new CartService(carts, lines, preparations, events, access, calculation,
                configProvider, customers, checkoutService,
                new ObjectMapper().registerModule(new JavaTimeModule()),
                mock(EntityManager.class));
        ObjectProvider<PromotionClaimApi> claimsProvider = mock(ObjectProvider.class);
        when(claimsProvider.getIfUnique()).thenReturn(claims);
        service.freezeContracts(holds, claimsProvider, vats);

        cart = new OrderCart();
        cart.setId(UUID.randomUUID());
        cart.setMerchantId(MERCHANT);
        cart.setStoreId(STORE);
        cart.setMembershipId("member-1");
        cart.setMembershipDomain("STORE");
        cart.setCreatorId("user-1");
        cart.setStatus("ACTIVE");
        cart.setVersion(3);
        cart.setCreatedAt(Instant.now());
        cart.setUpdatedAt(Instant.now());

        line = new OrderCartLine();
        line.setId(UUID.randomUUID());
        line.setCartId(cart.getId());
        line.setProductId(PRODUCT);
        line.setQuantity(BigDecimal.ONE);
        line.setStatus("ACTIVE");
        line.setQuantityRevision(1);
        line.setConfigurationId(configId);
        line.setUnitCode("THUNG");
        line.setConversionRate(new BigDecimal("24"));
        line.setBaseUnitCode("LON");
        line.setBaseQuantity(new BigDecimal("24"));

        var actor = new CurrentActorContext("STORE", "user-1", "member-1", MERCHANT,
                "STAFF", MembershipDomain.STORE, STORE, "binding-1", 1L, 1L);
        when(access.locked(any(), any())).thenAnswer(invocation -> {
            BiFunction<OrderCart, CurrentActorContext, Object> action = invocation.getArgument(1);
            return action.apply(cart, actor);
        });
        when(lines.lockedLines(cart.getId())).thenReturn(List.of(line));
        when(carts.saveAndFlush(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(preparations.saveAndFlush(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(events.saveAndFlush(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(vats.lockAndValidateActiveVat("VAT_10")).thenReturn(
                new VatClassificationApi.VatSummaryView("VAT_10", null, "VAT 10", null,
                        "TAXABLE", new BigDecimal("10"), new BigDecimal("0.10"), "10",
                        null, null, "ACTIVE", 1L, false, true));
        when(claims.claim(eq(MERCHANT), eq("promo-1"), eq("ORDER"), any(), any()))
                .thenAnswer(invocation -> new PromotionClaimApi.ClaimView(
                        "claim-1", "promo-1", MERCHANT, "ORDER",
                        invocation.getArgument(3), invocation.getArgument(4),
                        BigDecimal.ZERO, invocation.getArgument(4), "CLAIMED"));
        when(holds.hold(any())).thenAnswer(invocation -> {
            InventoryHoldApi.Hold command = invocation.getArgument(0);
            return new InventoryHoldApi.State(command.reservationId(), MERCHANT, STORE,
                    "CART", cart.getId(), command.referenceVersion(), "HELD", 1, null,
                    Instant.now(), command.expiresAt(), command.lines());
        });
    }

    private CartCalculationService.Result result(boolean sufficient) {
        var lineCalculation = new LineCalculation(PRODUCT, "THUNG", BigDecimal.ONE,
                new BigDecimal("24"), "LON", new BigDecimal("24"),
                new BigDecimal("220000"), "MERCHANT_BASE", "rule-1", "VND",
                "promo-1", "Giam Thung", new BigDecimal("2000"), new BigDecimal("2000"),
                false, false, new BigDecimal("218000"),
                new BigDecimal("220000"), new BigDecimal("2000"), new BigDecimal("218000"),
                "VAT_10", "TAXABLE", new BigDecimal("10"), new BigDecimal("0.10"), "10",
                "TAXABLE_RATE", "10", new BigDecimal("218000"), BigDecimal.ZERO,
                new BigDecimal("218000"), sufficient ? BigDecimal.ONE : BigDecimal.ZERO,
                sufficient, true, "GOODS", "Nuoc ngot", "SKU-1", 1L, "item-1", null, null);
        return new CartCalculationService.Result(Map.of(line.getId(), lineCalculation),
                new Totals(new BigDecimal("220000"), new BigDecimal("2000"),
                        new BigDecimal("218000"), new BigDecimal("218000"), BigDecimal.ZERO,
                        new BigDecimal("218000"), "VND"));
    }

    @Test
    void freezeClaimsPromotionAndHoldsBaseQuantityForFifteenMinutes() {
        when(calculation.calculate(eq(MERCHANT), eq(STORE), any())).thenReturn(result(true));

        var frozen = service.freeze(cart.getId(), 3);

        assertEquals("FROZEN", cart.getStatus());
        assertEquals(4, cart.getVersion());
        assertNotNull(frozen.frozenOrderId());
        assertEquals(frozen.preparation().id(), frozen.reservationId());
        assertTrue(frozen.frozenExpiresAt().isAfter(Instant.now().plusSeconds(14 * 60)));
        assertTrue(frozen.frozenExpiresAt().isBefore(Instant.now().plusSeconds(16 * 60)));
        verify(claims).claim(eq(MERCHANT), eq("promo-1"), eq("ORDER"),
                eq(frozen.frozenOrderId().toString()), eq(new BigDecimal("2000")));
        var captor = ArgumentCaptor.forClass(InventoryHoldApi.Hold.class);
        verify(holds).hold(captor.capture());
        var hold = captor.getValue();
        assertEquals("CART", hold.referenceType());
        assertEquals(4, hold.referenceVersion());
        assertEquals(0, hold.lines().getFirst().quantity().compareTo(new BigDecimal("24")));
        assertEquals("THUNG", hold.lines().getFirst().unitCode());
        assertEquals(frozen.frozenExpiresAt(), hold.expiresAt());
    }

    @Test
    void freezeInsufficientStockBlocksBeforeClaimAndHold() {
        when(calculation.calculate(eq(MERCHANT), eq(STORE), any())).thenReturn(result(false));

        var ex = assertThrows(BusinessException.class, () -> service.freeze(cart.getId(), 3));

        assertEquals("INSUFFICIENT_STOCK", ex.getErrorCode());
        verify(claims, never()).claim(any(), any(), any(), any(), any());
        verify(holds, never()).hold(any());
        assertEquals("ACTIVE", cart.getStatus());
    }

    @Test
    void unfreezeReleasesHoldAndClaimAndReturnsCartToActive() {
        when(calculation.calculate(eq(MERCHANT), eq(STORE), any())).thenReturn(result(true));
        var frozen = service.freeze(cart.getId(), 3);
        when(holds.release(any())).thenReturn(new InventoryHoldApi.State(
                frozen.reservationId(), MERCHANT, STORE, "CART", cart.getId(), 4,
                "RELEASED", 2, null, Instant.now(), frozen.frozenExpiresAt(), List.of()));

        var view = service.unfreeze(cart.getId(), 4);

        assertEquals("ACTIVE", view.status());
        assertNull(cart.getReservationId());
        assertNull(cart.getFrozenOrderId());
        assertNull(cart.getFrozenExpiresAt());
        verify(holds).release(new InventoryHoldApi.Transition(frozen.reservationId(), 1,
                "CART_RELEASE:" + frozen.preparation().id(), null));
        verify(claims).releaseForSource(MERCHANT, "ORDER",
                frozen.frozenOrderId().toString(), "FROZEN_UNFREEZE:" + cart.getId());
    }

    @Test
    void expireDueFrozenReleasesClaimAndHoldExactlyOnce() {
        cart.setStatus("FROZEN");
        cart.setPreparationId(UUID.randomUUID());
        cart.setReservationId(cart.getPreparationId());
        cart.setFrozenOrderId(UUID.randomUUID());
        cart.setFrozenExpiresAt(Instant.now().minusSeconds(60));
        when(carts.findById(cart.getId())).thenReturn(Optional.of(cart));
        when(carts.lock(cart.getId())).thenReturn(Optional.of(cart));
        UUID frozenOrderId = cart.getFrozenOrderId();
        when(holds.expireDue(eq(cart.getReservationId()), any())).thenReturn(true);

        assertTrue(service.expireDueFrozen(cart.getId()));

        assertEquals("ACTIVE", cart.getStatus());
        assertNull(cart.getFrozenOrderId());
        verify(claims).releaseForSource(MERCHANT, "ORDER",
                frozenOrderId.toString(), "FROZEN_EXPIRED:" + cart.getId());
    }

    @Test
    void checkoutAfterTaxConfigurationChangeUsesFrozenEvidenceWithoutRecalculation() throws Exception {
        when(calculation.calculate(eq(MERCHANT), eq(STORE), any())).thenReturn(result(true));
        var frozen = service.freeze(cart.getId(), 3);
        var preparationRow = ArgumentCaptor.forClass(OrderCartPreparation.class);
        verify(preparations).saveAndFlush(preparationRow.capture());
        when(preparations.findById(frozen.preparation().id()))
                .thenReturn(Optional.of(preparationRow.getValue()));

        // TAX-UNLOCK-1: doi cau hinh thue sau Freeze khong duoc tinh lai
        // evidence trong TTL; neu checkout cham calculation thi test do ngay.
        clearInvocations(calculation);
        when(calculation.calculate(any(), any(), any()))
                .thenThrow(new AssertionError("Frozen checkout must not recalculate tax"));

        var order = mock(Order.class);
        when(order.getId()).thenReturn(frozen.frozenOrderId());
        when(order.getOrderCode()).thenReturn("ORD-FROZEN-TAX");
        when(order.getCashierKeycloakUserId()).thenReturn("user-1");
        when(order.getMerchantId()).thenReturn(MERCHANT);
        when(order.getStoreId()).thenReturn(STORE);
        when(order.getTotalAmount()).thenReturn(new BigDecimal("218000"));
        var source = ArgumentCaptor.forClass(PreparedCartCheckout.class);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<Payment>> payments = ArgumentCaptor.forClass(List.class);
        when(checkoutService.confirmFrozenCheckout(source.capture(), payments.capture()))
                .thenReturn(order);

        var result = service.checkout(cart.getId(), new Checkout(4, frozen.preparation().id(),
                List.of(new Payment("CASH", new BigDecimal("218000"), null))));

        assertEquals(frozen.frozenOrderId(), result.orderId());
        assertEquals("CONSUMED", cart.getStatus());
        assertEquals(new BigDecimal("218000.00"), payments.getValue().getFirst().amount());
        var evidenceField = PreparedCartCheckout.class.getDeclaredField("preparation");
        evidenceField.setAccessible(true);
        var evidence = (Preparation) evidenceField.get(source.getValue());
        assertEquals(frozen.preparation().id(), evidence.id());
        assertEquals(0, evidence.total().compareTo(new BigDecimal("218000")));
        assertEquals("VAT_10", evidence.lines().getFirst().calculation().vatClassificationCode());
        verify(calculation, never()).calculate(any(), any(), any());
    }
}
