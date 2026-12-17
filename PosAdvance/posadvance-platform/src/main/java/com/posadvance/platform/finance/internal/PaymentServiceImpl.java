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
    // POS MoneyAccount linkage: setter optional để không phá constructor fixture cũ;
    // thiếu bean thì confirm tiền mặt fail-closed, không ghi PAID không vào quỹ.
    private com.posadvance.platform.finance.internal.money.MoneyAccountRepository moneyAccounts;
    private com.posadvance.platform.finance.api.MoneyMovementApi moneyMovements;
    @Autowired(required = false)
    public void moneyAccountLinkage(
            com.posadvance.platform.finance.internal.money.MoneyAccountRepository accounts,
            com.posadvance.platform.finance.api.MoneyMovementApi movements) {
        this.moneyAccounts = accounts; this.moneyMovements = movements;
    }

    /** Chọn quỹ nhận tiền POS: tường minh phải thuộc Merchant, đúng Store (hoặc cấp Merchant),
     * ACTIVE, đúng loại (CASH→quỹ tiền mặt, MANUAL_TRANSFER→BANK/E_WALLET), VND.
     * Không gửi: ưu tiên quỹ của Store, sau đó cấp Merchant; phải duy nhất. */
    private UUID resolvePosMoneyAccount(String merchantId, String storeId, String method, UUID requested) {
        if (moneyAccounts == null || moneyMovements == null)
            throw new IllegalStateException("MONEY_ACCOUNT_LINKAGE_UNAVAILABLE");
        java.util.function.Predicate<com.posadvance.platform.finance.internal.money.MoneyAccount> typeOk =
            a -> "CASH".equalsIgnoreCase(method) ? "CASH".equals(a.getAccountType())
                    : ("BANK".equals(a.getAccountType()) || "E_WALLET".equals(a.getAccountType()));
        if (requested != null) {
            var account = moneyAccounts.findById(requested)
                    .filter(a -> merchantId.equals(a.getMerchantId()))
                    .orElseThrow(() -> new IllegalArgumentException("MONEY_ACCOUNT_NOT_FOUND_IN_SCOPE"));
            if (account.getStoreId() != null && !account.getStoreId().equals(storeId))
                throw new IllegalArgumentException("MONEY_ACCOUNT_STORE_MISMATCH");
            if (!"ACTIVE".equals(account.getStatus()) || !typeOk.test(account)
                    || !"VND".equals(account.getCurrency()))
                throw new IllegalArgumentException("MONEY_ACCOUNT_NOT_ELIGIBLE_FOR_POS");
            return account.getId();
        }
        var eligible = moneyAccounts.findByMerchantIdOrderByNameAsc(merchantId).stream()
                .filter(a -> "ACTIVE".equals(a.getStatus()) && typeOk.test(a) && "VND".equals(a.getCurrency()))
                .toList();
        var storeScoped = eligible.stream().filter(a -> storeId.equals(a.getStoreId())).toList();
        var candidates = !storeScoped.isEmpty() ? storeScoped
                : eligible.stream().filter(a -> a.getStoreId() == null).toList();
        if (candidates.isEmpty())
            throw new IllegalStateException("MONEY_ACCOUNT_REQUIRED: chưa có quỹ "
                    + ("CASH".equalsIgnoreCase(method) ? "tiền mặt" : "ngân hàng/ví")
                    + " ACTIVE cho cửa hàng, hãy thiết lập MoneyAccount trước khi xác nhận");
        if (candidates.size() > 1)
            throw new IllegalStateException("MONEY_ACCOUNT_AMBIGUOUS: cửa hàng có nhiều quỹ, hãy chọn moneyAccountId");
        return candidates.get(0).getId();
    }

    /** Tiền POS vào sổ quỹ, idempotent theo đơn; chưa CONFIRMED thì không chốt PAID. */
    private void confirmPosMoneyMovement(String orderId, String merchantId, String storeId,
            BigDecimal amount, String method, UUID requested, String actorMembershipId) {
        UUID accountId = resolvePosMoneyAccount(merchantId, storeId, method, requested);
        var result = moneyMovements.confirm(merchantId, actorMembershipId,
                new com.posadvance.platform.finance.api.MoneyMovementApi.ConfirmCommand(
                        accountId,
                        com.posadvance.platform.finance.api.MoneyMovementApi.Direction.IN,
                        amount, "VND",
                        com.posadvance.platform.finance.api.MoneyMovementApi.SourceType.MANUAL,
                        "POS_SALE:" + orderId, orderId, null,
                        "Thu tiền POS đơn " + orderId));
        if (!"CONFIRMED".equals(result.status()))
            throw new IllegalStateException("POS_MONEY_MOVEMENT_NOT_CONFIRMED: " + result.status());
    }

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
        recordDirectPaymentTransaction(orderId, merchantId, storeId, amount, paymentMethod, null, null);
    }

    @Override
    @Transactional
    public void recordDirectPaymentTransaction(String orderId, String merchantId, String storeId,
            BigDecimal amount, String paymentMethod, UUID moneyAccountId, String actorMembershipId) {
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
                    // Retry vẫn bảo đảm tiền đã vào quỹ (confirm idempotent theo đơn).
                    confirmPosMoneyMovement(orderId, merchantId, storeId, amount, method,
                            moneyAccountId, actorMembershipId);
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

        // Tiền vào MoneyAccount cùng transaction: lỗi quỹ rollback cả PaymentTransaction/PAID.
        confirmPosMoneyMovement(orderId, merchantId, storeId, amount, method,
                moneyAccountId, actorMembershipId);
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
