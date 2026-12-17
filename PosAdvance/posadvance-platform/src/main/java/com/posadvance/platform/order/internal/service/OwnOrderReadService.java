package com.posadvance.platform.order.internal.service;

import com.posadvance.platform.authorization.api.AuthorizationApi;
import com.posadvance.platform.authorization.api.dto.authorization.AuthorizationDecisionDto;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.security.SecurityUtils;
import com.posadvance.platform.order.internal.dto.response.OrderReceiptResponse;
import com.posadvance.platform.order.internal.dto.response.OrderResponse;
import com.posadvance.platform.order.internal.dto.response.OrderSummaryResponse;
import com.posadvance.platform.order.internal.dto.response.OwnOrderPaymentStatusResponse;
import com.posadvance.platform.order.internal.entity.Order;
import com.posadvance.platform.order.internal.enums.OrderStatus;
import com.posadvance.platform.order.internal.enums.PaymentMethod;
import com.posadvance.platform.order.internal.exception.StoreAccessDeniedException;
import com.posadvance.platform.order.internal.repository.OrderRepository;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Ranh giới đọc đơn hàng do chính nhân viên/thu ngân tạo tại Store được phân công. */
@Service
@RequiredArgsConstructor
public class OwnOrderReadService {
    private static final String OWN = "ORDER_PAYMENT_CONFIRM_OWN";
    private static final String READ_OWN = "ORDER_READ_OWN";
    private final CurrentActorContextProvider actors;
    private final AuthorizationApi authorization;
    private final OrderRepository orders;
    private final OrderReceiptService receipts;

