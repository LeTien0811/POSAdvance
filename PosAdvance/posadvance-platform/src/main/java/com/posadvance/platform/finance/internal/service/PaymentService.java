package com.posadvance.platform.finance.internal.service;

import com.posadvance.platform.finance.internal.entity.MerchantBankAccount;
import com.posadvance.platform.finance.internal.entity.PaymentTransaction;
import com.posadvance.platform.finance.internal.enums.PayosStatus;
import com.posadvance.platform.finance.internal.exception.PaymentForbiddenException;
import com.posadvance.platform.finance.internal.repository.MerchantBankAccountRepository;
import com.posadvance.platform.finance.internal.repository.PaymentTransactionRepository;
import com.posadvance.platform.finance.internal.repository.PaymentTransactionSpecifications;

import com.posadvance.platform.finance.api.OfflinePaymentReference;
import com.posadvance.platform.finance.api.query.PaymentOrderLookup;
import org.springframework.beans.factory.annotation.Autowired;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.payos.PayOS;
import vn.payos.model.v2.paymentRequests.CreatePaymentLinkRequest;
import vn.payos.model.v2.paymentRequests.CreatePaymentLinkResponse;
import vn.payos.model.v2.paymentRequests.PaymentLinkItem;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.util.List;
import java.util.Random;

@Service
@Slf4j
public class PaymentService {

    private final MerchantBankAccountRepository bankAccountRepository;
    private final PaymentTransactionRepository transactionRepository;

    private final PaymentOrderLookup orderLookup;
    @Autowired
    public PaymentService(MerchantBankAccountRepository banks,PaymentTransactionRepository payments,PaymentOrderLookup lookup) {
        this.bankAccountRepository=banks;this.transactionRepository=payments;this.orderLookup=lookup;
    }
    public PaymentService(MerchantBankAccountRepository banks,PaymentTransactionRepository payments) {this(banks,payments,null);}

    @Transactional(readOnly = true)
    public Page<PaymentTransaction> getTransactions(List<String> authorizedStoreIds, String status,
            String paymentMethod, Timestamp startDate, Timestamp endDate, String search, int page, int size) {
        PageRequest pageable = PageRequest.of(page, size, Sort.by(
                Sort.Order.desc("createdAt"),
                Sort.Order.desc("id")));
        return transactionRepository.findAll(
                PaymentTransactionSpecifications.search(
                        authorizedStoreIds,
                        status,
                        paymentMethod,
                        startDate,
                        endDate,
                        search),
                pageable);
    }

    @Transactional
    public String generateQrCode(String storeID, String orderId, BigDecimal amount) {
        log.info("Generating QR code for store: {}, order: {}, amount: {}", storeID, orderId, amount);

        // All payment writers acquire Order first; never allow provider exposure for offline provenance.
        if(orderLookup==null)throw new PaymentForbiddenException("Payment coordination unavailable");
        var target=orderLookup.lockForPayment(orderId,storeID)
                .filter(o -> orderId.equals(o.orderId()) && storeID.equals(o.storeId()))
                .orElseThrow(()->new PaymentForbiddenException("Payment Order scope is invalid"));
        if(OfflinePaymentReference.matches(orderId,target.paymentReference())
                || !java.util.Set.of("TRANSFER","CARD","BANK_TRANSFER").contains(target.paymentMethod()==null?"":target.paymentMethod())
                || !java.util.Set.of("PENDING","AWAITING_PAYMENT","PENDING_PAYMENT").contains(target.status())
                || amount==null || target.totalAmount()==null || amount.compareTo(target.totalAmount())!=0)
            throw new PaymentForbiddenException("Order is not eligible for provider initialization");

        MerchantBankAccount bankAccount = bankAccountRepository.findByStoreId(storeID)
                .orElseThrow(() -> new PaymentForbiddenException(
                        "Chưa cấu hình tài khoản nhận tiền PayOS cho cửa hàng: " + storeID));

        if (bankAccount.getPayosStatus() != PayosStatus.VERIFIED) {
            throw new PaymentForbiddenException("Tài khoản nhận tiền PayOS chưa được xác thực");
        }

        String clientId = bankAccount.getPayosClientId() != null ? bankAccount.getPayosClientId().trim() : "";
        String apiKey = bankAccount.getPayosApiKey() != null ? bankAccount.getPayosApiKey().trim() : "";
        String checksumKey = bankAccount.getPayosChecksumKey() != null ? bankAccount.getPayosChecksumKey().trim() : "";

        // Fail-closed: thông tin PayOS trống hoặc mang dấu hiệu test/mock không
        // được tạo link thanh toán giả trên đường production. Kiểm tra trước
        // khi ghi giao dịch để không để lại bản ghi PENDING mồ côi.
        if (clientId.isBlank() || apiKey.isBlank() || checksumKey.isBlank()
                || clientId.startsWith("test-") || "mock".equalsIgnoreCase(clientId)) {
            throw new PaymentForbiddenException(
                    "Thông tin kết nối PayOS của cửa hàng chưa hợp lệ cho thanh toán thật");
        }

        long payosOrderCode = System.currentTimeMillis() / 1000 + (new Random().nextInt(1000));

        PaymentTransaction transaction = PaymentTransaction.builder()
                .storeId(storeID)
                .orderId(orderId)
                .payosOrderCode(payosOrderCode)
                .amount(amount)
                .paymentMethod("PAYOS_QR")
                .status("PENDING")
                .build();
        transactionRepository.save(transaction);

        PayOS payOS = new PayOS(clientId, apiKey, checksumKey);

        PaymentLinkItem item = PaymentLinkItem.builder()
                .name("Order " + orderId)
                .price(amount.longValue())
                .quantity(1)
                .build();

        CreatePaymentLinkRequest paymentData = CreatePaymentLinkRequest.builder()
                .orderCode(payosOrderCode)
                .amount(amount.longValue())
                .description("Thanh toan don hang " + orderId)
                .returnUrl("http://localhost:4200/dashboard/orders/create")
                .cancelUrl("http://localhost:4200/dashboard/orders/cancel")
                .item(item)
                .build();

        try {
            CreatePaymentLinkResponse data = payOS.paymentRequests().create(paymentData);
            return data.getCheckoutUrl();
        } catch (Exception e) {
            log.error("Failed to generate PayOS QR Code for order: {}", orderId, e);
            throw new RuntimeException("Payment generation failed: " + e.getMessage(), e);
        }
    }
}
