package com.posadvance.platform.order.internal;

import com.posadvance.platform.common.exception.PermanentBusinessConflictException;
import com.posadvance.platform.finance.api.event.PaymentAuditExceptionEvent;
import com.posadvance.platform.finance.api.event.PaymentCompletedEvent;
import com.posadvance.platform.order.internal.service.OrderService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Event listener that updates order state to PAID when PaymentCompletedEvent is received.
 * Consumes Spring Application Event published by Finance module, avoiding cyclic dependencies.
 *
 * Resiliency & Payment Durability:
 * - If order update encounters a PermanentBusinessConflictException (e.g. Order is CANCELLED/EXPIRED - LATE_SUCCESS),
 *   we log a critical reconciliation audit warning and DO NOT propagate the exception. This guarantees the
 *   PaymentTransaction status=SUCCESS commits durably in Finance, PayOS receives HTTP 200 OK (stopping retries),
 *   and the discrepancy is persisted as an audit exception for manual reconciliation (UNMATCHED_PAYMENT).
 * - For transient or technical exceptions (database timeouts, optimistic locking failures), the exception
 *   propagates to roll back the local transaction, signaling the payment provider to retry.
 */
@Slf4j
@Component
public class PaymentCompletionEventListener {

    private final OrderService orderService;
    private final ApplicationEventPublisher eventPublisher;

    public PaymentCompletionEventListener(OrderService orderService) {
        this(orderService, null);
    }

    @Autowired
    public PaymentCompletionEventListener(OrderService orderService, @Autowired(required = false) ApplicationEventPublisher eventPublisher) {
        this.orderService = orderService;
        this.eventPublisher = eventPublisher;
    }

    @EventListener
    public void onPaymentCompleted(PaymentCompletedEvent event) {
        log.info("Nhận sự kiện thanh toán hoàn tất (PaymentCompletedEvent): orderId={}, amount={}, method={}",
                event.orderId(), event.amount(), event.paymentMethod());
        try {
            orderService.markOrderPaidVerified(event);
        } catch (PermanentBusinessConflictException e) {
            log.warn("LATE_SUCCESS AUDIT ALERT: Đơn hàng {} ở trạng thái xung đột vĩnh viễn [{}] ({}) nhưng đã nhận tiền thực từ cổng thanh toán. Không throw để bảo toàn PaymentTransaction SUCCESS và HTTP 200 OK.",
                    event.orderId(), e.getCurrentStatus(), e.getMessage());
            if (eventPublisher != null) {
                eventPublisher.publishEvent(new PaymentAuditExceptionEvent(
                        event.orderId(),
                        event.storeId(),
                        event.amount(),
                        "ORDER_ALREADY_TERMINAL",
                        String.format("Late payment received for %s order (%s): %s",
                                e.getCurrentStatus(), event.orderId(), e.getMessage())
                ));
            }
        } catch (Exception e) {
            log.error("Lỗi khi xử lý sự kiện PaymentCompletedEvent cho orderId {}: {}", event.orderId(), e.getMessage(), e);
            throw new IllegalStateException("Không thể hoàn tất cập nhật trạng thái đơn hàng khi thanh toán: " + e.getMessage(), e);
        }
    }
}
