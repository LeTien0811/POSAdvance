package com.posadvance.platform.order.internal.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.posadvance.platform.authorization.api.AuthorizationApi;
import com.posadvance.platform.authorization.api.dto.authorization.AuthorizationDecisionDto;
import com.posadvance.platform.catalog.api.CatalogApi;
import com.posadvance.platform.catalog.api.price.PriceCalculationApi;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.context.MembershipDomain;
import com.posadvance.platform.finance.api.FinanceApi;
import com.posadvance.platform.finance.api.PaymentInitializationApi;
import com.posadvance.platform.inventory.api.InventoryReservationApi;
import com.posadvance.platform.order.internal.dto.request.ConfirmDirectPaymentRequest;
import com.posadvance.platform.order.internal.entity.Order;
import com.posadvance.platform.order.internal.enums.OrderStatus;
import com.posadvance.platform.order.internal.enums.PaymentMethod;
import com.posadvance.platform.order.internal.exception.StoreAccessDeniedException;
import com.posadvance.platform.order.internal.repository.OrderLotAllocationRepository;
import com.posadvance.platform.order.internal.repository.OrderRepository;
import com.posadvance.platform.order.internal.service.checkout.OrderCheckoutTransactionService;
import com.posadvance.platform.order.internal.service.idempotency.OrderIdempotencyService;
import com.posadvance.platform.order.internal.util.OrderCodeGenerator;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

/**
 * ORD-PKG-01: Kiểm chứng ranh giới Own-Order (`ORDER_PAYMENT_CONFIRM_OWN`),
 * Store-wide (`ORDER_PAYMENT_CONFIRM`), cross-store và cross-tenant.
 */
class OrderPaymentAuthorizationTest {

        private OrderRepository orderRepository;
        private FinanceApi financeApi;
        private AuthorizationApi authorizationApi;
        private OrderServiceImpl orderService;
        private OwnOrderReadService ownOrderReadService;
        private CurrentActorContextProvider actors;

        @SuppressWarnings("unchecked")
        private final ObjectProvider<CatalogApi> catalogProvider = mock(ObjectProvider.class);

        private static final String MERCHANT_ID = "merchant-1";
        private static final String STORE_ID = "store-1";
        private static final String CASHIER_SUB = "keycloak-sub-cashier-1";
        private static final String MANAGER_SUB = "keycloak-sub-manager-1";
        private static final String MEMBERSHIP_UUID = "mem-uuid-999";

        @BeforeEach
        void setUp() {
                orderRepository = mock(OrderRepository.class);
                financeApi = mock(FinanceApi.class);
                authorizationApi = mock(AuthorizationApi.class);
                actors = mock(CurrentActorContextProvider.class);

                orderService = new OrderServiceImpl(
                                orderRepository,
                                mock(PriceCalculationApi.class),
                                catalogProvider,
                                mock(InventoryReservationApi.class),
                                mock(PaymentInitializationApi.class),
                                financeApi,
                                authorizationApi,
                                mock(OrderCodeGenerator.class),
                                new ObjectMapper(),
                                mock(OrderCheckoutTransactionService.class),
                                mock(OrderIdempotencyService.class),
                                mock(OrderLotAllocationRepository.class));

                org.springframework.test.util.ReflectionTestUtils.setField(orderService, "actors", actors);
                ownOrderReadService = new OwnOrderReadService(
                                actors,
                                authorizationApi,
                                orderRepository,
                                mock(OrderReceiptService.class));
        }

        @Test
        void verifiedProviderEvidenceDoesNotRequireAUserShift() {
                var shiftGate = mock(com.posadvance.platform.finance.api.shift.OperationalShiftGate.class);
                org.springframework.test.util.ReflectionTestUtils.setField(orderService, "operationalShifts",
                                shiftGate);
                UUID id = UUID.randomUUID();
                var amount = BigDecimal.TEN;
                when(orderRepository.findByIdWithLock(id)).thenReturn(Optional.of(Order.builder().id(id)
                                .merchantId(MERCHANT_ID).storeId(STORE_ID).status(OrderStatus.PAID).totalAmount(amount)
                                .build()));
                orderService.markOrderPaidVerified(new com.posadvance.platform.finance.api.event.PaymentCompletedEvent(
                                id.toString(), MERCHANT_ID, STORE_ID, amount, "PAYOS", java.time.Instant.now()));
                org.mockito.Mockito.verifyNoInteractions(shiftGate);
        }

