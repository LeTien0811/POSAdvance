package com.posadvance.platform.finance.internal;

import com.posadvance.platform.finance.api.FinanceApi;
import com.posadvance.platform.finance.api.PaymentInitializationApi;
import com.posadvance.platform.finance.api.dto.CreatePaymentCommand;
import com.posadvance.platform.finance.api.dto.FinanceSummaryDto;
import com.posadvance.platform.finance.api.dto.PaymentLinkResult;
import com.posadvance.platform.finance.api.event.PaymentCompletedEvent;
import com.posadvance.platform.finance.internal.entity.PaymentTransaction;
import com.posadvance.platform.finance.internal.repository.PaymentTransactionRepository;
import com.posadvance.platform.finance.internal.service.PaymentService;
import com.posadvance.platform.finance.api.OfflinePaymentReference;
import com.posadvance.platform.finance.api.query.PaymentOrderLookup;
import com.posadvance.platform.finance.api.query.PaymentOrderSnapshot;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Propagation;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Internal implementation of PaymentInitializationApi and FinanceApi.
 * Strictly adheres to modular monolith boundaries.
 */
@Service
@Slf4j
public class PaymentServiceImpl implements PaymentInitializationApi, FinanceApi {

    private final PaymentService paymentService;
    private final PaymentTransactionRepository transactionRepository;
    private final ApplicationEventPublisher eventPublisher;

    private final PaymentOrderLookup orderLookup;

    @Autowired
    public PaymentServiceImpl(PaymentService service, PaymentTransactionRepository repository,
                              ApplicationEventPublisher publisher, PaymentOrderLookup lookup) {
        this.paymentService=service;this.transactionRepository=repository;this.eventPublisher=publisher;this.orderLookup=lookup;
    }
    // Legacy fixture constructor: no coordination provider means commands fail closed.
    public PaymentServiceImpl(PaymentService service, PaymentTransactionRepository repository, ApplicationEventPublisher publisher) {
        this(service,repository,publisher,null);
    }
    private PaymentOrderSnapshot lockTarget(String orderId,String storeId) {
        if(orderLookup==null)throw new IllegalStateException("Payment coordination unavailable");
        return orderLookup.lockForPayment(orderId,storeId)
                .filter(o -> orderId.equals(o.orderId()) && storeId.equals(o.storeId()))
                .orElseThrow(()->new IllegalArgumentException("Payment Order scope is invalid"));
    }
    private boolean waiting(PaymentOrderSnapshot o) {
        return "AWAITING_PAYMENT".equals(o.status()) || "PENDING".equals(o.status()) || "PENDING_PAYMENT".equals(o.status());
    }
    @Override
    @Transactional(propagation=Propagation.MANDATORY)
    public String prepareNewOfflineOrder(String orderId,String merchantId,String storeId) {
        if(orderLookup==null || merchantId==null || merchantId.isBlank() || storeId==null || storeId.isBlank())
            throw new IllegalStateException("Offline payment coordination unavailable");
        var reference=OfflinePaymentReference.forNewOrder(orderId);
        if(orderLookup.findForPayment(orderId,storeId).isPresent()
                || !transactionRepository.findByOrderIdIn(List.of(orderId)).isEmpty())
            throw new IllegalStateException("Offline provenance may only be issued for a NEW Order");
        return reference;
    }
    @Override
    @Transactional(propagation=Propagation.MANDATORY)
    public boolean canCancelUnpaidOrder(String orderId,String merchantId,String storeId) {
        var o=lockTarget(orderId,storeId);
        return merchantId!=null && merchantId.equals(o.merchantId())
                && "CASH".equals(o.paymentMethod()) && "AWAITING_PAYMENT".equals(o.status())
                && OfflinePaymentReference.matches(orderId,o.paymentReference())
                && transactionRepository.findByOrderIdIn(List.of(orderId)).isEmpty();
    }

    @Override
    @Transactional
    public PaymentLinkResult createPaymentLink(CreatePaymentCommand command) {
        if (command == null || command.amount() == null) {
            return PaymentLinkResult.failed("INVALID_PAYMENT_COMMAND");
        }

        var target=lockTarget(command.orderId(),command.storeId());
        if(command.merchantId()==null || !command.merchantId().equals(target.merchantId()) || target.totalAmount()==null
                || command.amount().compareTo(target.totalAmount())!=0
                || command.paymentMethod()==null || !command.paymentMethod().equalsIgnoreCase(target.paymentMethod()))
            throw new IllegalArgumentException("Payment command does not match authoritative Order");

        // Direct cash payment: Record transaction directly with verified storeId
        if ("CASH".equalsIgnoreCase(command.paymentMethod())) {
            recordDirectPaymentTransaction(
                    command.orderId(),
                    command.merchantId(),
                    command.storeId(),
                    command.amount(),
                    "CASH"
            );
            return PaymentLinkResult.qr(UUID.randomUUID().toString(), null, null);
        }

        // PayOS QR generation
        try {
            String checkoutUrl = paymentService.generateQrCode(
                    command.storeId(),
                    command.orderId(),
                    command.amount()
            );
            return PaymentLinkResult.qr(command.orderId(), checkoutUrl, checkoutUrl);
        } catch (Exception e) {
            log.error("Failed to generate PayOS QR for order {}: {}", command.orderId(), e.getMessage());
            return PaymentLinkResult.failed(e.getMessage());
        }
    }

