package com.posadvance.platform.analytics.internal.service;

import com.posadvance.platform.finance.api.event.PaymentCompletedEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Slf4j
@Component
@RequiredArgsConstructor
public class AnalyticsPaymentEventListener {

    private final AnalyticsDashboardService dashboardService;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onPaymentCompleted(PaymentCompletedEvent event) {
        log.info("Analytics received PaymentCompletedEvent AFTER_COMMIT: orderId={}, amount={}, storeId={}",
                event.orderId(), event.amount(), event.storeId());
        try {
            dashboardService.handlePaymentCompleted(event);
        } catch (Exception e) {
            log.error("Lỗi khi cập nhật analytics dashboard từ sự kiện thanh toán orderId {}: {}",
                    event.orderId(), e.getMessage(), e);
        }
    }
}
