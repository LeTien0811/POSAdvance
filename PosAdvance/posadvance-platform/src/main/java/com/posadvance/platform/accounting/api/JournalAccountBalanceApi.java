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

    /** Tài khoản VAT đầu ra theo mapping ghi sổ đã APPROVED tại ngày tra cứu. */
    record VatOutputAccount(String accountCode, String policyVersion) {}

    /**
     * Tài khoản VAT đầu ra hiệu lực tại {@code asOf} theo mapping versioned
     * (DEC-ACC-03) do Accounting sở hữu; chưa cấu hình mapping APPROVED thì
     * trả mapping giới hạn hiện tại và policyVersion null. Caller đối soát
     * thuế dùng mã này thay vì cố định 33311.
     */
    VatOutputAccount vatOutputAccount(String merchantId, LocalDate asOf);
}
