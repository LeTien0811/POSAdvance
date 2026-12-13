package com.posadvance.platform.accounting.internal.service;

import com.posadvance.platform.accounting.internal.entity.Account;
import com.posadvance.platform.accounting.internal.entity.ChartOfAccounts;
import com.posadvance.platform.accounting.internal.enums.AccountingRegime;
import com.posadvance.platform.accounting.internal.exception.AccountNotPostableException;
import com.posadvance.platform.accounting.internal.exception.CrossTenantAccessException;
import com.posadvance.platform.accounting.internal.repository.AccountRepository;
import com.posadvance.platform.accounting.internal.repository.ChartOfAccountsRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class ChartOfAccountsService {

    private final ChartOfAccountsRepository chartOfAccountsRepository;
    private final AccountRepository accountRepository;

    /**
     * Khởi tạo hệ thống tài khoản riêng cho một Merchant từ mẫu chuẩn Thông tư 99/2025/TT-BTC.
     */
    @Transactional
    public ChartOfAccounts initializeMerchantChartOfAccounts(String merchantId) {
        log.info("Khởi tạo Chart of Accounts cho merchant: {}", merchantId);
        Optional<ChartOfAccounts> existing = chartOfAccountsRepository.findByMerchantId(merchantId);
        if (existing.isPresent()) {
            return existing.get();
        }

        ChartOfAccounts template = chartOfAccountsRepository.findBySystemStandardTrue()
                .orElseThrow(() -> new IllegalStateException("Hệ thống chưa nạp Chart of Accounts chuẩn Thông tư 99"));

        ChartOfAccounts merchantCoa = new ChartOfAccounts(
                merchantId,
                "COA-" + merchantId,
                "Hệ thống Tài khoản TT99 - Merchant " + merchantId,
                AccountingRegime.CIRCULAR_99,
                false
        );
        merchantCoa = chartOfAccountsRepository.save(merchantCoa);

        List<Account> standardAccounts = accountRepository.findAllByChartOfAccountsId(template.getId());
        for (Account std : standardAccounts) {
            Account tenantAcc = new Account(
                    merchantCoa.getId(),
                    merchantId,
                    std.getCode(),
                    std.getName(),
                    std.getCategory(),
                    std.getNature(),
                    std.getParentCode(),
                    std.getAccountLevel(),
                    std.isPostable()
            );
            accountRepository.save(tenantAcc);
        }

        log.info("Đã nhân bản {} tài khoản chuẩn TT99 cho merchant {}", standardAccounts.size(), merchantId);
        return merchantCoa;
    }

    /**
     * Tìm tài khoản theo ID và kiểm tra bảo vệ Tenant Isolation tuyệt đối.
     */
    @Transactional(readOnly = true)
    public Account getAccountAndVerifyTenant(String merchantId, UUID accountId) {
        Account account = accountRepository.findById(accountId)
                .orElseThrow(() -> new IllegalArgumentException("Account not found with ID: " + accountId));

        if (account.getMerchantId() != null && !account.getMerchantId().equals(merchantId)) {
            throw new CrossTenantAccessException("ACCOUNT", merchantId, account.getMerchantId());
        }

        return account;
    }

    /**
     * Tìm tài khoản theo Mã code cho Merchant (ưu tiên tài khoản của merchant, fallback template nếu chưa clone).
     */
    @Transactional(readOnly = true)
    public Account findAccountByCode(String merchantId, String code) {
        Optional<Account> tenantAcc = accountRepository.findByMerchantIdAndCode(merchantId, code);
        if (tenantAcc.isPresent()) {
            return tenantAcc.get();
        }

        // Fallback: Tìm trong template chuẩn hệ thống
        ChartOfAccounts template = chartOfAccountsRepository.findBySystemStandardTrue()
                .orElseThrow(() -> new IllegalStateException("Template chuẩn TT99 chưa tồn tại"));
        return accountRepository.findByChartOfAccountsIdAndCode(template.getId(), code)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy tài khoản với mã: " + code));
    }

    /**
     * Kiểm tra tính chất có được ghi sổ hay không (chỉ tài khoản lá postable mới được phép).
     */
    public void validatePostable(Account account) {
        if (!account.isPostable()) {
            throw new AccountNotPostableException(account.getCode(), "Tài khoản mẹ hoặc tài khoản tổng hợp không cho phép hạch toán trực tiếp");
        }
        if (!account.isActive()) {
            throw new AccountNotPostableException(account.getCode(), "Tài khoản đang bị tạm ngưng hoạt động");
        }
    }
}
