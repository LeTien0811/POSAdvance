package com.posadvance.platform.category.api.dto;

/** Yêu cầu chuyển sản phẩm sang danh mục thay thế rồi ngừng kích hoạt danh mục cũ. */
public record CategoryReplacementRequest(String replacementCategoryId) {
}