        @AfterEach
        void clearSecurityContext() {
                SecurityContextHolder.clearContext();
        }

        private void authenticateAs(String subject, String membershipId, String roleType) {
                Jwt jwt = Jwt.withTokenValue("test-jwt")
                                .header("alg", "none")
                                .issuer("https://auth.test/realms/BanHangSo")
                                .claim("sub", subject)
                                .claim("merchant_id", MERCHANT_ID)
                                .build();
                var authToken = new JwtAuthenticationToken(jwt, List.of(() -> "ROLE_USER"));
                SecurityContextHolder.getContext().setAuthentication(authToken);
                when(actors.current()).thenReturn(new CurrentActorContext(
                                "STORE",
                                subject,
                                membershipId,
                                MERCHANT_ID,
                                roleType,
                                MembershipDomain.STORE,
                                STORE_ID,
                                null,
                                null,
                                1L,
                                null,
                                null,
                                "https://auth.test",
                                "ACTIVE",
                                "bind-1",
                                1L,
                                null,
                                "working-1",
                                "role-1"));
        }

        private Order sampleOrder(String merchantId, String storeId, String creatorSub, PaymentMethod method) {
                return Order.builder()
                                .id(UUID.randomUUID())
                                .merchantId(merchantId)
                                .storeId(storeId)
                                .orderCode("ORD-TEST-01")
                                .cashierKeycloakUserId(creatorSub)
                                .paymentMethod(method)
                                .totalAmount(new BigDecimal("50000"))
                                .currencyCode("VND")
                                .status(OrderStatus.AWAITING_PAYMENT)
                                .inventoryFulfillmentMode("LEGACY_IMMEDIATE")
                                .inventoryFulfillmentStatus("LEGACY_DEDUCTED")
                                .build();
        }

        private ConfirmDirectPaymentRequest cashRequest() {
                ConfirmDirectPaymentRequest req = new ConfirmDirectPaymentRequest();
                req.setPaymentMethod("CASH");
                return req;
        }

