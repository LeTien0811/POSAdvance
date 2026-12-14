package com.posadvance.platform.admin.internal.application;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.posadvance.platform.admin.internal.web.ApiProblem;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Xác minh trực tiếp danh tính mục tiêu từ Keycloak Admin API (sử dụng client đọc
 * least-privilege {@code posadvance-core-admin}) trước khi thực hiện System Bootstrap.
 * Không tin boolean {@code emailVerifiedProven=true} do caller tự truyền.
 */
@Component
@ConditionalOnProperty(name = "posadvance.system-bootstrap.enabled", havingValue = "true")
public class KeycloakSystemBootstrapIdentityVerifier implements SystemBootstrapIdentityVerifier {

    private static final String EXACT_SYSTEM_ROLE = "System";
    private static final String EXACT_STAFF_ROLE = "STAFF";
    private static final java.util.Set<String> FORBIDDEN_ADMIN_ROLES = java.util.Set.of("realm-admin", "admin");

    private final String authServerUrl;
    private final String realm;
    private final String clientId;
    private final String clientSecret;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    public KeycloakSystemBootstrapIdentityVerifier(
            @Value("${keycloak.auth-server-url}") String authServerUrl,
            @Value("${keycloak.realm}") String realm,
            @Value("${keycloak.client-id}") String clientId,
            @Value("${keycloak.client-secret}") String clientSecret) {
        this.authServerUrl = authServerUrl == null ? "" : authServerUrl.trim().replaceAll("/+$", "");
        this.realm = realm == null ? "" : realm.trim();
        this.clientId = clientId == null ? "" : clientId.trim();
        this.clientSecret = clientSecret == null ? "" : clientSecret.trim();
        this.objectMapper = new ObjectMapper();
        this.httpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    }

    @Override
    public VerifiedBootstrapIdentity verifyLiveIdentity(String targetKeycloakUserId) {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            throw ApiProblem.conflict("Không được gọi Keycloak Admin API bên trong DB transaction");
        }
        if (authServerUrl.isBlank() || realm.isBlank() || clientId.isBlank() || clientSecret.isBlank()) {
            throw ApiProblem.unavailable("Thiếu cấu hình Keycloak client để xác minh danh tính Bootstrap");
        }

        String accessToken = requestClientCredentialsToken();
        String encodedUserId = URLEncoder.encode(targetKeycloakUserId, StandardCharsets.UTF_8);

        JsonNode user = getJson(
                authServerUrl + "/admin/realms/" + realm + "/users/" + encodedUserId,
                accessToken,
                "Không tìm thấy danh tính mục tiêu trên Keycloak Realm " + realm);

        String actualId = user.path("id").asText("");
        if (!targetKeycloakUserId.equals(actualId)) {
            throw ApiProblem.conflict("UUID trả về từ Keycloak không khớp targetKeycloakUserId");
        }
        String username = user.path("username").asText("");
        String email = user.path("email").asText("");
        boolean enabled = user.path("enabled").asBoolean(false);
        boolean emailVerified = user.path("emailVerified").asBoolean(false);
        boolean isServiceAccount = !user.path("serviceAccountClientId").isMissingNode()
                && !user.path("serviceAccountClientId").isNull()
                && !user.path("serviceAccountClientId").asText("").isBlank()
                || username.toLowerCase().startsWith("service-account-");

        JsonNode realmRoles = getJson(
                authServerUrl + "/admin/realms/" + realm + "/users/" + encodedUserId + "/role-mappings/realm",
                accessToken,
                "Không đọc được realm role mappings từ Keycloak");

        boolean hasExactSystemRole = false;
        boolean hasExactStaffRole = false;
        boolean hasForbiddenAdminRole = false;
        if (realmRoles.isArray()) {
            for (JsonNode roleNode : realmRoles) {
                String roleName = roleNode.path("name").asText("");
                if (EXACT_SYSTEM_ROLE.equals(roleName)) {
                    hasExactSystemRole = true;
                } else if (EXACT_STAFF_ROLE.equals(roleName)) {
                    hasExactStaffRole = true;
                } else if (FORBIDDEN_ADMIN_ROLES.contains(roleName)) {
                    hasForbiddenAdminRole = true;
                }
            }
        }

        // Kiểm tra thêm effective client roles trên realm-management để chặn tài khoản có realm-admin.
        JsonNode allMappings = getJson(
                authServerUrl + "/admin/realms/" + realm + "/users/" + encodedUserId + "/role-mappings",
                accessToken,
                "Không đọc được tổng hợp role mappings từ Keycloak");
        JsonNode clientMappings = allMappings.path("clientMappings");
        if (clientMappings.isObject()) {
            var fields = clientMappings.fields();
            while (fields.hasNext()) {
                JsonNode mappingsArr = fields.next().getValue().path("mappings");
                if (mappingsArr.isArray()) {
                    for (JsonNode roleNode : mappingsArr) {
                        if (FORBIDDEN_ADMIN_ROLES.contains(roleNode.path("name").asText(""))) {
                            hasForbiddenAdminRole = true;
                            break;
                        }
                    }
                }
            }
        }

        return new VerifiedBootstrapIdentity(
                realm,
                actualId,
                username,
                email,
                enabled,
                emailVerified,
                isServiceAccount,
                hasExactSystemRole,
                hasExactStaffRole,
                hasForbiddenAdminRole);
    }

    private String requestClientCredentialsToken() {
        String form = "grant_type=client_credentials"
                + "&client_id=" + URLEncoder.encode(clientId, StandardCharsets.UTF_8)
                + "&client_secret=" + URLEncoder.encode(clientSecret, StandardCharsets.UTF_8);
        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(authServerUrl + "/realms/" + realm + "/protocol/openid-connect/token"))
                .timeout(Duration.ofSeconds(15))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(form))
                .build();
        try {
            HttpResponse<String> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() != 200) {
                throw ApiProblem.unavailable("Không lấy được token xác minh Keycloak (HTTP " + resp.statusCode() + ")");
            }
            String token = objectMapper.readTree(resp.body()).path("access_token").asText("");
            if (token.isBlank()) {
                throw ApiProblem.unavailable("Phản hồi token Keycloak không hợp lệ");
            }
            return token;
        } catch (IOException | InterruptedException ex) {
            if (ex instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            throw ApiProblem.unavailable("Lỗi kết nối Keycloak khi xác minh danh tính Bootstrap");
        }
    }

    private JsonNode getJson(String url, String token, String notFoundMessage) {
        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .timeout(Duration.ofSeconds(15))
                .header("Authorization", "Bearer " + token)
                .GET()
                .build();
        try {
            HttpResponse<String> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() == 404) {
                throw ApiProblem.notFound(notFoundMessage);
            }
            if (resp.statusCode() != 200) {
                throw ApiProblem.unavailable("Keycloak Admin API trả HTTP " + resp.statusCode());
            }
            return objectMapper.readTree(resp.body());
        } catch (IOException | InterruptedException ex) {
            if (ex instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            throw ApiProblem.unavailable("Lỗi gọi Keycloak Admin API khi xác minh danh tính Bootstrap");
        }
    }
}
