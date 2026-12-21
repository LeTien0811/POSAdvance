package com.posadvance.platform.finance.internal.shift;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.posadvance.platform.accounting.api.tax.TaxProfileEvidenceApi;
import com.posadvance.platform.analytics.internal.controller.DashboardController;
import com.posadvance.platform.analytics.internal.entity.DashboardView;
import com.posadvance.platform.analytics.internal.service.AnalyticsDashboardService;
import com.posadvance.platform.authorization.api.AuthorizationApi;
import com.posadvance.platform.authorization.api.dto.authorization.AuthorizationDecisionDto;
import com.posadvance.platform.authorization.internal.controller.MachineAuthorizationController;
import com.posadvance.platform.authorization.internal.controller.MachineChatDelegationService;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.MembershipDomain;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.security.SecurityUtils;
import com.posadvance.platform.finance.api.FinancePermissions;
import com.posadvance.platform.finance.api.query.PaymentOrderLookup;
import com.posadvance.platform.finance.api.shift.OperationalShiftGate;
import com.posadvance.platform.finance.internal.dto.PaymentSearchRequest;
import com.posadvance.platform.finance.internal.repository.PaymentTransactionRepository;
import com.posadvance.platform.finance.internal.service.PaymentSearchService;
import com.posadvance.platform.finance.internal.service.SettlementEvidenceService;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;
import com.posadvance.platform.order.internal.controller.OrderDashboardController;
import com.posadvance.platform.order.internal.dto.response.DashboardResponse;
import com.posadvance.platform.order.internal.repository.OrderRepository;
import com.posadvance.platform.order.internal.salesreturn.service.ReturnAccessPolicy;
import com.posadvance.platform.order.internal.service.DashboardService;
import com.posadvance.platform.order.internal.service.DraftTaxDataService;
import com.posadvance.platform.order.internal.servicequeue.ServiceQueueService;
import com.posadvance.platform.order.internal.servicequeue.ServiceTask;
import com.posadvance.platform.order.internal.servicequeue.ServiceTaskHandoverRepository;
import com.posadvance.platform.order.internal.servicequeue.ServiceTaskRepository;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Page;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Kiểm chứng đóng toàn bộ đường bypass Shift Gate phát hiện ở CP-01A trên controller/service.
 */
class OperationalShiftGateCoverageTest {

    private static final String SUBJECT = "sub-staff-1";
    private static final String MERCHANT_ID = "merchant-1";
    private static final String STORE_ID = "store-1";
    private static final String MEMBER_ID = "member-1";
    private static final String ISSUER = "https://auth.test/realms/BanHangSo";

    @AfterEach
    void cleanup() {
        SecurityContextHolder.clearContext();
        RequestContextHolder.resetRequestAttributes();
    }

