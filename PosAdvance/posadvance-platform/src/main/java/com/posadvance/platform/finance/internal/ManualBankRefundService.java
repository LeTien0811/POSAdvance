package com.posadvance.platform.finance.internal;

import com.posadvance.platform.finance.api.ManualBankRefundApi;
import com.posadvance.platform.finance.api.MoneyMovementApi;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

/**
 * Ghi nhận hoàn tiền chuyển khoản thủ công: kiểm tra quỹ ngân hàng/ví thuộc
 * đúng Merchant/Store, đang ACTIVE, VND; tiền ra sổ quỹ một lần theo
 * ReturnCase (sourceKey RETURN_REFUND:{caseId}) nên replay không nhân đôi.
 * Không có lời gọi provider nào ở đây — bằng chứng là mã giao dịch bên
 * ngoài do nhân viên cung cấp, lưu trên ReturnCase phía Order.
 */
@Service
public class ManualBankRefundService implements ManualBankRefundApi {
    private final com.posadvance.platform.finance.internal.money.MoneyAccountRepository moneyAccounts;
    private final MoneyMovementApi moneyMovements;

    public ManualBankRefundService(
            com.posadvance.platform.finance.internal.money.MoneyAccountRepository moneyAccounts,
            MoneyMovementApi moneyMovements) {
        this.moneyAccounts = moneyAccounts;
        this.moneyMovements = moneyMovements;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Result settle(Command command) {
        if (command == null || command.moneyAccountId() == null
                || command.amount() == null || command.amount().signum() <= 0
                || command.externalReference() == null || command.externalReference().isBlank())
            throw new IllegalArgumentException("MANUAL_BANK_REFUND_EVIDENCE_REQUIRED");
        var account = moneyAccounts.findById(command.moneyAccountId())
                .filter(a -> command.merchantId() != null && command.merchantId().equals(a.getMerchantId()))
                .orElseThrow(() -> new IllegalArgumentException("MONEY_ACCOUNT_NOT_FOUND_IN_SCOPE"));
        if (account.getStoreId() != null && !account.getStoreId().equals(command.storeId()))
            throw new IllegalArgumentException("MONEY_ACCOUNT_STORE_MISMATCH");
        if (!"ACTIVE".equals(account.getStatus()) || !"VND".equals(account.getCurrency())
                || !("BANK".equals(account.getAccountType()) || "E_WALLET".equals(account.getAccountType())))
            throw new IllegalArgumentException("MONEY_ACCOUNT_NOT_ELIGIBLE_FOR_BANK_REFUND");
        var movement = moneyMovements.confirm(command.merchantId(), command.performedByMembershipId(),
                new MoneyMovementApi.ConfirmCommand(
                        account.getId(), MoneyMovementApi.Direction.OUT,
                        command.amount(), "VND", MoneyMovementApi.SourceType.MANUAL,
                        "RETURN_REFUND:" + command.returnCaseId(), command.orderId(), null,
                        "Hoàn tiền chuyển khoản thủ công, mã giao dịch " + command.externalReference().trim()));
        if (!"CONFIRMED".equals(movement.status()))
            throw new IllegalStateException("MANUAL_BANK_REFUND_NOT_CONFIRMED:" + movement.status());
        return new Result("SETTLED", account.getId(), command.amount(),
                command.externalReference().trim(), Instant.now());
    }
}
