package com.posadvance.platform.category.api.enums;

/**
 * Mục đích hiển thị danh mục tại Store:
 * 1. MANAGEMENT: Danh mục chứa sản phẩm được phép quản lý tại Store (gồm SP
 * chưa có giá).
 * 2. POS: Danh mục phục vụ bán lẻ tại quầy, chỉ hiển thị nếu có sản phẩm đủ
 * điều kiện bán (ACTIVE, có giá, không bị tắt).
 */
public enum CategoryPurpose {
    MANAGEMENT,
    POS
}
