package com.posadvance.platform.membership.internal.passwordreset;

import java.util.List;

import org.keycloak.admin.client.Keycloak;
import org.keycloak.admin.client.resource.UserResource;
import org.keycloak.representations.idm.UserRepresentation;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import jakarta.ws.rs.ProcessingException;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.Response;

/**
 * Adapter gửi mail đặt lại mật khẩu qua Keycloak Admin API, dùng lại bean
 * {@code Keycloak} của {@code KeycloakAdminConfig} (client_credentials,
 * timeout connect 5s / read 10s) theo đúng mẫu KeycloakNameUpdateAdapter.
 *
 * <p>Luồng: GET user kiểm tra id/enabled/email/emailVerified đối chiếu
 * email Membership (lệch/chưa xác minh chỉ cảnh báo, log email đã che,
 * không log raw PII/token) → executeActionsEmail UPDATE_PASSWORD với
 * lifespan giây + clientId/redirectUri theo portal → logout() thu hồi
 * phiên SSO Keycloak best-effort sau khi gửi thành công.
 *
 * <p>Chữ ký overload trên keycloak-admin-client 26.0.10 (đã xác minh từ
 * jar): {@code void executeActionsEmail(String clientId, String redirectUri,
 * Integer lifespan, List<String> actions)} — lifespan tính bằng giây.
 */
@Component
public class KeycloakPasswordResetAdapter implements KeycloakPasswordResetPort {

    private static final Logger log = LoggerFactory.getLogger(KeycloakPasswordResetAdapter.class);

    private final Keycloak keycloak;
    private final String realm;
    private final int lifespanSeconds;
    private final String systemClientId;
    private final String systemRedirectUri;
    private final String merchantClientId;
    private final String merchantRedirectUri;

    public KeycloakPasswordResetAdapter(Keycloak keycloak,
            @Value("${keycloak.realm}") String realm,
            @Value("${membership.password-reset.lifespan-seconds:43200}") int lifespanSeconds,
            @Value("${membership.password-reset.system.client-id:}") String systemClientId,
            @Value("${membership.password-reset.system.redirect-uri:}") String systemRedirectUri,
            @Value("${membership.password-reset.merchant.client-id:}") String merchantClientId,
            @Value("${membership.password-reset.merchant.redirect-uri:}") String merchantRedirectUri) {
        this.keycloak = keycloak;
        this.realm = realm;
        this.lifespanSeconds = lifespanSeconds;
        this.systemClientId = systemClientId;
        this.systemRedirectUri = systemRedirectUri;
        this.merchantClientId = merchantClientId;
        this.merchantRedirectUri = merchantRedirectUri;
    }

    @Override
    public Result requestPasswordReset(String subject, String membershipEmail, Portal portal) {
        if (subject == null || subject.isBlank()) {
            throw PasswordResetDispatchException.permanentPreSend("KEYCLOAK_SUBJECT_MISSING");
        }
        if (portal == null) {
            throw PasswordResetDispatchException.permanentPreSend("PASSWORD_RESET_PORTAL_MISSING");
        }
        String clientId = blankToNull(portal == Portal.SYSTEM ? systemClientId : merchantClientId);
        String redirectUri = blankToNull(portal == Portal.SYSTEM ? systemRedirectUri : merchantRedirectUri);
        // Cấu hình sai thì chặn trước khi chạm Keycloak: chắc chắn chưa gửi.
        if (lifespanSeconds <= 0) {
            throw PasswordResetDispatchException.permanentPreSend("PASSWORD_RESET_LIFESPAN_INVALID");
        }
        if (redirectUri != null && clientId == null) {
            // Keycloak bắt buộc client_id khi có redirect_uri.
            throw PasswordResetDispatchException.permanentPreSend("PASSWORD_RESET_REDIRECT_WITHOUT_CLIENT");
        }

        UserResource user = keycloak.realm(realm).users().get(subject);
        UserRepresentation representation = fetchUser(user);
        Result checked = checkUser(subject, membershipEmail, representation);

        sendExecuteActionsEmail(user, clientId, redirectUri);
        logoutBestEffort(user);
        return checked;
    }

    // Bước pre-send: mọi lỗi ở đây đều chắc chắn chưa gửi mail.
    private UserRepresentation fetchUser(UserResource user) {
        try {
            return user.toRepresentation();
        } catch (WebApplicationException ex) {
            throw classify(ex, false, true);
        } catch (ProcessingException ex) {
            throw new PasswordResetDispatchException("KEYCLOAK_NETWORK", false, false, false, null, ex);
        } catch (RuntimeException ex) {
            throw new PasswordResetDispatchException("KEYCLOAK_UNKNOWN", false, false, false, null, ex);
        }
    }

