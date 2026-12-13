package com.posadvance.platform.authorization.api.dto.authorization;

/**
 * Quyết định phân quyền dùng chung giữa các module.
 *
 * <p>Đây là họ DTO quyết định duy nhất của {@code AuthorizationApi} cho các
 * kiểm tra thông thường; {@code LocalAuthorizationDecisionDto} chỉ dùng cho
 * kiểm tra lại trong giao dịch cục bộ vì cần thêm {@code decisionId} và
 * {@code reasonCode}. Quyết định từ chối không mang merchant/membership để
 * caller không dùng dữ liệu của quyết định bị từ chối làm bằng chứng phạm vi.
 *
 * @param isAllowed true chỉ khi actor, WorkingContext, nhánh tổ chức và permission đều hợp lệ
 * @param reason mã lý do, ví dụ AUTHORIZED hoặc PERMISSION_DENIED
 * @param merchantId Merchant đã xác minh của quyết định cho phép, có thể null với actor scope GROUP
 * @param membershipId Membership đã xác minh của actor khi được phép
 * @param membershipType loại Membership đã xác minh của actor khi được phép
 */
public record AuthorizationDecisionDto(
                boolean isAllowed,
                String reason,
                String merchantId,
                String membershipId,
                String membershipType) {

        /** Tên accessor thống nhất với LocalAuthorizationDecisionDto cho caller dùng chung. */
        public boolean allowed() {
                return isAllowed;
        }

        public static AuthorizationDecisionDto permit(
                        String merchantId,
                        String membershipId,
                        String membershipType) {
                return new AuthorizationDecisionDto(
                                true,
                                "AUTHORIZED",
                                merchantId,
                                membershipId,
                                membershipType);
        }

        public static AuthorizationDecisionDto permit() {
                return new AuthorizationDecisionDto(
                                true,
                                "AUTHORIZED",
                                null,
                                null,
                                null);
        }

        public static AuthorizationDecisionDto deny(
                        String reason) {
                return new AuthorizationDecisionDto(
                                false,
                                reason,
                                null,
                                null,
                                null);
        }
}