    private JwtAuthenticationToken bindJwtAndActor(CurrentActorContext actor) {
        Jwt jwt = Jwt.withTokenValue("tok")
                .header("alg", "none")
                .subject(actor.subject())
                .issuer(ISSUER)
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(300))
                .build();
        JwtAuthenticationToken auth = new JwtAuthenticationToken(jwt, List.of());
        SecurityContextHolder.getContext().setAuthentication(auth);
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.setAttribute(SecurityUtils.ATTR_CURRENT_ACTOR_CONTEXT, actor);
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(req));
        return auth;
    }

    private CurrentActorContext storeStaff() {
        return new CurrentActorContext("STORE", SUBJECT, MEMBER_ID, MERCHANT_ID,
                "MERCHANT_STAFF", MembershipDomain.STORE, STORE_ID, null, null, 0L, null, null,
                ISSUER, "ACTIVE", "binding", 0L, "group-1", "work-1", "role-1");
    }

    private CurrentActorContext merchantStaffNoStore() {
        return new CurrentActorContext("MERCHANT", SUBJECT, MEMBER_ID, MERCHANT_ID,
                "MERCHANT_STAFF", MembershipDomain.MERCHANT, null, null, null, 0L, null, null,
                ISSUER, "ACTIVE", "binding", 0L, "group-1", "work-1", "role-1");
    }

    @Test
    void analyticsDashboardControllerPropagatesShiftBlockAndPermitsOpenOrExempt() {
        CurrentActorContext staff = storeStaff();
        JwtAuthenticationToken auth = bindJwtAndActor(staff);
        AnalyticsDashboardService analytics = mock(AnalyticsDashboardService.class);
        AuthorizationApi authorization = mock(AuthorizationApi.class);
        DashboardController controller = new DashboardController(analytics, () -> staff);
        ReflectionTestUtils.setField(controller, "authorizationApi", authorization);

        when(authorization.authorize("STORE_OVERVIEW", "STORE", STORE_ID, MERCHANT_ID, STORE_ID))
                .thenReturn(AuthorizationDecisionDto.deny("OPERATIONAL_SHIFT_REQUIRED"));

        BusinessException blocked = assertThrows(BusinessException.class, () -> controller.getDashboard(auth));
        assertEquals("OPERATIONAL_SHIFT_REQUIRED", blocked.getMessage());
        assertEquals(HttpStatus.FORBIDDEN, blocked.getStatus());
        verifyNoInteractions(analytics);

        when(authorization.authorize("STORE_OVERVIEW", "STORE", STORE_ID, MERCHANT_ID, STORE_ID))
                .thenReturn(AuthorizationDecisionDto.permit(MERCHANT_ID, MEMBER_ID, "MERCHANT_STAFF"));
        when(analytics.getDashboardSafe(MERCHANT_ID)).thenReturn(new DashboardView());

        assertEquals(HttpStatus.OK, controller.getDashboard(auth).getStatusCode());
        verify(analytics).getDashboardSafe(MERCHANT_ID);
    }

    @Test
    void orderDashboardControllerPropagatesShiftBlockAndScopesStoreStaff() {
        CurrentActorContext staff = storeStaff();
        bindJwtAndActor(staff);
        DashboardService service = mock(DashboardService.class);
        AuthorizationApi authorization = mock(AuthorizationApi.class);
        OrderDashboardController controller = new OrderDashboardController(service);
        ReflectionTestUtils.setField(controller, "actors", (com.posadvance.platform.common.context.CurrentActorContextProvider) () -> staff);
        ReflectionTestUtils.setField(controller, "authorizationApi", authorization);

        when(authorization.authorize("ORDER_READ_STORE", "STORE", STORE_ID, MERCHANT_ID, STORE_ID))
                .thenReturn(AuthorizationDecisionDto.deny("OPERATIONAL_SHIFT_REQUIRED"));

        BusinessException blocked = assertThrows(BusinessException.class, controller::getDashboard);
        assertEquals("OPERATIONAL_SHIFT_REQUIRED", blocked.getMessage());
        verifyNoInteractions(service);

        when(authorization.authorize("ORDER_READ_STORE", "STORE", STORE_ID, MERCHANT_ID, STORE_ID))
                .thenReturn(AuthorizationDecisionDto.permit(MERCHANT_ID, MEMBER_ID, "MERCHANT_STAFF"));
        when(authorization.checkStoreAccess(SUBJECT, STORE_ID))
                .thenReturn(AuthorizationDecisionDto.permit(MERCHANT_ID, MEMBER_ID, "MERCHANT_STAFF"));
        when(service.getStoreDashboardData(MERCHANT_ID, STORE_ID)).thenReturn(DashboardResponse.builder().build());

        assertEquals(HttpStatus.OK, controller.getDashboard().getStatusCode());
        verify(service).getStoreDashboardData(MERCHANT_ID, STORE_ID);
    }

    @Test
    void draftTaxDataAndCashShiftAndSettlementPropagateOperationalShiftRequired() {
        CurrentActorContext staffMerchantView = merchantStaffNoStore();
        bindJwtAndActor(staffMerchantView);
        AuthorizationApi authorization = mock(AuthorizationApi.class);
        MerchantQueryApi merchants = mock(MerchantQueryApi.class);
        when(merchants.isStoreActive(MERCHANT_ID, STORE_ID)).thenReturn(true);
        when(authorization.authorize(any(), eq("STORE"), eq(STORE_ID), eq(MERCHANT_ID), eq(STORE_ID)))
                .thenReturn(AuthorizationDecisionDto.deny("OPERATIONAL_SHIFT_REQUIRED"));
        when(authorization.checkPermission(MERCHANT_ID, SUBJECT, FinancePermissions.PAYMENT_RECONCILIATION))
                .thenReturn(AuthorizationDecisionDto.deny("OPERATIONAL_SHIFT_REQUIRED"));

        DraftTaxDataService taxService = new DraftTaxDataService(
                () -> staffMerchantView,
                authorization,
                merchants,
                mock(OrderRepository.class),
                mock(com.posadvance.platform.finance.api.query.PaymentEvidenceReadApi.class),
                mock(TaxProfileEvidenceApi.class),
                new ObjectMapper());
        BusinessException taxEx = assertThrows(BusinessException.class, () -> taxService.read(
                new DraftTaxDataService.Request(STORE_ID, LocalDateTime.now().minusDays(1), LocalDateTime.now(), 0, 10)));
        assertEquals("OPERATIONAL_SHIFT_REQUIRED", taxEx.getMessage());

        CashShiftService cashShiftService = new CashShiftService(
                mock(CashShiftStore.class),
                () -> staffMerchantView,
                authorization,
                merchants,
                new CashShiftProperties());
        BusinessException cashEx = assertThrows(BusinessException.class,
                () -> cashShiftService.list(STORE_ID, false, 0, 10));
        assertEquals("OPERATIONAL_SHIFT_REQUIRED", cashEx.getMessage());

        PaymentSearchService paymentSearch = new PaymentSearchService(
                () -> staffMerchantView,
                merchants,
                authorization,
                mock(PaymentTransactionRepository.class));
        SettlementEvidenceService settlementEvidence = new SettlementEvidenceService(
                () -> staffMerchantView,
                authorization,
                paymentSearch,
                mock(PaymentOrderLookup.class));
        BusinessException settleEx = assertThrows(BusinessException.class,
                () -> settlementEvidence.export(new PaymentSearchRequest()));
        assertEquals("OPERATIONAL_SHIFT_REQUIRED", settleEx.getMessage());
    }

    @Test
    void serviceQueueCartAccessReturnPolicyAndMachineAuthEnforceShiftGate() {
        CurrentActorContext staff = storeStaff();
        JwtAuthenticationToken auth = bindJwtAndActor(staff);
        AuthorizationApi authorization = mock(AuthorizationApi.class);
        OperationalShiftGate shiftGate = mock(OperationalShiftGate.class);

        ServiceTaskRepository taskRepo = mock(ServiceTaskRepository.class);
        ServiceTaskHandoverRepository handoverRepo = mock(ServiceTaskHandoverRepository.class);
        ServiceQueueService queue = new ServiceQueueService(taskRepo, handoverRepo);
        ReflectionTestUtils.setField(queue, "actors", (com.posadvance.platform.common.context.CurrentActorContextProvider) () -> staff);
        ReflectionTestUtils.setField(queue, "authorization", authorization);
        ReflectionTestUtils.setField(queue, "operationalShifts", shiftGate);

        when(authorization.checkStoreAccess(SUBJECT, STORE_ID))
                .thenReturn(AuthorizationDecisionDto.permit(MERCHANT_ID, MEMBER_ID, "MERCHANT_STAFF"));
        when(authorization.authorize(any(), eq("STORE"), eq(STORE_ID), eq(MERCHANT_ID), eq(STORE_ID)))
                .thenReturn(AuthorizationDecisionDto.deny("OPERATIONAL_SHIFT_REQUIRED"));

        assertEquals("OPERATIONAL_SHIFT_REQUIRED",
                assertThrows(BusinessException.class, () -> queue.myQueue(MERCHANT_ID, STORE_ID, MEMBER_ID)).getMessage());

        when(authorization.authorize(eq("POS_OPERATION"), eq("STORE"), eq(STORE_ID), eq(MERCHANT_ID), eq(STORE_ID)))
                .thenReturn(AuthorizationDecisionDto.permit(MERCHANT_ID, MEMBER_ID, "MERCHANT_STAFF"));
        UUID taskId = UUID.randomUUID();
        when(taskRepo.findByIdAndMerchantId(taskId, MERCHANT_ID))
                .thenReturn(Optional.of(new ServiceTask(MERCHANT_ID, STORE_ID, UUID.randomUUID(), MEMBER_ID, MEMBER_ID, null, null, null)));
        doThrow(new BusinessException("OPERATIONAL_SHIFT_REQUIRED", HttpStatus.FORBIDDEN))
                .when(shiftGate).fence(MERCHANT_ID, STORE_ID);

        assertEquals("OPERATIONAL_SHIFT_REQUIRED",
                assertThrows(BusinessException.class, () -> queue.complete(MERCHANT_ID, taskId, MEMBER_ID, MEMBER_ID)).getMessage());

        when(authorization.authorize(any(), eq("SALES_RETURN"), eq("ret-1"), eq(MERCHANT_ID), eq(STORE_ID)))
                .thenReturn(AuthorizationDecisionDto.deny("OPERATIONAL_SHIFT_REQUIRED"));
        ReturnAccessPolicy returnPolicy = new ReturnAccessPolicy(() -> staff, authorization);
        assertEquals("OPERATIONAL_SHIFT_REQUIRED",
                assertThrows(BusinessException.class, () -> returnPolicy.read(MERCHANT_ID, STORE_ID, "ret-1")).getMessage());

        when(authorization.author("machine.pos.sync", "STORE", STORE_ID, STORE_ID, SUBJECT))
                .thenReturn(AuthorizationDecisionDto.deny("OPERATIONAL_SHIFT_REQUIRED"));
        MachineAuthorizationController machineController = new MachineAuthorizationController(authorization, () -> staff,
                mock(MachineChatDelegationService.class), org.mockito.Mockito.mock(com.posadvance.platform.admin.api.AdminPorts.AuthorizationPort.class));
        assertEquals("OPERATIONAL_SHIFT_REQUIRED",
                assertThrows(BusinessException.class, () -> machineController.verify(
                        new MachineAuthorizationController.VerifyRequest("machine.pos.sync", "STORE", STORE_ID, MERCHANT_ID, null),
                        auth)).getMessage());
    }
}
