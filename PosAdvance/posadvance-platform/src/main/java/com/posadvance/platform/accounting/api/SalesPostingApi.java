package com.posadvance.platform.accounting.api;

import java.math.BigDecimal;

/** Hợp đồng ghi sổ bán hàng: Order gọi sau khi thanh toán được xác nhận. */
public interface SalesPostingApi {
    /**
     * Ghi bút toán doanh thu + VAT đầu ra + tiền thu cho một đơn đã thanh toán.
     * Idempotent theo orderId; bỏ qua (không ném lỗi) khi Merchant chưa thiết lập
     * Chart of Accounts để không chặn nghiệp vụ bán hàng khi ACCOUNTING chưa kích hoạt.
     */
    void postPaidSale(String merchantId, String storeId, String orderId,
                      BigDecimal totalAmount, BigDecimal taxableBase, BigDecimal vatAmount,
                      boolean cashPayment, String actorId);
}
