package com.posadvance.platform.finance.internal.service;

import com.posadvance.platform.common.exception.PermanentBusinessConflictException;
import com.posadvance.platform.finance.api.event.PaymentCompletedEvent;
import com.posadvance.platform.finance.internal.entity.MerchantBankAccount;
import com.posadvance.platform.finance.internal.entity.PaymentAuditException;
import com.posadvance.platform.finance.internal.entity.PaymentTransaction;
import com.posadvance.platform.finance.internal.exception.TransactionNotFoundException;
import com.posadvance.platform.finance.internal.exception.WebhookVerificationException;
import com.posadvance.platform.finance.internal.repository.MerchantBankAccountRepository;
import com.posadvance.platform.finance.internal.repository.PaymentAuditExceptionRepository;
import com.posadvance.platform.finance.internal.repository.PaymentTransactionRepository;
import com.posadvance.platform.finance.api.query.PaymentOrderLookup;
import com.posadvance.platform.finance.api.query.PaymentOrderSnapshot;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.payos.model.webhooks.Webhook;
import vn.payos.model.webhooks.WebhookData;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;

@Service
@RequiredArgsConstructor
@Slf4j
public class WebhookService {

    private final PaymentTransactionRepository transactionRepository;
    private final MerchantBankAccountRepository bankAccountRepository;
    private final PaymentAuditExceptionRepository auditExceptionRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final PayOSWebhookVerifier payosVerifier;
    private final PaymentOrderLookup orderLookup;

    @Transactional(noRollbackFor = PermanentBusinessConflictException.class)
    public void processWebhook(Webhook webhookPayload) {
        if (webhookPayload == null || webhookPayload.getData() == null) {
            throw new WebhookVerificationException("Dữ liệu webhook không hợp lệ (payload hoặc data bị rỗng)");
        }

        Long orderCode = webhookPayload.getData().getOrderCode();
        if (orderCode == null) {
            throw new WebhookVerificationException("Order code trong webhook bị thiếu");
        }

        log.info("Processing PayOS webhook for order code: {}", orderCode);

        // 1. Tra cứu PaymentTransaction theo payosOrderCode
        PaymentTransaction transaction = transactionRepository.findByPayosOrderCode(orderCode)
                .orElseThrow(() -> new TransactionNotFoundException("Không tìm thấy giao dịch cho orderCode: " + orderCode));

        // 2. Tra cứu MerchantBankAccount theo storeId của transaction để lấy checksum key chính xác
        MerchantBankAccount bankAccount = bankAccountRepository.findByStoreId(transaction.getStoreId())
                .orElseThrow(() -> new WebhookVerificationException("Chưa cấu hình tài khoản ngân hàng cho store: " + transaction.getStoreId()));

        // 3. SECURITY GATE: Xác thực chữ ký webhook với checksumKey của store TRƯỚC MỌI THAO TÁC NGHIỆP VỤ
        String clientId = bankAccount.getPayosClientId() != null ? bankAccount.getPayosClientId().trim() : "";
        String apiKey = bankAccount.getPayosApiKey() != null ? bankAccount.getPayosApiKey().trim() : "";
        String checksumKey = bankAccount.getPayosChecksumKey() != null ? bankAccount.getPayosChecksumKey().trim() : "";

        try {
            WebhookData verifiedData = payosVerifier.verify(webhookPayload, clientId, apiKey, checksumKey);
            if (verifiedData == null) {
                throw new WebhookVerificationException("Xác minh chữ ký thất bại: dữ liệu giải mã null");
            }
        } catch (WebhookVerificationException wve) {
            throw wve;
        } catch (Exception e) {
            log.error("PayOS webhook signature verification failed for orderCode {}: {}", orderCode, e.getMessage());
            throw new WebhookVerificationException("Chữ ký PayOS webhook không hợp lệ: " + e.getMessage(), e);
        }

        // 4. SECURITY GATE: Kiểm tra tính toàn vẹn số tiền nhận được
        long expectedAmount = transaction.getAmount().longValue();
        long receivedAmount = webhookPayload.getData().getAmount();
        if (expectedAmount != receivedAmount) {
            log.error("Số tiền thanh toán webhook không khớp: expected={}, received={}", expectedAmount, receivedAmount);
            throw new WebhookVerificationException("Số tiền thanh toán không khớp với giao dịch: expected "
                    + expectedAmount + " but got " + receivedAmount);
        }

        // Already committed SUCCESS is immutable; recovery may lock Order, but never
        // rewrite Payment or lose the existing late/duplicate reconciliation policy.
        String current=transactionRepository.findCurrentStatusById(transaction.getId())
                .orElseThrow(()->new TransactionNotFoundException("Payment evidence disappeared"));
        if("SUCCESS".equalsIgnoreCase(current)) {
            try {
                if(orderLookup.lockForPayment(transaction.getOrderId(),transaction.getStoreId()).isPresent())
                    healOrderStateIfPending(transaction);
            } catch(RuntimeException ex) {
                log.warn("Committed SUCCESS recovery deferred for transaction {} ({})",transaction.getId(),ex.getClass().getSimpleName());
            }
            return;
        }
        // All mutating paths lock Order FIRST, then re-read scalar status after waiting.
        // Do not reject terminal Orders: a genuine late SUCCESS keeps the existing audit policy.
        orderLookup.lockForPayment(transaction.getOrderId(),transaction.getStoreId())
                .filter(o -> transaction.getOrderId().equals(o.orderId()) && transaction.getStoreId().equals(o.storeId()))
                .orElseThrow(()->new IllegalStateException("Payment Order scope is invalid"));
        current=transactionRepository.findCurrentStatusById(transaction.getId())
                .orElseThrow(()->new TransactionNotFoundException("Payment evidence disappeared"));
        if("SUCCESS".equalsIgnoreCase(current)) {
            healOrderStateIfPending(transaction);
            return;
        }
        transaction.setStatus(current);

        // 6. Kiểm tra mã trạng thái trả về từ PayOS
        boolean isSuccessCode = "00".equals(webhookPayload.getCode())
                || "PAID".equalsIgnoreCase(webhookPayload.getCode())
                || "PAID".equalsIgnoreCase(webhookPayload.getDesc());

        if (isSuccessCode) {
            // Cập nhật trạng thái giao dịch thành SUCCESS và flush xuống PostgreSQL
            transaction.setStatus("SUCCESS");
            transactionRepository.save(transaction);
            transactionRepository.flush();

            // Phát sự kiện PaymentCompletedEvent trong cùng local transaction:
            // PaymentCompletionEventListener (ở Order module) sẽ bắt sự kiện đồng bộ và chuyển trạng thái Order sang PAID
            try {
                eventPublisher.publishEvent(new PaymentCompletedEvent(
                        transaction.getOrderId(),
                        null, // merchantId resolved by subscriber
                        transaction.getStoreId(),
                        transaction.getAmount(),
                        transaction.getPaymentMethod() != null ? transaction.getPaymentMethod() : "PAYOS_QR",
                        Instant.now()
                ));
                log.info("Xử lý webhook thành công: transactionId={}, orderId={}, status=SUCCESS",
                        transaction.getId(), transaction.getOrderId());
            } catch (PermanentBusinessConflictException pbce) {
                log.warn("LATE_SUCCESS DETECTED: Đơn hàng {} ở trạng thái xung đột vĩnh viễn [{}] ({}) nhưng thanh toán thành công. Lưu vết exception bền vững.",
                        transaction.getOrderId(), pbce.getCurrentStatus(), pbce.getMessage());
                recordDurableAuditException(transaction, "ORDER_ALREADY_TERMINAL",
                        String.format("Late payment received for %s order (%s): %s",
                                pbce.getCurrentStatus(), transaction.getOrderId(), pbce.getMessage()));
                // Do not rethrow: transaction commits as SUCCESS, PayOS receives 200 OK (stops retrying)
            }
        } else {
            log.warn("Webhook nhận mã trạng thái không thành công: code={}, desc={}",
                    webhookPayload.getCode(), webhookPayload.getDesc());
            transaction.setStatus("FAILED");
            transactionRepository.save(transaction);
        }
    }