    @Transactional(readOnly = true)
    public Page<OrderSummaryResponse> listOwnOrders(
            OrderStatus status,
            PaymentMethod paymentMethod,
            LocalDateTime fromTime,
            LocalDateTime toTime,
            String keyword,
            Pageable pageable) {
        if (fromTime != null && toTime != null && fromTime.isAfter(toTime)) {
            throw new IllegalArgumentException("fromTime must not be after toTime");
        }
        CurrentActorContext actor = verifiedActor();
        if (blank(actor.storeId())) {
            throw denied();
        }
        authorizeOwnRead(actor, "STORE", actor.storeId(), actor.storeId());
        Pageable normalized = OrderServiceImpl.normalizeOrderPageable(pageable);
        Specification<Order> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(root.get("merchantId"), actor.merchantId()));
            predicates.add(cb.equal(root.get("storeId"), actor.storeId()));
            predicates.add(cb.equal(root.get("cashierKeycloakUserId"), actor.keycloakUserId()));
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            if (paymentMethod != null) {
                predicates.add(cb.equal(root.get("paymentMethod"), paymentMethod));
            }
            if (fromTime != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("createdAt"), fromTime));
            }
            if (toTime != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("createdAt"), toTime));
            }
            if (!blank(keyword)) {
                String pattern = "%" + OrderServiceImpl.escapeLikePattern(keyword.trim().toLowerCase()) + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("orderCode")), pattern, '\\'),
                        cb.like(cb.lower(root.get("customerId")), pattern, '\\')));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
        return orders.findAll(spec, normalized).map(OrderServiceImpl::toSummaryResponse);
    }

    @Transactional(readOnly = true)
    public OrderResponse detail(UUID id) {
        if (id == null) {
            throw denied();
        }
        CurrentActorContext actor = verifiedActor();
        Order order = orders.findById(id).orElseThrow(OwnOrderReadService::denied);
        if (!actor.merchantId().equals(order.getMerchantId()) || blank(order.getStoreId())
                || blank(actor.storeId()) || !actor.storeId().equals(order.getStoreId())
                || !actor.keycloakUserId().equals(order.getCashierKeycloakUserId())) {
            throw denied();
        }
        authorizeOwnRead(actor, "ORDER", order.getId().toString(), order.getStoreId());
        return OrderServiceImpl.toOrderResponse(order);
    }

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
        Order order = authorizedOwnReceiptOrder(id);
        // Conservative candidate scope: only the verified existing CASH completion state.
        if (order.getStatus() != OrderStatus.PAID)
            throw new BusinessException("OWN_RECEIPT_REQUIRES_PAID_CASH_ORDER", HttpStatus.CONFLICT);
        return receipts.renderSnapshot(order, order.getMerchantId());
    }

    private CurrentActorContext verifiedActor() {
        CurrentActorContext actor;
        try {
            actor = actors.current();
            String authenticated = SecurityUtils.getCurrentKeycloakUserId();
            if (actor == null || blank(authenticated) || !authenticated.equals(actor.keycloakUserId())
                    || blank(actor.merchantId()) || blank(actor.membershipId())) {
                throw denied();
            }
            return actor;
        } catch (RuntimeException ex) {
            throw denied();
        }
    }

    private void authorizeOwnRead(CurrentActorContext actor, String resourceType, String resourceId, String storeId) {
        AuthorizationDecisionDto storeAccess;
        try {
            storeAccess = authorization.checkStoreAccess(actor.keycloakUserId(), storeId);
        } catch (RuntimeException ex) {
            throw denied();
        }
        requireSameActorOrShift(storeAccess, actor);

        try {
            var ownRead = authorization.authorize(READ_OWN, resourceType, resourceId, actor.merchantId(), storeId);
            if (isSameActorAllowed(ownRead, actor)) return;
            if (ownRead != null && "OPERATIONAL_SHIFT_REQUIRED".equals(ownRead.reason()))
                throw new BusinessException("OPERATIONAL_SHIFT_REQUIRED", HttpStatus.FORBIDDEN);
            requireSameActorOrShift(authorization.authorize("ORDER_READ", resourceType, resourceId,
                    actor.merchantId(), storeId), actor);
        } catch (BusinessException ex) {
            throw ex;
        } catch (RuntimeException ex) {
            throw denied();
        }
    }

    private Order authorizedOwnReceiptOrder(UUID id) {
        CurrentActorContext actor = verifiedActor();
        if (id == null) throw denied();
        Order order = orders.findById(id).orElseThrow(OwnOrderReadService::denied);
        if (!actor.merchantId().equals(order.getMerchantId()) || blank(actor.storeId())
                || !actor.storeId().equals(order.getStoreId())
                || !actor.keycloakUserId().equals(order.getCashierKeycloakUserId())) throw denied();
        authorizeOwnRead(actor, "ORDER", id.toString(), order.getStoreId());
        if (order.getPaymentMethod() != PaymentMethod.CASH)
            throw new BusinessException("OWN_RECEIPT_REQUIRES_PAID_CASH_ORDER", HttpStatus.CONFLICT);
        return order;
    }

    private Order authorizedOwnCashOrder(UUID id) {
        CurrentActorContext actor = verifiedActor();
        if (id == null) {
            throw denied();
        }
        try {
            requireSameActorOrShift(authorization.checkPermission(actor.merchantId(), actor.keycloakUserId(), OWN), actor);
        } catch (BusinessException ex) {
            throw ex;
        } catch (RuntimeException ex) {
            throw denied();
        }
        Order order = orders.findById(id).orElseThrow(OwnOrderReadService::denied);
        if (!actor.merchantId().equals(order.getMerchantId()) || blank(order.getStoreId())
                || !actor.keycloakUserId().equals(order.getCashierKeycloakUserId())
                || blank(actor.storeId()) || !actor.storeId().equals(order.getStoreId())
                || order.getPaymentMethod() != PaymentMethod.CASH)
            throw denied();
        try {
            requireSameActorOrShift(authorization.checkStoreAccess(actor.keycloakUserId(), order.getStoreId()), actor);
            // Fresh action + actual persisted resource, including membership revocation during the lookup.
            requireSameActorOrShift(authorization.authorize(OWN, "ORDER", order.getId().toString(),
                    order.getMerchantId(), order.getStoreId()), actor);
        } catch (BusinessException ex) {
            throw ex;
        } catch (RuntimeException ex) {
            throw denied();
        }
        return order;
    }

    private static boolean isSameActorAllowed(AuthorizationDecisionDto decision, CurrentActorContext actor) {
        return decision != null && decision.allowed() && actor.merchantId().equals(decision.merchantId())
                && actor.membershipId().equals(decision.membershipId());
    }

    private static void requireSameActorOrShift(AuthorizationDecisionDto decision, CurrentActorContext actor) {
        if (decision != null && !decision.allowed() && "OPERATIONAL_SHIFT_REQUIRED".equals(decision.reason())) {
            throw new BusinessException("OPERATIONAL_SHIFT_REQUIRED", HttpStatus.FORBIDDEN);
        }
        if (!isSameActorAllowed(decision, actor)) throw denied();
    }

    private static boolean blank(String value) { return value == null || value.isBlank(); }
    private static StoreAccessDeniedException denied() { return new StoreAccessDeniedException("OWN_ORDER_READ_ACCESS_DENIED"); }
}