    private Result checkUser(String subject, String membershipEmail, UserRepresentation representation) {
        if (representation == null || !subject.equals(representation.getId())) {
            throw PasswordResetDispatchException.permanentPreSend("KEYCLOAK_SUBJECT_MISMATCH");
        }
        if (!Boolean.TRUE.equals(representation.isEnabled())) {
            throw PasswordResetDispatchException.permanentPreSend("KEYCLOAK_USER_DISABLED");
        }
        String keycloakEmail = representation.getEmail();
        if (keycloakEmail == null || keycloakEmail.isBlank()) {
            throw PasswordResetDispatchException.permanentPreSend("MEMBER_EMAIL_MISSING");
        }
        boolean emailVerified = Boolean.TRUE.equals(representation.isEmailVerified());
        boolean emailMismatch = membershipEmail != null && !membershipEmail.isBlank()
                && !keycloakEmail.strip().equalsIgnoreCase(membershipEmail.strip());
        String maskedEmail = maskEmail(keycloakEmail.strip());
        if (emailMismatch || !emailVerified) {
            // Chỉ cảnh báo (mail vẫn gửi tới email Keycloak), log dạng đã che.
            log.warn("password-reset email check maskedEmail={} mismatch={} verified={}",
                    maskedEmail, emailMismatch, emailVerified);
        }
        return new Result(maskedEmail, emailMismatch, emailVerified);
    }

    private void sendExecuteActionsEmail(UserResource user, String clientId, String redirectUri) {
        try {
            user.executeActionsEmail(clientId, redirectUri, lifespanSeconds, List.of("UPDATE_PASSWORD"));
        } catch (WebApplicationException ex) {
            // Keycloak đã trả HTTP: chắc chắn không gửi, phân loại theo status.
            throw classify(ex, false, false);
        } catch (ProcessingException ex) {
            // Timeout/lỗi mạng sau khi đã gọi execute-actions: mơ hồ,
            // Keycloak có thể đã nhận yêu cầu và gửi mail.
            throw new PasswordResetDispatchException("KEYCLOAK_SEND_AMBIGUOUS", true, false, false, null, ex);
        } catch (RuntimeException ex) {
            throw new PasswordResetDispatchException("KEYCLOAK_SEND_AMBIGUOUS", true, false, false, null, ex);
        }
    }

    private void logoutBestEffort(UserResource user) {
        try {
            user.logout();
        } catch (RuntimeException ex) {
            // Mail đã gửi thành công: lỗi thu hồi SSO không làm hỏng kết quả,
            // phiên Gateway vẫn do outbox REVOKE (engine) xử lý riêng.
            log.warn("password-reset keycloak logout failed type={}", ex.getClass().getSimpleName());
        }
    }

    // Phân loại như adapter MB-02: 400/404 vĩnh viễn; 401/403 hạ tầng
    // (credential admin); 429 kèm Retry-After; còn lại (5xx...) tạm thời.
    static PasswordResetDispatchException classify(WebApplicationException ex, boolean ambiguous,
            boolean preSend) {
        Response response = ex.getResponse();
        int status = response == null ? 0 : response.getStatus();
        return switch (status) {
            case 400 -> new PasswordResetDispatchException(
                    "KEYCLOAK_HTTP_400", ambiguous, true, false, null, ex);
            case 404 -> new PasswordResetDispatchException(
                    preSend ? "KEYCLOAK_USER_NOT_FOUND" : "KEYCLOAK_HTTP_404",
                    ambiguous, true, false, null, ex);
            case 401, 403 -> new PasswordResetDispatchException(
                    "KEYCLOAK_HTTP_" + status, ambiguous, false, true, null, ex);
            case 429 -> new PasswordResetDispatchException(
                    "KEYCLOAK_HTTP_429", ambiguous, false, false, retryAfter(response), ex);
            default -> new PasswordResetDispatchException(
                    "KEYCLOAK_HTTP_" + status, ambiguous, false, false, null, ex);
        };
    }

    private static Long retryAfter(Response response) {
        if (response == null) {
            return null;
        }
        String header = response.getHeaderString("Retry-After");
        if (header == null || header.isBlank()) {
            return null;
        }
        try {
            return Math.max(0L, Long.parseLong(header.strip()));
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    /**
     * Che email để hiển thị/log/audit: {@code ph•••@gmail.com}. Local
     * ngắn không lộ gần hết: 1 ký tự che toàn bộ ({@code •••@b.com}),
     * 2 ký tự chỉ lộ ký tự đầu ({@code a•••@b.com}).
     */
    static String maskEmail(String email) {
        int at = email.indexOf('@');
        if (at <= 0) {
            return "•••";
        }
        String local = email.substring(0, at);
        if (local.length() == 1) {
            return "•••" + email.substring(at);
        }
        String visible = local.substring(0, Math.min(2, local.length() - 1));
        return visible + "•••" + email.substring(at);
    }
}
