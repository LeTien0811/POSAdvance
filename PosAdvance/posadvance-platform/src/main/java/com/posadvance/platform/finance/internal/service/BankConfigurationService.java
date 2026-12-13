package com.posadvance.platform.finance.internal.service;

import com.posadvance.platform.finance.internal.entity.MerchantBankAccount;
import com.posadvance.platform.finance.internal.enums.PayosStatus;
import com.posadvance.platform.finance.internal.repository.MerchantBankAccountRepository;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.security.RequirePermission;
import com.posadvance.platform.finance.api.FinancePermissions;
import org.springframework.http.HttpStatus;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Slf4j
public class BankConfigurationService {

    private final MerchantBankAccountRepository repository;

    @Transactional
    @com.posadvance.platform.common.security.RequirePermission(action = com.posadvance.platform.finance.api.FinancePermissions.PAYMENT_CONFIGURATION, resourceType = "FINANCE", storeIdParam = "storeID")
    public MerchantBankAccount configureBank(String storeID, String bankCode, String bankAccountNumber,
                                             String bankAccountName) {
        log.info("Configuring bank account for store: {}", storeID);

        MerchantBankAccount account = repository.findByStoreId(storeID)
                .orElse(MerchantBankAccount.builder().storeId(storeID).build());

        if (PayosStatus.VERIFIED.equals(account.getPayosStatus())) {
            throw new RuntimeException("Tài khoản ngân hàng của cửa hàng này đã được xác thực, không thể ghi đè!");
        }

        if (PayosStatus.PENDING_VERIFICATION.equals(account.getPayosStatus())) {
            throw new RuntimeException(
                    "Tài khoản ngân hàng của cửa hàng này đang trong quá trình xác thực, Vui lòng chờ đợi!");
        }

        account.setBankCode(bankCode);
        account.setBankAccountNumber(bankAccountNumber);
        account.setBankAccountName(bankAccountName);
        account.setPayosStatus(PayosStatus.PENDING_VERIFICATION);
        return repository.save(account);
    }

    @Transactional
    @RequirePermission(action = FinancePermissions.PAYMENT_CONFIGURATION, resourceType = "FINANCE", storeIdParam = "storeID")
    public MerchantBankAccount configurePayos(String storeID, String payosClientId, String payosApiKey,
                                             String payosChecksumKey) {
        log.info("Configuring PayOS credentials by Admin for store: {}", storeID);

        MerchantBankAccount account = repository.findByStoreId(storeID)
                .orElse(MerchantBankAccount.builder().storeId(storeID).build());

        boolean supplied = payosClientId != null || payosApiKey != null || payosChecksumKey != null;
        if (supplied && java.util.stream.Stream.of(payosClientId, payosApiKey, payosChecksumKey)
                .anyMatch(value -> value == null || value.isBlank())) {
            throw new BusinessException("Provide all three nonblank PayOS credential fields", HttpStatus.BAD_REQUEST);
        }
        account.setPayosClientId(payosClientId);
        account.setPayosApiKey(payosApiKey);
        account.setPayosChecksumKey(payosChecksumKey);
        // Configuration is not proof of provider verification. A nonexistent payment
        // lookup (or any provider error) cannot validate all three credentials.
        // Persist pending configuration only; no network call under this transaction.
        account.setPayosStatus(supplied ? PayosStatus.PENDING_VERIFICATION : PayosStatus.UNLINKED);

        return repository.save(account);
    }

    @RequirePermission(action = FinancePermissions.PAYMENT_CONFIGURATION, resourceType = "FINANCE", storeIdParam = "storeID")
    public MerchantBankAccount getBankConfig(String storeID) {
        return repository.findByStoreId(storeID)
                .orElseThrow(() -> new BusinessException("Bank configuration not found for store: " + storeID, HttpStatus.NOT_FOUND));
    }
}
