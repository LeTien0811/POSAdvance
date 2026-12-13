package com.posadvance.platform.merchant.api.dto;

/**
 * Thông tin Membership tối thiểu cho module khác đọc qua contract của Merchant.
 *
 * <p>Dùng để xác minh Membership hiện tại của actor và hiển thị loại
 * Membership của người tạo/thay đổi dữ liệu. Đây là dữ liệu đọc, không phải
 * bằng chứng cấp quyền: caller vẫn phải kiểm tra trạng thái ACTIVE, đối
 * chiếu {@code merchantId}/{@code keycloakUserId} với actor đã xác minh qua
 * WorkingContext và kiểm tra permission riêng của Use Case.
 *
 * @param membershipId định danh Membership
 * @param merchantId định danh Merchant mà Membership thuộc về
 * @param keycloakUserId subject Keycloak của thành viên
 * @param membershipType loại Membership, ví dụ MERCHANT_OWNER hoặc MERCHANT_STAFF
 * @param status trạng thái Membership dạng chuỗi, ví dụ ACTIVE hoặc INACTIVE
 * @param membershipVersion phiên bản Membership để phát hiện thay đổi đồng thời, có thể null
 */
public record MembershipQueryDto(
        String membershipId,
        String merchantId,
        String keycloakUserId,
        String membershipType,
        String status,
        Long membershipVersion) {
}
