package com.posadvance.platform.membership.internal.passwordreset;

/**
 * Cổng yêu cầu Keycloak gửi mail đặt lại mật khẩu (execute-actions
 * UPDATE_PASSWORD). Core không tự đặt/sinh/hiển thị mật khẩu, không nhìn
 * thấy link reset — Keycloak tự sinh link và gửi tới email của user.
 *
 * <p>Thất bại ném {@link PasswordResetDispatchException} phân biệt rõ
 * lỗi chắc chắn chưa gửi (pre-send / Keycloak đã trả HTTP) với lỗi mơ hồ
 * sau khi đã gọi execute-actions (timeout/mạng: mail có thể đã gửi).
 */
public interface KeycloakPasswordResetPort {

    /** Portal đích sau khi member đặt mật khẩu xong (client/redirect riêng). */
    enum Portal {
        SYSTEM,
        MERCHANT
    }

    /**
     * Kết quả gửi thành công (Keycloak 2xx).
     *
     * @param maskedEmail    email trên Keycloak user dạng đã che, để hiển thị/audit
     * @param emailMismatch  email Keycloak khác email Membership (chỉ cảnh báo)
     * @param emailVerified  email Keycloak đã xác minh hay chưa (chỉ cảnh báo)
     */
    record Result(String maskedEmail, boolean emailMismatch, boolean emailVerified) {
    }

    /**
     * Kiểm tra user trên Keycloak rồi yêu cầu gửi mail UPDATE_PASSWORD,
     * sau đó thu hồi phiên SSO Keycloak (logout, best-effort).
     *
     * @param subject         Keycloak user id (Membership.subject)
     * @param membershipEmail email phía Membership để đối chiếu cảnh báo, có thể null
     * @param portal          portal quyết định clientId/redirectUri của link
     */
    Result requestPasswordReset(String subject, String membershipEmail, Portal portal);
}
