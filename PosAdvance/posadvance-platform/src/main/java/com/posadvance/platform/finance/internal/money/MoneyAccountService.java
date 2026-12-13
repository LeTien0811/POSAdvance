package com.posadvance.platform.finance.internal.money;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.finance.api.MoneyMovementApi.AccountType;
import java.math.BigDecimal;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Quản lý MoneyAccount theo Merchant/Store scope; số dư khởi tạo 0 và chỉ đổi qua movement. */
@Service
public class MoneyAccountService {
    private final MoneyAccountRepository accounts;
    public MoneyAccountService(MoneyAccountRepository accounts) { this.accounts = accounts; }

    @Transactional
    public MoneyAccount create(String merchantId, String storeId, AccountType type, String name,
                               String currency, String provider, String providerAccountRef) {
        if (merchantId == null || merchantId.isBlank() || type == null || name == null || name.isBlank()
                || currency == null || currency.isBlank()) {
            throw new BusinessException("MONEY_ACCOUNT_INVALID", HttpStatus.BAD_REQUEST);
        }
        MoneyAccount account = new MoneyAccount();
        account.setMerchantId(merchantId);
        account.setStoreId(storeId);
        account.setAccountType(type.name());
        account.setName(name.trim());
        account.setCurrency(currency.trim().toUpperCase());
        account.setProvider(provider);
        account.setProviderAccountRef(providerAccountRef);
        account.setStatus("ACTIVE");
        account.setBalance(BigDecimal.ZERO);
        return accounts.save(account);
    }

    @Transactional(readOnly = true)
    public List<MoneyAccount> list(String merchantId) {
        return accounts.findByMerchantIdOrderByNameAsc(merchantId);
    }
}
