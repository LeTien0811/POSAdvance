package com.posadvance.platform.category.api.dto;

/**
 * Kích hoạt/ngưng Category riêng của Merchant (Commit 4/7, 2c
 * Category đợt 1, mục 4.4): {@code status} ACTIVE hoặc INACTIVE,
 * {@code reason} tùy chọn ở Merchant Portal (gửi thì trim và tối đa
 * 500 ký tự), {@code expectedVersion} bắt buộc (thiếu 400, lệch 409).
 * Hai endpoint legacy {@code /{id}/active} và {@code /{id}/inactive}
 * nhận cùng body nhưng bỏ qua {@code status} (trạng thái đích cố định
 * theo endpoint).
 */
public record CategoryStatusRequest(
        String status,
        String reason,
        Long expectedVersion) {
}
