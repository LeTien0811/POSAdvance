package com.posadvance.platform.accounting.api;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Hợp đồng đọc số phát sinh tài khoản kế toán do Accounting sở hữu.
 * Module khác (Order/Tax) chỉ gọi qua hợp đồng này, không truy cập trực
 * tiếp bảng accounting_schema.* (ranh giới module, REVIEW-21/22).
 */
public interface JournalAccountBalanceApi {

    /** Phát sinh Có ròng của một tài khoản trong khoảng ngày nửa mở [from, toExclusive). */
    record AccountMovement(BigDecimal netCredit, long journalEntryCount) {}

    /**
     * Phát sinh Có ròng (credit - debit) của tài khoản {@code accountCode}
     * thuộc Merchant, chỉ bút toán POSTED có entry_date trong [from, toExclusive).
     * Merchant phải lấy từ WorkingContext phía caller đã xác thực; kết quả
     * không suy diễn việc vắng bút toán là số thuế bằng 0.
     */
    AccountMovement netCredit(String merchantId, String accountCode,
                              LocalDate from, LocalDate toExclusive);
}
