package com.posadvance.platform.category.api.dto;

/**
 * Kích hoạt/ngưng Category SYSTEM (Commit 3/7, 2b Category đợt 1):
 * {@code status} ACTIVE hoặc INACTIVE, {@code reason} bắt buộc
 * 1..500 ký tự sau trim, {@code expectedVersion} bắt buộc
 * (thiếu 400, lệch 409).
 */
public record SystemCategoryStatusRequest(
        String status,
        String reason,
        Long expectedVersion) {
}
