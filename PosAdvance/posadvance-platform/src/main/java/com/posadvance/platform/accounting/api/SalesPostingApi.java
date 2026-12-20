package com.posadvance.platform.accounting.api;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Hợp đồng ghi sổ bán hàng: Order gọi sau khi thanh toán được xác nhận. */
public interface SalesPostingApi {
    /**
     * Ghi bút toán doanh thu + VAT đầu ra + tiền thu cho một đơn đã thanh toán.
     * Chỉ tạo nghĩa vụ ghi sổ khi ACCOUNTING đang hiệu lực với Merchant;
     * chưa kích hoạt thì không tạo nghĩa vụ, không ghi sổ (DEC-ACC-02).
     * recognitionDate là ngày ghi nhận gốc (tax point của đơn), giữ nguyên
     * khi thử lại, không thay bằng ngày chạy retry.
     */
    void postPaidSale(String merchantId, String storeId, String orderId,
                      BigDecimal totalAmount, BigDecimal taxableBase, BigDecimal vatAmount,
                      boolean cashPayment, String actorId, LocalDate recognitionDate);

    /** DEC-AUTH-11: thử lại nghĩa vụ theo id, chỉ từ snapshot đã persist;
     *  trả trạng thái sau retry (POSTED/FAILED), null nếu không thuộc Merchant. */
    /** COGS snapshot bất biến từ order item; null = chưa đủ bằng chứng giá vốn, không suy diễn 0. */
    default void postPaidSale(String merchantId, String storeId, String orderId,
                      BigDecimal totalAmount, BigDecimal taxableBase, BigDecimal vatAmount,
                      boolean cashPayment, String actorId, LocalDate recognitionDate,
                      BigDecimal cogsAmount) {
        postPaidSale(merchantId, storeId, orderId, totalAmount, taxableBase, vatAmount,
                cashPayment, actorId, recognitionDate);
    }

    /**
     * FIN-07/ACC-05 bán ghi nợ: doanh thu ghi nhận khi bán, Nợ 131 phải thu
     * khách hàng (không Nợ 1111/1121 vì chưa thu tiền), Có doanh thu + VAT.
     * Cùng nghĩa vụ bền vững DEC-ACC-02, event key SALE:{orderId}:PRIMARY.
     */
    default void postReceivableSale(String merchantId, String storeId, String orderId,
                      BigDecimal totalAmount, BigDecimal taxableBase, BigDecimal vatAmount,
                      String actorId, LocalDate recognitionDate,
                      BigDecimal cogsAmount, String customerId) {
        throw new UnsupportedOperationException("RECEIVABLE_POSTING_NOT_IMPLEMENTED");
    }

    /**
     * FIN-07 khách trả nợ (từng phần): Nợ 1111/1121 theo tài khoản tiền nhận,
     * Có 131. Không ghi lại doanh thu/VAT. Idempotent theo idempotencyKey của
     * bút toán trả nợ, event key DEBT_REPAY:{key}.
     */
    default void postDebtRepayment(String merchantId, String customerId,
                      BigDecimal amount, boolean cashPayment, String actorId,
                      LocalDate recognitionDate, String idempotencyKey) {
        throw new UnsupportedOperationException("DEBT_REPAYMENT_POSTING_NOT_IMPLEMENTED");
    }

    /**
     * BCR-02 thu nợ theo MỘT allocation tới khoản nợ gốc cụ thể: truy vết
     * chargeEntryId trong event key, giữ tài khoản phải thu/policy gốc của
     * đơn bán ghi nợ (orderId) thay vì mapping tại ngày thu. Không ghi lại
     * doanh thu/VAT. orderId null = ghi nợ thủ công, dùng mapping hiện hành.
     */
    default void postDebtRepaymentForObligation(String merchantId, String customerId,
                      String orderId, String chargeEntryId,
                      BigDecimal amount, boolean cashPayment, String actorId,
                      LocalDate recognitionDate, String idempotencyKey) {
        postDebtRepayment(merchantId, customerId, amount, cashPayment, actorId,
                recognitionDate, idempotencyKey);
    }

