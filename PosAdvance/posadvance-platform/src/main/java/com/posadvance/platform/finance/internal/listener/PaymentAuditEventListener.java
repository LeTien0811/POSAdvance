package com.posadvance.platform.finance.internal.listener;

import com.posadvance.platform.finance.api.event.PaymentAuditExceptionEvent;
import com.posadvance.platform.finance.internal.entity.PaymentAuditException;
import com.posadvance.platform.finance.internal.entity.PaymentTransaction;
import com.posadvance.platform.finance.internal.repository.PaymentAuditExceptionRepository;
import com.posadvance.platform.finance.internal.repository.PaymentTransactionRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.sql.Timestamp;
import java.util.Optional;
import java.util.UUID;

@Slf4j
@Component
@RequiredArgsConstructor
public class PaymentAuditEventListener {

    private final PaymentAuditExceptionRepository auditExceptionRepository;
    private final PaymentTransactionRepository transactionRepository;

    @EventListener
    public void onPaymentAuditException(PaymentAuditExceptionEvent event) {
        log.warn("Handling PaymentAuditExceptionEvent: orderId={}, type={}, note={}",
                event.orderId(), event.exceptionType(), event.note());

        UUID txId = null;
        Long providerRef = null;
        Optional<PaymentTransaction> txOpt = transactionRepository.findByOrderId(event.orderId());
        if (txOpt.isPresent()) {
            PaymentTransaction tx = txOpt.get();
            txId = tx.getId();
            providerRef = tx.getPayosOrderCode();
        }

        if (txId != null && auditExceptionRepository.existsByPaymentTransactionIdAndExceptionType(txId, event.exceptionType())) {
            log.info("PaymentAuditException already exists for transaction {} and type {}", txId, event.exceptionType());
            return;
        } else if (txId == null && auditExceptionRepository.existsByOrderIdAndExceptionTypeAndPaymentTransactionIdIsNull(event.orderId(), event.exceptionType())) {
            log.info("PaymentAuditException already exists for order {} and type {}", event.orderId(), event.exceptionType());
            return;
        }

        PaymentAuditException auditEx = PaymentAuditException.builder()
                .merchantId("RESOLVED_BY_STORE")
                .storeId(event.storeId())
                .paymentTransactionId(txId)
                .orderId(event.orderId())
                .providerReference(providerRef)
                .amount(event.amount())
                .exceptionType(event.exceptionType())
                .resolutionStatus("OPEN")
                .detectedAt(new Timestamp(System.currentTimeMillis()))
                .auditNote(event.note())
                .createdAt(new Timestamp(System.currentTimeMillis()))
                .updatedAt(new Timestamp(System.currentTimeMillis()))
                .build();

        auditExceptionRepository.saveAndFlush(auditEx);
        log.info("Saved durable PaymentAuditException: id={}, txId={}, status=OPEN", auditEx.getId(), txId);
    }
}

