package com.posadvance.platform.membership.internal.namechange;

import org.keycloak.admin.client.Keycloak;
import org.keycloak.representations.idm.UserRepresentation;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import jakarta.ws.rs.ProcessingException;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.Response;

/**
 * Cập nhật tên qua Keycloak Admin API dùng lại KeycloakAdminConfig của Core.
 * Đọc representation hiện tại, chỉ sửa 2 trường tên, credentials=null để
 * không chạm mật khẩu; không log JWT/token.
 */
@Component
public class KeycloakNameUpdateAdapter implements KeycloakNameUpdatePort {

    private final Keycloak keycloak;
    private final String realm;

    public KeycloakNameUpdateAdapter(Keycloak keycloak, @Value("${keycloak.realm}") String realm) {
        this.keycloak = keycloak;
        this.realm = realm;
    }

    @Override
    public void updateName(String subject, String firstName, String lastName) {
        try {
            var user = keycloak.realm(realm).users().get(subject);
            UserRepresentation representation = user.toRepresentation();
            if (representation == null || !subject.equals(representation.getId())) {
                throw new PermanentNameSyncException("KEYCLOAK_SUBJECT_MISMATCH", null);
            }
            representation.setFirstName(firstName);
            representation.setLastName(lastName);
            representation.setCredentials(null);
            user.update(representation);
        } catch (PermanentNameSyncException ex) {
            throw ex;
        } catch (WebApplicationException ex) {
            throw classify(ex);
        } catch (ProcessingException ex) {
            // Lỗi mạng/timeout phía client: tạm thời.
            throw new TransientNameSyncException("KEYCLOAK_NETWORK", false, null, ex);
        } catch (RuntimeException ex) {
            // Không phân loại được: coi như tạm thời (fail-safe không mất yêu cầu),
            // vẫn bị chặn bởi trần số lần thử của poller.
            throw new TransientNameSyncException("KEYCLOAK_UNKNOWN", false, null, ex);
        }
    }

    // Phân loại theo Owner Review MB-02: chỉ 400/404 là vĩnh viễn;
    // 401/403 là hạ tầng tạm thời và báo poller abort batch.
    static RuntimeException classify(WebApplicationException ex) {
        Response response = ex.getResponse();
        int status = response == null ? 0 : response.getStatus();
        return switch (status) {
            case 400, 404 -> new PermanentNameSyncException("KEYCLOAK_HTTP_" + status, ex);
            case 401, 403 -> new TransientNameSyncException("KEYCLOAK_HTTP_" + status, true, null, ex);
            case 429 -> new TransientNameSyncException("KEYCLOAK_HTTP_429", false, retryAfter(response), ex);
            default -> new TransientNameSyncException("KEYCLOAK_HTTP_" + status, false, null, ex);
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
}
