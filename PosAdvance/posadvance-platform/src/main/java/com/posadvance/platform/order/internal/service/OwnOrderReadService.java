package com.posadvance.platform.order.internal.service;

import com.posadvance.platform.authorization.api.AuthorizationApi;
import com.posadvance.platform.authorization.api.dto.authorization.AuthorizationDecisionDto;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.security.SecurityUtils;
import com.posadvance.platform.order.internal.dto.response.OrderReceiptResponse;
import com.posadvance.platform.order.internal.dto.response.OwnOrderPaymentStatusResponse;
import com.posadvance.platform.order.internal.entity.Order;
import com.posadvance.platform.order.internal.enums.OrderStatus;
import com.posadvance.platform.order.internal.enums.PaymentMethod;
import com.posadvance.platform.order.internal.exception.StoreAccessDeniedException;
import com.posadvance.platform.order.internal.repository.OrderRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

/** Candidate OWN read boundary. No ORDER_READ or broad-confirm fallback, payment commands or provider calls. */
@Service
@RequiredArgsConstructor
public class OwnOrderReadService {
    /** PERMISSION_CONTRACT_GAP: Catalog V2 has no own-only CASH/read capability. */
    @Deprecated
    private static final String OWN = "ORDER_PAYMENT_CONFIRM_OWN";
    private final CurrentActorContextProvider actors;
    private final AuthorizationApi authorization;
    private final OrderRepository orders;
    private final OrderReceiptService receipts;

    @Transactional(readOnly = true)
    public OwnOrderPaymentStatusResponse status(UUID id) {
        Order order = authorizedOwnCashOrder(id);
        if (order.getStatus() == null || order.getTotalAmount() == null || order.getTotalAmount().signum() < 0)
            throw new BusinessException("OWN_ORDER_SNAPSHOT_INCOMPLETE", HttpStatus.CONFLICT);
        return new OwnOrderPaymentStatusResponse(order.getId(), order.getStoreId(), order.getCashierKeycloakUserId(),
                order.getStatus().name(), order.getPaymentMethod().name(), order.getTotalAmount().toPlainString(),
                order.getCurrencyCode(), "PERSISTED_ORDER", Instant.now(),order.getInventoryFulfillmentMode(),order.getInventoryFulfillmentStatus(),order.getReservationId(),order.getInventoryFulfillmentError());
    }

    @Transactional(readOnly = true)
    public OrderReceiptResponse receipt(UUID id) {
        Order order = authorizedOwnCashOrder(id);
        // Conservative candidate scope: only the verified existing CASH completion state.
        if (order.getStatus() != OrderStatus.PAID)
            throw new BusinessException("OWN_RECEIPT_REQUIRES_PAID_CASH_ORDER", HttpStatus.CONFLICT);
        return receipts.renderSnapshot(order, order.getMerchantId());
    }

    private Order authorizedOwnCashOrder(UUID id) {
        CurrentActorContext actor;
        try {
            actor = actors.current();
            String authenticated = SecurityUtils.getCurrentKeycloakUserId();
            if (actor == null || blank(authenticated) || !authenticated.equals(actor.keycloakUserId())
                    || blank(actor.merchantId()) || blank(actor.membershipId()) || id == null)
                throw denied();
            requireSameActor(authorization.checkPermission(actor.merchantId(), authenticated, OWN), actor);
        } catch (RuntimeException ex) {
            throw denied();
        }
        Order order = orders.findById(id).orElseThrow(OwnOrderReadService::denied);
        if (!actor.merchantId().equals(order.getMerchantId()) || blank(order.getStoreId())
                || !actor.keycloakUserId().equals(order.getCashierKeycloakUserId())
                || order.getPaymentMethod() != PaymentMethod.CASH)
            throw denied();
        try {
            requireSameActor(authorization.checkStoreAccess(actor.keycloakUserId(), order.getStoreId()), actor);
            // Fresh action + actual persisted resource, including membership revocation during the lookup.
            requireSameActor(authorization.authorize(OWN, "ORDER", order.getId().toString(),
                    order.getMerchantId(), order.getStoreId()), actor);
        } catch (RuntimeException ex) {
            throw denied();
        }
        return order;
    }

    private static void requireSameActor(AuthorizationDecisionDto decision, CurrentActorContext actor) {
        if (decision == null || !decision.allowed() || !actor.merchantId().equals(decision.merchantId())
                || !actor.membershipId().equals(decision.membershipId())) throw denied();
    }

    private static boolean blank(String value) { return value == null || value.isBlank(); }
    private static StoreAccessDeniedException denied() { return new StoreAccessDeniedException("OWN_ORDER_READ_ACCESS_DENIED"); }
}
