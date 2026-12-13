package com.posadvance.platform.authorization.api.dto.role;

/**
 * Thông tin Role hiện tại, dùng để nhận diện Role từng gắn với phân công.
 * Đây không phải ảnh chụp Permission tại thời điểm làm việc.
 */
public record HistoricalRoleSummary(String roleId, String code, String name, String roleScope, String status) {
}
