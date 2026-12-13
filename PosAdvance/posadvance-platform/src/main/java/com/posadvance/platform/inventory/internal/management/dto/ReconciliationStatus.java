package com.posadvance.platform.inventory.internal.management.dto;

/**
 * Trạng thái kết quả đối soát tồn kho giữa InventoryBalance và InventoryMovement.
 */
public enum ReconciliationStatus {
    MATCHED,               // Khớp hoàn toàn giữa số dư thực tế và biến động ghi nhận
    MISMATCHED,            // Có sai lệch số lượng giữa số dư và tổng biến động
    INSUFFICIENT_HISTORY,  // Thiếu dữ liệu lịch sử hoặc chưa có số dư đầu kỳ (Opening Balance)
    UNSUPPORTED_POLICY     // Sản phẩm không theo dõi tồn (UNTRACKED)
}

