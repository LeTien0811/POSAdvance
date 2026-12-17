package com.posadvance.platform.order.api;

import java.util.List;
import java.util.UUID;

/**
 * FIN-07 contract do Order sở hữu: đóng đơn bán ghi nợ khi phần nợ của đơn
 * đã được trả đủ. Finance phân bổ trả nợ thủ công (BCR-02) rồi gọi contract này;
 * Finance không cập nhật bảng đơn trực tiếp.
 */
public interface DebtOrderCloseApi {
    /**
     * Chuyển các đơn DEBT đang AWAITING_PAYMENT của đúng Merchant+khách sang
     * PAID. Idempotent: đơn đã PAID bỏ qua; đơn không phải DEBT/khác
     * Merchant/khác khách/trạng thái khác bỏ qua, không ném lỗi.
     * KHÔNG ghi sổ doanh thu tại đây: doanh thu đã ghi Nợ 131 lúc bán ghi nợ,
     * trả nợ ghi Nợ tiền/Có 131 riêng; ghi lại sẽ nhân đôi doanh thu.
     * Trả danh sách orderId thực sự vừa đóng trong lần gọi này.
     */
    List<UUID> closeFullyRepaidDebtOrders(String merchantId, String customerId, List<UUID> orderIds);
}
