package com.posadvance.platform.category.api.dto;

/** Xem trước thay thế danh mục: số sản phẩm của Merchant sẽ bị chuyển. */
public record CategoryReplacementPreview(String categoryId, long affectedProductCount) {
}
