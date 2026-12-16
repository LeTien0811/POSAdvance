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

    String retryObligation(String merchantId, java.util.UUID obligationId, String actorId);
}
