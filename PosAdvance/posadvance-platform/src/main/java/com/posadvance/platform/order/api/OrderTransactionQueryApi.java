package com.posadvance.platform.order.api;

import java.util.Collection;
import java.util.Set;
import java.util.UUID;

/**
 * Contract phát sinh giao dịch bán hàng (Đợt 3B Commit 2a, mục 5.3 kế
 * hoạch) do module order xuất cho Product/UOM: EXISTS/COUNT có index
 * trên order_items/orders của chính module, Product không query chéo
 * order_schema.
 *
 * <p>Dòng lịch sử cũ chưa lưu selling_unit (null/rỗng) thì
 * {@link #hasAnyTransactionForProductUom} fallback product-level:
 * coi như mọi dòng quy đổi của Product đã phát sinh (fail-closed).
 * Dòng mới khớp đúng selling_unit không phân biệt hoa thường.</p>
 */
public interface OrderTransactionQueryApi {

    /** Đã có dòng đơn hàng của Product thuộc Merchant. */
    boolean hasAnyTransactionForProduct(String merchantId, String productId);

    /** Đúng đơn vị bán, hoặc fallback product-level với dòng cũ thiếu selling_unit. */
    boolean hasAnyTransactionForProductUom(String merchantId, String productId, String uomCode);

    /** Số dòng đơn hàng của Product thuộc Merchant (breakdown phụ thuộc). */
    long countOrderItemsForProduct(String merchantId, String productId);

    /** Số dòng service task gắn Product thuộc Merchant. */
    long countServiceTasksForProduct(String merchantId, String productId);

    /**
     * Số dòng đơn hàng dùng một mã đơn vị (base_unit hoặc selling_unit):
     * merchantId null = toàn hệ thống cho dependency đơn vị SYSTEM
     * (chỉ số tổng hợp, không lộ tenant); có merchantId thì lọc đúng
     * Merchant cho đơn vị riêng (đóng giới hạn orderItemCount=0 của
     * Đợt 3A). code rỗng trả 0.
     */
    long countOrderItemsByUnitCode(String merchantId, String unitCode);

    /**
     * Tập unit_conversion_id đã được dòng đơn hàng tham chiếu, một
     * query theo lô; input rỗng/null trả Set.of() không SQL IN ().
     */
    Set<UUID> findReferencedConversionIds(Collection<UUID> conversionIds);
}
