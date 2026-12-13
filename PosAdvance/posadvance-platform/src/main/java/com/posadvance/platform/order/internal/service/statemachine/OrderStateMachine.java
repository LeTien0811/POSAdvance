package com.posadvance.platform.order.internal.service.statemachine;

import com.posadvance.platform.order.internal.entity.Order;
import com.posadvance.platform.order.internal.enums.OrderStatus;
import com.posadvance.platform.order.internal.exception.OrderInvalidStateException;
import com.posadvance.platform.order.internal.repository.OrderRepository;
import lombok.Builder;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.Objects;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class OrderStateMachine {

    private final OrderRepository orderRepository;

    @Getter
    @Builder
    public static class TransitionContext {
        private final String tenantMerchantId;
        private final String actorId;
        private final String actorRole;
        private final String paymentReference;
        private final BigDecimal paymentAmount;
        private final String cancelReason;
    }

    /**
     * Executes a validated state transition on an Order, enforcing tenant isolation,
     * permissions, preconditions, invariants, and optimistic concurrency.
     */
    @Transactional
    public Order transition(UUID orderId, OrderStatus targetStatus, TransitionContext context) {
        if (orderId == null) {
            throw new IllegalArgumentException("orderId must not be null");
        }
        if (targetStatus == null) {
            throw new IllegalArgumentException("targetStatus must not be null");
        }
        if (context == null || context.getTenantMerchantId() == null || context.getTenantMerchantId().isBlank()) {
            throw new IllegalArgumentException("Trusted tenant context (tenantMerchantId) is mandatory");
        }

        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new IllegalArgumentException("Order not found: " + orderId));

        // 1. Tenant Query Isolation Check
        if (!Objects.equals(order.getMerchantId(), context.getTenantMerchantId())) {
            log.error("Cross-tenant access rejected: order={} belonging to merchant={}, requested by tenant={}",
                    orderId, order.getMerchantId(), context.getTenantMerchantId());
            throw new IllegalArgumentException("Order not found for tenant: " + orderId);
        }

        // 2. Actor Authorization Check
        if (context.getActorId() == null || context.getActorId().isBlank()) {
            throw new SecurityException("Actor identity is required for order state transitions");
        }

        OrderStatus currentStatus = order.getStatus();

        // 3. Idempotent check: if already in target status
        if (currentStatus == targetStatus) {
            if (targetStatus == OrderStatus.PAID) {
                String existingReference = order.getPaymentReference();
                String incomingReference = context.getPaymentReference();
                // Từ chối xác nhận lại với mã thanh toán khác để bảo vệ tính idempotent.
                if (existingReference != null && incomingReference != null
                        && !Objects.equals(existingReference, incomingReference)) {
                    log.error("Conflicting payment reference on already PAID order {}: existing='{}', incoming='{}'",
                            orderId, existingReference, incomingReference);
                    throw new IllegalStateException(String.format(
                            "Order %s is already PAID with payment reference '%s'. Conflicting reference '%s' rejected.",
                            orderId, existingReference, incomingReference));
                }
                log.info("Order {} is already PAID with matching payment reference. Idempotent payment confirmation handled.", orderId);
                return order;
            }
            log.info("Order {} is already in target status {}. No-op return.", orderId, targetStatus);
            return order;
        }

        // 4. State Machine Transition Legality Check
        if (!currentStatus.canTransitionTo(targetStatus)) {
            log.error("Illegal state transition attempted for order {}: {} -> {}", orderId, currentStatus, targetStatus);
            if (currentStatus == OrderStatus.EXPIRED && targetStatus == OrderStatus.PAID) {
                throw new OrderInvalidStateException(String.format(
                        "Cannot transition order %s from EXPIRED to PAID. Late payment received after timeout; routed to Finance reconciliation / refund.",
                        orderId
                ));
            }
            throw new OrderInvalidStateException(
                    String.format("Invalid order transition from %s to %s for order %s", currentStatus, targetStatus, orderId)
            );
        }

        // 5. Precondition & Invariant Checks per Target State
        switch (targetStatus) {
            case PENDING_PAYMENT:
            case AWAITING_PAYMENT:
                validatePreconditionsForPendingPayment(order);
                break;

            case PAID:
                validatePreconditionsForPaid(order, context);
                break;

            case CANCELLED:
                validatePreconditionsForCancelled(order, context);
                break;

            case FULFILLED:
                validatePreconditionsForFulfilled(order);
                break;

            case COMPLETED:
                validatePreconditionsForCompleted(order);
                break;

            default:
                break;
        }

        // 6. Apply state change and save (triggers @Version check for optimistic locking)
        if (targetStatus == OrderStatus.PAID) {
            order.setPaymentReference(context.getPaymentReference());
        }
        order.setStatus(targetStatus);
        Order saved = orderRepository.save(order);
        log.info("Order {} successfully transitioned: {} -> {} by actor {} (version={})",
                saved.getId(), currentStatus, targetStatus, context.getActorId(), saved.getVersion());

        return saved;
    }

    private void validatePreconditionsForPendingPayment(Order order) {
        if (order.getItems() == null || order.getItems().isEmpty()) {
            throw new IllegalStateException("Cannot transition order to PENDING_PAYMENT without line items");
        }
        if (order.getTotalAmount() == null || order.getTotalAmount().compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalStateException("Cannot transition order to PENDING_PAYMENT with totalAmount <= 0");
        }
        if (order.getTaxQuoteSnapshot() == null) {
            throw new IllegalStateException("Cannot transition order to PENDING_PAYMENT without an attached Tax Snapshot");
        }
    }

    private void validatePreconditionsForPaid(Order order, TransitionContext context) {
        if (context.getActorRole() != null) {
            String role = context.getActorRole().toUpperCase();
            if (role.equals("UNTRUSTED") || role.equals("GUEST") || role.equals("ANONYMOUS")) {
                throw new SecurityException("Untrusted actor role '" + context.getActorRole() + "' cannot transition order to PAID");
            }
        }
        if (context.getPaymentReference() == null || context.getPaymentReference().isBlank()) {
            throw new IllegalStateException("Payment reference evidence is required to confirm order payment");
        }
        if (context.getPaymentAmount() == null || context.getPaymentAmount().compareTo(order.getTotalAmount()) != 0) {
            throw new IllegalStateException(String.format(
                    "Payment amount %s does not match order total amount %s",
                    context.getPaymentAmount(), order.getTotalAmount()
            ));
        }
    }

    private void validatePreconditionsForCancelled(Order order, TransitionContext context) {
        if (order.getStatus() == OrderStatus.PAID || order.getStatus() == OrderStatus.COMPLETED) {
            throw new OrderInvalidStateException(
                    "Cannot directly cancel an order that is already " + order.getStatus() +
                    ". A refund / credit adjustment workflow must be initiated via Finance."
            );
        }
    }

    private void validatePreconditionsForFulfilled(Order order) {
        if (order.getStatus() != OrderStatus.PAID) {
            throw new OrderInvalidStateException("Order must be PAID before it can be FULFILLED");
        }
    }

    private void validatePreconditionsForCompleted(Order order) {
        if (order.getStatus() != OrderStatus.PAID && order.getStatus() != OrderStatus.FULFILLED) {
            throw new OrderInvalidStateException("Order must be PAID or FULFILLED before it can be COMPLETED");
        }
    }
}

