package com.posadvance.platform.finance.api;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Contract xác nhận biến động tiền thực tế (DEC-11). Manual cashbook, Casso và
 * provider khác dùng CÙNG một confirm service: khóa tài khoản, unique bền vững
 * theo nguồn và idempotent — callback lặp/concurrent chỉ tạo một movement.
 */
public interface MoneyMovementApi {
    enum AccountType { CASH, BANK, E_WALLET, OTHER }
    enum Direction { IN, OUT }
    enum SourceType { MANUAL, CASSO, PAYOS, TRANSFER, FEE, SETTLEMENT, REFUND }

    /** Lệnh xác nhận một biến động tiền đã thực sự xảy ra. */
    record ConfirmCommand(UUID accountId, Direction direction, BigDecimal amount, String currency,
                          SourceType sourceType, String sourceKey, String reference,
                          UUID obligationId, String note) { }

    /** Kết quả: movementId ổn định khi retry; allocated là phần phân bổ vào obligation. */
    record ConfirmResult(UUID movementId, String status, BigDecimal allocatedAmount,
                         BigDecimal excessAmount, boolean duplicate) { }

    ConfirmResult confirm(String merchantId, String actorMembershipId, ConfirmCommand command);
}
