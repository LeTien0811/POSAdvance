package com.posadvance.platform.inventory.api;

/**
 * Contract phát sinh giao dịch tồn kho (Đợt 3B Commit 2a, mục 5.3 kế
 * hoạch) do module inventory xuất cho Product: EXISTS có index trên
 * inventory_movements/inventory_balances của chính module, Product
 * không query chéo catalog_schema.
 *
 * <p>inventory_movements chưa lưu uom_code nên
 * {@link #hasAnyTransactionForProductUom} fallback product-level:
 * bất kỳ movement nào của Product đều coi như mọi dòng quy đổi đã
 * phát sinh (fail-closed khi khóa conversion_rate/base/kind sau giao
 * dịch). Khi movement có cột đơn vị ở đợt sau, thu hẹp tại đây mà
 * không đổi chữ ký caller.</p>
 */
public interface InventoryTransactionQueryApi {

    /** Đã có movement hoặc số dư khác 0 của Product thuộc Merchant. */
    boolean hasAnyTransactionForProduct(String merchantId, String productId);

    /** Fallback product-level (movement chưa lưu uom_code), fail-closed. */
    boolean hasAnyTransactionForProductUom(String merchantId, String productId, String uomCode);

    /** Số movement + dòng số dư khác 0 (breakdown phụ thuộc, chỉ số tổng hợp). */
    long countInventoryDependencies(String merchantId, String productId);
}
