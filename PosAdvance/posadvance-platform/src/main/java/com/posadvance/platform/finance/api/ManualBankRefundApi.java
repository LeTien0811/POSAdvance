package com.posadvance.platform.finance.api;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Quyết toán hoàn tiền chuyển khoản THỦ CÔNG cho đơn thanh toán bank/PayOS.
 * Hệ thống KHÔNG gọi API nhà cung cấp và không giả lập provider refund:
 * nhân viên chuyển tiền ngoài hệ thống (app ngân hàng / cổng thanh toán),
 * sau đó ghi nhận tại đây kèm mã giao dịch bên ngoài làm bằng chứng.
 * Tiền ra khỏi MoneyAccount BANK/E_WALLET qua sổ quỹ, idempotent theo
 * ReturnCase. Caller giữ khóa Order -> ReturnCase cùng transaction.
 */
public interface ManualBankRefundApi {
    record Command(UUID returnCaseId, String orderId, String merchantId, String storeId,
                   UUID moneyAccountId, BigDecimal amount, String externalReference,
                   String performedByMembershipId) { }
    record Result(String outcome, UUID moneyAccountId, BigDecimal amount,
                  String externalReference, Instant confirmedAt) { }
    Result settle(Command command);
}