    @Override
    @Transactional
    public void recordDirectPaymentTransaction(String orderId, String merchantId, String storeId,
                                              BigDecimal amount, String paymentMethod) {
        if (storeId == null || storeId.isBlank()) {
            throw new IllegalArgumentException("storeId must be verified and non-empty for direct payment transaction");
        }

        var target=lockTarget(orderId,storeId);
        if(merchantId==null || !merchantId.equals(target.merchantId()) || amount==null
                || target.totalAmount()==null || amount.compareTo(target.totalAmount())!=0)
            throw new IllegalArgumentException("Direct payment scope/amount does not match Order");
        String method=paymentMethod!=null?paymentMethod:"CASH";
        if(!"CASH".equalsIgnoreCase(method) && !"MANUAL_TRANSFER".equalsIgnoreCase(method))
            throw new IllegalArgumentException("Direct payment must be offline");

        // Idempotency: Check if matching successful transaction already exists for this orderId, store, method, and amount
        List<PaymentTransaction> existingList = transactionRepository.findByOrderIdIn(java.util.List.of(orderId));
        for (PaymentTransaction tx : existingList) {
            String current=transactionRepository.findCurrentStatusById(tx.getId())
                    .orElseThrow(()->new IllegalStateException("Payment evidence disappeared"));
            if ("SUCCESS".equalsIgnoreCase(current)) {
                if (tx.getPaymentMethod().equalsIgnoreCase(paymentMethod != null ? paymentMethod : "CASH")
                        && tx.getAmount().compareTo(amount) == 0
                        && storeId.equals(tx.getStoreId())) {
                    log.info("PaymentTransaction already recorded for orderId={}, method={}, amount={}, skipping duplicate creation",
                            orderId, tx.getPaymentMethod(), tx.getAmount());
                    return;
                } else {
                    throw new IllegalStateException("Xung đột giao dịch tài chính: Đơn hàng " + orderId
                            + " đã có giao dịch thành công (" + tx.getPaymentMethod() + " " + tx.getAmount() + " VND).");
                }
            }
        }

        if(!waiting(target) || !("CASH".equals(target.paymentMethod()) || "MANUAL_TRANSFER".equals(target.paymentMethod())))
            throw new IllegalArgumentException("Order is not awaiting offline payment");

        log.info("Recording direct payment transaction: orderId={}, storeId={}, amount={}, method={}",
                orderId, storeId, amount, paymentMethod);

        PaymentTransaction transaction = PaymentTransaction.builder()
                .storeId(storeId) // Enforce store_id from trusted context, never confused with merchantId
                .orderId(orderId)
                .amount(amount)
                .paymentMethod(paymentMethod != null ? paymentMethod : "CASH")
                .payosOrderCode(null)
                .status("SUCCESS")
                .build();

        transactionRepository.save(transaction);

        // Publish synchronous domain event for state synchronization
        eventPublisher.publishEvent(new PaymentCompletedEvent(
                orderId,
                merchantId,
                storeId,
                amount,
                paymentMethod != null ? paymentMethod : "CASH",
                Instant.now()
        ));
    }

    @Override
    @Transactional(readOnly = true)
    public FinanceSummaryDto getFinanceSummary(String storeOrMerchantId) {
        BigDecimal revenue = getTotalRevenue(storeOrMerchantId);
        long count = getTotalTransactionCount(storeOrMerchantId);
        return new FinanceSummaryDto(storeOrMerchantId, revenue, count);
    }

    @Override
    @Transactional(readOnly = true)
    public BigDecimal getTotalRevenue(String storeOrMerchantId) {
        if (storeOrMerchantId == null || storeOrMerchantId.isBlank()) {
            return BigDecimal.ZERO;
        }
        BigDecimal sum = transactionRepository.sumSuccessfulAmountByStoreId(storeOrMerchantId);
        return sum != null ? sum : BigDecimal.ZERO;
    }

    @Override
    @Transactional(readOnly = true)
    public long getTotalTransactionCount(String storeOrMerchantId) {
        if (storeOrMerchantId == null || storeOrMerchantId.isBlank()) {
            return 0L;
        }
        return transactionRepository.countSuccessfulByStoreId(storeOrMerchantId);
    }
}
