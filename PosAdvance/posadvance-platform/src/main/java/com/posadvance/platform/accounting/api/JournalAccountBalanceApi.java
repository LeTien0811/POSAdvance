package com.posadvance.platform.accounting.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;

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

    /**
     * Mọi tài khoản VAT đầu ra thực sự hiệu lực tại ít nhất một thời điểm
     * trong khoảng nửa mở [from, toExclusive), theo thứ tự thời gian hiệu
     * lực. Accounting liệt kê mọi mapping APPROVED/RETIRED chồng lấn khoảng
     * (kể cả mapping chỉ hiệu lực ở giữa kỳ, không chỉ đầu/cuối kỳ), chia
     * khoảng tại mọi mốc effective_from/effective_to và chọn mapping thắng
     * từng đoạn theo cùng thứ tự resolve khi ghi sổ; đoạn không có mapping
     * APPROVED nào bao phủ dùng mapping giới hạn mặc định. Kết quả phân
     * biệt theo (accountCode, policyVersion), không lặp.
     */
    List<VatOutputAccount> vatOutputAccountsEffective(String merchantId,
                                                      LocalDate from, LocalDate toExclusive);

    /**
     * Phát sinh Có ròng gộp của nhiều tài khoản trong [from, toExclusive)
     * bằng một truy vấn duy nhất: journalEntryCount là
     * COUNT(DISTINCT journal entry) trên toàn bộ tập tài khoản, nên một
     * bút toán có dòng trên nhiều tài khoản VAT (ví dụ kỳ đổi mapping)
     * chỉ đếm một lần, không cộng dồn số đếm từng tài khoản.
     * Tập rỗng trả 0/0, không suy diễn thuế bằng 0.
     */
    AccountMovement netCreditForAccounts(String merchantId,
                                         Collection<String> accountCodes,
                                         LocalDate from, LocalDate toExclusive);
}