    /** BCR-03 ghi nhận trả hàng khi duyệt: Dr giảm trừ doanh thu + Dr VAT
     *  snapshot dòng / Cr phải trả hoàn tiền (clearing cấu hình mapping).
     *  cogsReversal chỉ RESTOCK đã nhận thực tế; null/0 = không hoàn COGS. */
    default void postSalesReturnRecognition(String merchantId, String storeId, String returnCaseId,
                      String orderId, BigDecimal approvedAmount, BigDecimal vatAmount,
                      BigDecimal cogsReversal, String actorId, LocalDate recognitionDate) {
        throw new UnsupportedOperationException("RETURN_POSTING_NOT_IMPLEMENTED");
    }
    /** BCR-03 quyết toán khi chi thật: Dr clearing / Cr tiền đúng kênh đã xác minh. */
    default void postSalesReturnSettlement(String merchantId, String storeId, String returnCaseId,
                      BigDecimal amount, boolean cashPayment, String actorId, LocalDate recognitionDate) {
        throw new UnsupportedOperationException("RETURN_POSTING_NOT_IMPLEMENTED");
    }

    /**
     * 6A-5b quyet toan hoan tien ket hop: phan tien mat va phan chuyen khoan
     * phai ghi so tach kenh, khong ghi toan bo vao mot kenh. Mac dinh chi xu
     * ly duoc mot kenh; ca hai kenh cung co tien can Accounting ghi de,
     * chua ghi de thi fail-closed.
     */
    default void postSalesReturnSettlementSplit(String merchantId, String storeId, String returnCaseId,
                      BigDecimal cashAmount, BigDecimal transferAmount, String actorId,
                      LocalDate recognitionDate) {
        boolean cash = cashAmount != null && cashAmount.signum() > 0;
        boolean transfer = transferAmount != null && transferAmount.signum() > 0;
        if (cash && transfer)
            throw new UnsupportedOperationException("SPLIT_RETURN_SETTLEMENT_NOT_IMPLEMENTED");
        if (cash) postSalesReturnSettlement(merchantId, storeId, returnCaseId, cashAmount, true, actorId, recognitionDate);
        else if (transfer) postSalesReturnSettlement(merchantId, storeId, returnCaseId, transferAmount, false, actorId, recognitionDate);
    }

    /** BCR-03 COGS theo sự kiện thực nhận RESTOCK (inspect), không chờ duyệt hoàn tiền:
     *  Dr tồn kho / Cr giá vốn, idempotent RETURN:{case}:COGS:{item}. */
    default void postSalesReturnCogsReversal(String merchantId, String storeId, String returnCaseId,
                      String returnItemId, String orderId, BigDecimal cogsAmount,
                      String actorId, LocalDate recognitionDate) {
        throw new UnsupportedOperationException("RETURN_POSTING_NOT_IMPLEMENTED");
    }
    /** BCR-03 đơn ghi nợ: quyết toán clearing bằng giảm phải thu, không chi tiền mặt. */
    default void postSalesReturnDebtSettlement(String merchantId, String storeId, String returnCaseId,
                      BigDecimal amount, String actorId, LocalDate recognitionDate) {
        throw new UnsupportedOperationException("RETURN_POSTING_NOT_IMPLEMENTED");
    }

    /**
     * 6A-4b ban thanh toan ket hop: phan da thu (tien mat/chuyen khoan)
     * va phan ghi no phai ghi so tach bach, khong ghi toan bo vao mot kenh.
     * Mac dinh chi xu ly duoc don mot kenh; don ket hop that can module
     * Accounting ghi de phuong thuc nay, chua ghi de thi fail-closed de
     * khong ghi sai phai thu/tien.
     */
    default void postSplitSale(String merchantId, String storeId, String orderId,
                      BigDecimal totalAmount, BigDecimal taxableBase, BigDecimal vatAmount,
                      BigDecimal cashAmount, BigDecimal transferAmount, BigDecimal debtAmount,
                      String actorId, LocalDate recognitionDate,
                      BigDecimal cogsAmount, String customerId) {
        boolean paid = (cashAmount != null && cashAmount.signum() > 0)
                || (transferAmount != null && transferAmount.signum() > 0);
        boolean debt = debtAmount != null && debtAmount.signum() > 0;
        if (paid && debt)
            throw new UnsupportedOperationException("SPLIT_SALE_POSTING_NOT_IMPLEMENTED");
        if (debt) {
            postReceivableSale(merchantId, storeId, orderId, totalAmount, taxableBase,
                    vatAmount, actorId, recognitionDate, cogsAmount, customerId);
        } else if (paid) {
            postPaidSale(merchantId, storeId, orderId, totalAmount, taxableBase, vatAmount,
                    cashAmount != null && cashAmount.signum() > 0
                            && (transferAmount == null || transferAmount.signum() == 0),
                    actorId, recognitionDate, cogsAmount);
        }
    }

    String retryObligation(String merchantId, java.util.UUID obligationId, String actorId);
}
