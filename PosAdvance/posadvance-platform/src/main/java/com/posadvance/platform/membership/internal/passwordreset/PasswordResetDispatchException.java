package com.posadvance.platform.membership.internal.passwordreset;

/**
 * Lỗi khi yêu cầu Keycloak gửi mail đặt lại mật khẩu.
 *
 * <p>Phân biệt cốt lõi cho tầng engine/audit/cooldown:
 * <ul>
 *   <li>{@code ambiguous=false}: chắc chắn mail chưa được gửi — lỗi ở bước
 *       kiểm tra user (pre-send), cấu hình sai, hoặc Keycloak đã trả HTTP
 *       lỗi cho execute-actions. Admin bấm lại an toàn.</li>
 *   <li>{@code ambiguous=true}: timeout/lỗi mạng/unknown sau khi đã gọi
 *       execute-actions — Keycloak có thể đã nhận và gửi mail. Không tự
 *       gửi lại ngay; engine phải xử lý như có thể đã gửi (cooldown/audit).</li>
 * </ul>
 * {@code permanent=true} là lỗi không tự khỏi khi bấm lại (400/404, user
 * disabled/thiếu email, cấu hình sai); {@code authFailure=true} khi
 * Keycloak trả 401/403 (credential admin trục trặc, lỗi hạ tầng).
 */
public class PasswordResetDispatchException extends RuntimeException {

    private final String errorCode;
    private final boolean ambiguous;
    private final boolean permanent;
    private final boolean authFailure;
    private final Long retryAfterSeconds;

    public PasswordResetDispatchException(String errorCode, boolean ambiguous, boolean permanent,
            boolean authFailure, Long retryAfterSeconds, Throwable cause) {
        super(errorCode, cause);
        this.errorCode = errorCode;
        this.ambiguous = ambiguous;
        this.permanent = permanent;
        this.authFailure = authFailure;
        this.retryAfterSeconds = retryAfterSeconds;
    }

    /** Lỗi chắc chắn chưa gửi, không tự khỏi khi bấm lại. */
    static PasswordResetDispatchException permanentPreSend(String errorCode) {
        return new PasswordResetDispatchException(errorCode, false, true, false, null, null);
    }

    public String errorCode() {
        return errorCode;
    }

    public boolean ambiguous() {
        return ambiguous;
    }

    public boolean permanent() {
        return permanent;
    }

    public boolean authFailure() {
        return authFailure;
    }

    public Long retryAfterSeconds() {
        return retryAfterSeconds;
    }
}
