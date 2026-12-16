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
}