        @Test
        void ownOrderPositive_cashierConfirmedDespiteMembershipUuidDiffersFromSubject() {
                authenticateAs(CASHIER_SUB, MEMBERSHIP_UUID, "STORE_STAFF");
                Order order = sampleOrder(MERCHANT_ID, STORE_ID, CASHIER_SUB, PaymentMethod.CASH);
                when(orderRepository.findByIdWithLock(order.getId())).thenReturn(Optional.of(order));
                when(orderRepository.findById(order.getId())).thenReturn(Optional.of(order));
                when(orderRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

                when(authorizationApi.checkPermission(MERCHANT_ID, CASHIER_SUB, "ORDER_PAYMENT_CONFIRM"))
                                .thenReturn(AuthorizationDecisionDto.deny("PERMISSION_DENIED"));
                when(authorizationApi.checkPermission(MERCHANT_ID, CASHIER_SUB, "ORDER_PAYMENT_CONFIRM_OWN"))
                                .thenReturn(AuthorizationDecisionDto.permit(MERCHANT_ID, MEMBERSHIP_UUID,
                                                "STORE_STAFF"));
                when(authorizationApi.checkStoreAccess(CASHIER_SUB, STORE_ID))
                                .thenReturn(AuthorizationDecisionDto.permit(MERCHANT_ID, MEMBERSHIP_UUID,
                                                "STORE_STAFF"));
                when(authorizationApi.authorize("ORDER_PAYMENT_CONFIRM_OWN", "ORDER", order.getId().toString(),
                                MERCHANT_ID, STORE_ID))
                                .thenReturn(AuthorizationDecisionDto.permit(MERCHANT_ID, MEMBERSHIP_UUID,
                                                "STORE_STAFF"));

                var statusView = ownOrderReadService.status(order.getId());
                assertEquals(CASHIER_SUB, statusView.cashierKeycloakUserId());

                var res = orderService.confirmDirectPayment(order.getId(), cashRequest(), MERCHANT_ID);
                assertEquals("PAID", res.getStatus());
                verify(financeApi).recordDirectPaymentTransaction(
                                order.getId().toString(),
                                MERCHANT_ID,
                                STORE_ID,
                                new BigDecimal("50000"),
                                "CASH",
                                null,
                                MEMBERSHIP_UUID);
        }

        @Test
        void ownOrderNegative_rejectsOtherStaffOrderAndManualTransfer() {
                authenticateAs(CASHIER_SUB, MEMBERSHIP_UUID, "STORE_STAFF");
                Order otherOrder = sampleOrder(MERCHANT_ID, STORE_ID, "another-staff-sub", PaymentMethod.CASH);
                when(orderRepository.findByIdWithLock(otherOrder.getId())).thenReturn(Optional.of(otherOrder));

                when(authorizationApi.checkPermission(MERCHANT_ID, CASHIER_SUB, "ORDER_PAYMENT_CONFIRM"))
                                .thenReturn(AuthorizationDecisionDto.deny("PERMISSION_DENIED"));
                when(authorizationApi.checkPermission(MERCHANT_ID, CASHIER_SUB, "ORDER_PAYMENT_CONFIRM_OWN"))
                                .thenReturn(AuthorizationDecisionDto.permit(MERCHANT_ID, MEMBERSHIP_UUID,
                                                "STORE_STAFF"));
                when(authorizationApi.checkStoreAccess(CASHIER_SUB, STORE_ID))
                                .thenReturn(AuthorizationDecisionDto.permit(MERCHANT_ID, MEMBERSHIP_UUID,
                                                "STORE_STAFF"));
                when(authorizationApi.authorize("ORDER_PAYMENT_CONFIRM_OWN", "ORDER", otherOrder.getId().toString(),
                                MERCHANT_ID, STORE_ID))
                                .thenReturn(AuthorizationDecisionDto.permit(MERCHANT_ID, MEMBERSHIP_UUID,
                                                "STORE_STAFF"));

                assertThrows(StoreAccessDeniedException.class,
                                () -> orderService.confirmDirectPayment(otherOrder.getId(), cashRequest(),
                                                MERCHANT_ID));
                verify(financeApi, never())
                                .recordDirectPaymentTransaction(
                                                any(), any(), any(), any(), any(),
                                                any(), any());
        }

        @Test
        void storeWidePositive_managerCanConfirmOtherStaffOrder() {
                authenticateAs(MANAGER_SUB, "mem-manager-1", "STORE_MANAGER");
                Order cashierOrder = sampleOrder(MERCHANT_ID, STORE_ID, CASHIER_SUB, PaymentMethod.CASH);
                when(orderRepository.findByIdWithLock(cashierOrder.getId())).thenReturn(Optional.of(cashierOrder));
                when(orderRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

                when(authorizationApi.checkPermission(MERCHANT_ID, MANAGER_SUB, "ORDER_PAYMENT_CONFIRM"))
                                .thenReturn(AuthorizationDecisionDto.permit(MERCHANT_ID, "mem-manager-1",
                                                "STORE_MANAGER"));
                when(authorizationApi.checkStoreAccess(MANAGER_SUB, STORE_ID))
                                .thenReturn(AuthorizationDecisionDto.permit(MERCHANT_ID, "mem-manager-1",
                                                "STORE_MANAGER"));
                when(authorizationApi.authorize("ORDER_PAYMENT_CONFIRM", "ORDER", cashierOrder.getId().toString(),
                                MERCHANT_ID, STORE_ID))
                                .thenReturn(AuthorizationDecisionDto.permit(MERCHANT_ID, "mem-manager-1",
                                                "STORE_MANAGER"));

                var res = orderService.confirmDirectPayment(cashierOrder.getId(), cashRequest(), MERCHANT_ID);
                assertEquals("PAID", res.getStatus());
        }

        @Test
        void storeWideNegativeAndCrossStoreAndCrossTenantDenied() {
                authenticateAs(CASHIER_SUB, MEMBERSHIP_UUID, "STORE_STAFF");
                Order crossStoreOrder = sampleOrder(MERCHANT_ID, "store-other", CASHIER_SUB, PaymentMethod.CASH);
                Order crossTenantOrder = sampleOrder("merchant-other", STORE_ID, CASHIER_SUB, PaymentMethod.CASH);
                when(orderRepository.findByIdWithLock(crossStoreOrder.getId()))
                                .thenReturn(Optional.of(crossStoreOrder));
                when(orderRepository.findByIdWithLock(crossTenantOrder.getId()))
                                .thenReturn(Optional.of(crossTenantOrder));

                when(authorizationApi.checkPermission(eq(MERCHANT_ID), eq(CASHIER_SUB), eq("ORDER_PAYMENT_CONFIRM")))
                                .thenReturn(AuthorizationDecisionDto.deny("PERMISSION_DENIED"));
                when(authorizationApi.checkPermission(eq(MERCHANT_ID), eq(CASHIER_SUB),
                                eq("ORDER_PAYMENT_CONFIRM_OWN")))
                                .thenReturn(AuthorizationDecisionDto.permit(MERCHANT_ID, MEMBERSHIP_UUID,
                                                "STORE_STAFF"));
                when(authorizationApi.checkStoreAccess(CASHIER_SUB, "store-other"))
                                .thenReturn(AuthorizationDecisionDto.deny("STORE_SCOPE_DENIED"));

                assertThrows(StoreAccessDeniedException.class,
                                () -> orderService.confirmDirectPayment(crossStoreOrder.getId(), cashRequest(),
                                                MERCHANT_ID));
                assertThrows(StoreAccessDeniedException.class,
                                () -> orderService.confirmDirectPayment(crossTenantOrder.getId(), cashRequest(),
                                                MERCHANT_ID));

                // Missing both ORDER_PAYMENT_CONFIRM & ORDER_PAYMENT_CONFIRM_OWN -> denied even
                // if PAYMENT_OPERATION exists
                when(authorizationApi.checkPermission(eq(MERCHANT_ID), eq(CASHIER_SUB),
                                eq("ORDER_PAYMENT_CONFIRM_OWN")))
                                .thenReturn(AuthorizationDecisionDto.deny("PERMISSION_DENIED"));
                assertThrows(StoreAccessDeniedException.class,
                                () -> orderService.confirmDirectPayment(crossStoreOrder.getId(), cashRequest(),
                                                MERCHANT_ID));
        }

        @Test
        @SuppressWarnings("unchecked")
        void ownOrderRead_allowsOwnListAndDetailAndBlocksOtherStaffOrOutOfShift() {
                authenticateAs(CASHIER_SUB, MEMBERSHIP_UUID, "STORE_STAFF");
                Order ownQrOrder = sampleOrder(MERCHANT_ID, STORE_ID, CASHIER_SUB, PaymentMethod.TRANSFER);
                Order otherStaffOrder = sampleOrder(MERCHANT_ID, STORE_ID, "other-staff-sub", PaymentMethod.CASH);
                Order foreignStoreOrder = sampleOrder(MERCHANT_ID, "store-other", CASHIER_SUB, PaymentMethod.CASH);

                when(authorizationApi.checkStoreAccess(CASHIER_SUB, STORE_ID))
                                .thenReturn(AuthorizationDecisionDto.permit(MERCHANT_ID, MEMBERSHIP_UUID,
                                                "STORE_STAFF"));
                when(authorizationApi.authorize("ORDER_READ_OWN", "STORE", STORE_ID, MERCHANT_ID, STORE_ID))
                                .thenReturn(AuthorizationDecisionDto.permit(MERCHANT_ID, MEMBERSHIP_UUID,
                                                "STORE_STAFF"));
                when(authorizationApi.authorize("ORDER_READ_OWN", "ORDER", ownQrOrder.getId().toString(),
                                MERCHANT_ID, STORE_ID))
                                .thenReturn(AuthorizationDecisionDto.permit(MERCHANT_ID, MEMBERSHIP_UUID,
                                                "STORE_STAFF"));

                when(orderRepository.findAll(any(org.springframework.data.jpa.domain.Specification.class),
                                any(org.springframework.data.domain.Pageable.class)))
                                .thenReturn(new org.springframework.data.domain.PageImpl<>(List.of(ownQrOrder)));
                when(orderRepository.findById(ownQrOrder.getId())).thenReturn(Optional.of(ownQrOrder));
                when(orderRepository.findById(otherStaffOrder.getId())).thenReturn(Optional.of(otherStaffOrder));
                when(orderRepository.findById(foreignStoreOrder.getId())).thenReturn(Optional.of(foreignStoreOrder));

                var listPage = ownOrderReadService.listOwnOrders(null, null, null, null, null,
                                org.springframework.data.domain.PageRequest.of(0, 20));
                assertEquals(1, listPage.getTotalElements());
                assertEquals(ownQrOrder.getId(), listPage.getContent().getFirst().getId());

                var ownDetail = ownOrderReadService.detail(ownQrOrder.getId());
                assertEquals(ownQrOrder.getId(), ownDetail.getId());
                assertEquals(CASHIER_SUB, ownDetail.getCashierKeycloakUserId());

                assertThrows(StoreAccessDeniedException.class,
                                () -> ownOrderReadService.detail(otherStaffOrder.getId()));
                assertThrows(StoreAccessDeniedException.class,
                                () -> ownOrderReadService.detail(foreignStoreOrder.getId()));

                when(authorizationApi.authorize("ORDER_READ_OWN", "STORE", STORE_ID, MERCHANT_ID, STORE_ID))
                                .thenReturn(AuthorizationDecisionDto.deny("OPERATIONAL_SHIFT_REQUIRED"));
                var shiftErr = assertThrows(com.posadvance.platform.common.exception.BusinessException.class,
                                () -> ownOrderReadService.listOwnOrders(null, null, null, null, null,
                                                org.springframework.data.domain.PageRequest.of(0, 20)));
                assertEquals("OPERATIONAL_SHIFT_REQUIRED", shiftErr.getMessage());
        }
        @Test
        void legacyOrderReadCannotSelectMerchantWideQueryFromStore() {
                authenticateAs(CASHIER_SUB, MEMBERSHIP_UUID, "STORE_STAFF");
                var permit = AuthorizationDecisionDto.permit(MERCHANT_ID, MEMBERSHIP_UUID, "STORE_STAFF");
                when(authorizationApi.checkStoreAccess(CASHIER_SUB, STORE_ID)).thenReturn(permit);
                when(authorizationApi.authorize("ORDER_READ", "STORE", STORE_ID, MERCHANT_ID, STORE_ID))
                        .thenReturn(permit);
                // Even a hypothetical broad decision cannot widen a Store membership.
                when(authorizationApi.authorize("ORDER_READ", "MERCHANT", MERCHANT_ID, MERCHANT_ID, null))
                        .thenReturn(permit);
                Order own = sampleOrder(MERCHANT_ID, STORE_ID, CASHIER_SUB, PaymentMethod.CASH);
                Order other = sampleOrder(MERCHANT_ID, STORE_ID, MANAGER_SUB, PaymentMethod.CASH);
                when(orderRepository.findByMerchantIdAndStoreIdOrderByCreatedAtDesc(MERCHANT_ID, STORE_ID))
                        .thenReturn(List.of(own, other));
                assertEquals(List.of(own.getId()), orderService.getOrders(MERCHANT_ID).stream()
                        .map(response -> response.getId()).toList());
                verify(orderRepository, never()).findByMerchantIdOrderByCreatedAtDesc(MERCHANT_ID);
                verify(authorizationApi, never()).authorize("ORDER_READ", "MERCHANT", MERCHANT_ID, MERCHANT_ID, null);
                when(orderRepository.findById(other.getId())).thenReturn(Optional.of(other));
                assertThrows(com.posadvance.platform.order.internal.exception.OrderNotFoundException.class,
                        () -> orderService.getOrderByIdAndMerchantId(other.getId(), MERCHANT_ID));
        }

        @Test
        void ownReceiptRequiresReadRatherThanPaymentAndRejectsOtherStaff() {
                authenticateAs(CASHIER_SUB, MEMBERSHIP_UUID, "STORE_STAFF");
                Order own = sampleOrder(MERCHANT_ID, STORE_ID, CASHIER_SUB, PaymentMethod.CASH);
                own.setStatus(OrderStatus.PAID);
                Order foreign = sampleOrder(MERCHANT_ID, STORE_ID, "other", PaymentMethod.CASH);
                foreign.setStatus(OrderStatus.PAID);
                when(orderRepository.findById(own.getId())).thenReturn(Optional.of(own));
                when(orderRepository.findById(foreign.getId())).thenReturn(Optional.of(foreign));
                var permit = AuthorizationDecisionDto.permit(MERCHANT_ID, MEMBERSHIP_UUID, "STORE_STAFF");
                when(authorizationApi.checkStoreAccess(CASHIER_SUB, STORE_ID)).thenReturn(permit);
                when(authorizationApi.checkPermission(MERCHANT_ID, CASHIER_SUB, "ORDER_PAYMENT_CONFIRM_OWN")).thenReturn(permit);
                assertThrows(StoreAccessDeniedException.class, () -> ownOrderReadService.receipt(own.getId()));
                when(authorizationApi.authorize("ORDER_READ_OWN", "ORDER", own.getId().toString(), MERCHANT_ID, STORE_ID)).thenReturn(permit);
                org.junit.jupiter.api.Assertions.assertDoesNotThrow(() -> { ownOrderReadService.receipt(own.getId()); });
                assertThrows(StoreAccessDeniedException.class, () -> ownOrderReadService.receipt(foreign.getId()));
        }
}
