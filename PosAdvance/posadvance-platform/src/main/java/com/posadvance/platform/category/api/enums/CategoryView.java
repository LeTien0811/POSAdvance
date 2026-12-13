package com.posadvance.platform.category.api.enums;

/**
 * Ba phạm vi hiển thị chuẩn của Category Management:
 * 1. SYSTEM: Danh mục thuộc nền tảng PosAdvance (tham chiếu cho
 * ProductTemplate).
 * 2. MERCHANT: Danh mục thuộc quyền sở hữu của Merchant đang hoạt động.
 * 3. STORE: Danh mục trình bày dựa trên phạm vi sản phẩm hiệu lực tại Store.
 */
public enum CategoryView {
    FULL_VIEW,
    MERCHANT,
    SYSTEM,
    STORE
}