    private void healOrderStateIfPending(PaymentTransaction transaction) {
        try {
            if (orderLookup == null) {
                return;
            }
            Optional<PaymentOrderSnapshot> orderOpt = orderLookup.findForPayment(transaction.getOrderId(), transaction.getStoreId());
            if (orderOpt.isPresent()) {
                String status = orderOpt.get().status();
                if ("AWAITING_PAYMENT".equalsIgnoreCase(status) || "PENDING_PAYMENT".equalsIgnoreCase(status) || "PENDING".equalsIgnoreCase(status)) {
                    log.info("Self-healing order {} from {} to PAID on idempotent webhook retry",
                            transaction.getOrderId(), status);
                    eventPublisher.publishEvent(new PaymentCompletedEvent(
                            transaction.getOrderId(),
                            null,
                            transaction.getStoreId(),
                            transaction.getAmount(),
                            transaction.getPaymentMethod() != null ? transaction.getPaymentMethod() : "PAYOS_QR",
                            Instant.now()
                    ));
                }
            }
        } catch (PermanentBusinessConflictException pbce) {
            log.warn("Idempotent retry for order {} encountered terminal conflict: {}", transaction.getOrderId(), pbce.getMessage());
            recordDurableAuditException(transaction, "ORDER_ALREADY_TERMINAL", pbce.getMessage());
        } catch (Exception e) {
            log.warn("Could not check/heal order {} state: {}", transaction.getOrderId(), e.getMessage());
        }
    }

    private void recordDurableAuditException(PaymentTransaction transaction, String exceptionType, String note) {
        if (auditExceptionRepository == null) {
            return;
        }
        if (auditExceptionRepository.existsByPaymentTransactionIdAndExceptionType(transaction.getId(), exceptionType)) {
            log.info("PaymentAuditException already recorded for transaction {} and type {}", transaction.getId(), exceptionType);
            return;
        }

        PaymentAuditException auditEx = PaymentAuditException.builder()
                .merchantId("RESOLVED_BY_STORE")
                .storeId(transaction.getStoreId())
                .paymentTransactionId(transaction.getId())
                .orderId(transaction.getOrderId())
                .providerReference(transaction.getPayosOrderCode())
                .amount(transaction.getAmount())
                .exceptionType(exceptionType)
                .resolutionStatus("OPEN")
                .detectedAt(new Timestamp(System.currentTimeMillis()))
                .auditNote(note)
                .createdAt(new Timestamp(System.currentTimeMillis()))
                .updatedAt(new Timestamp(System.currentTimeMillis()))
                .build();
        auditExceptionRepository.saveAndFlush(auditEx);
        log.info("Durable PaymentAuditException successfully persisted: id={}, txId={}, status=OPEN",
                auditEx.getId(), transaction.getId());
    }
}
