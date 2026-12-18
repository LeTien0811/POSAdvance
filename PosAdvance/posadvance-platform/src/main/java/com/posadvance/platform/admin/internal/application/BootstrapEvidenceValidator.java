package com.posadvance.platform.admin.internal.application;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.posadvance.platform.admin.internal.application.SystemBootstrapIdentityVerifier.VerifiedBootstrapIdentity;
import com.posadvance.platform.admin.internal.web.ApiProblem;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.X509EncodedKeySpec;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Base64;
import java.util.HexFormat;
import java.util.UUID;

/**
 * Xác thực hợp đồng Trusted Bootstrap Approval Evidence (V2 — Ed25519):
 * - Bắt buộc chữ ký số Ed25519 của Owner (khóa công khai tin cậy chỉ đọc trên
 * host; khóa bí mật giữ offline).
 * - Ràng buộc đầy đủ: schemaVersion, operation, realm, slotCode,
 * targetKeycloakUserId, targetEmail,
 * approvedBy, authorizedOperator, decisionReference, approvalId (UUID),
 * approvedAt và expiresAt.
 * - Ngăn operator tự tạo hoặc sửa evidence sau khi Owner phê duyệt; ngăn replay
 * ngoài realm/slot/thời hạn.
 * - Đối chiếu trực tiếp danh tính Keycloak thật: enabled, emailVerified,
 * !serviceAccount, exact System,
 * exact STAFF và cấm realm-admin.
 */
public final class BootstrapEvidenceValidator {

    public static final String SCHEMA_VERSION = "POSADVANCE_SYSTEM_BOOTSTRAP_V2";
    public static final String OPERATION_CLAIM = "SYSTEM_BOOTSTRAP_CLAIM";
    public static final String SIGNATURE_ALGORITHM = "Ed25519";

    private static final Duration MAX_APPROVAL_TTL = Duration.ofDays(7);
    private static final Duration MAX_CLOCK_SKEW = Duration.ofMinutes(5);
    private static final Duration MAX_ACTIVATION_AGE = Duration.ofHours(24);
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private BootstrapEvidenceValidator() {
    }

    public record ValidatedEvidenceBundle(
            String approvalSha256,
            String activationSha256,
            String approvedBy,
            String authorizedOperator,
            String approvalId,
            String decisionReference) {
    }

    public static ValidatedEvidenceBundle validateFiles(
            String slotCode,
            VerifiedBootstrapIdentity liveIdentity,
            String executingOperator,
            Path approverPublicKeyFile,
            Path approvalFile,
            Path activationFile) {
        return validateFiles(
                slotCode,
                liveIdentity,
                executingOperator,
                loadEd25519PublicKey(approverPublicKeyFile),
                approvalFile,
                activationFile,
                Clock.systemUTC());
    }

    public static ValidatedEvidenceBundle validateFiles(
            String slotCode,
            VerifiedBootstrapIdentity liveIdentity,
            String executingOperator,
            PublicKey trustedApproverKey,
            Path approvalFile,
            Path activationFile,
            Clock clock) {
        if (trustedApproverKey == null) {
            throw ApiProblem.bad("Thiếu khóa công khai Ed25519 của Owner để xác minh phê duyệt độc lập");
        }
        if (liveIdentity == null) {
            throw ApiProblem.bad("Thiếu bằng chứng danh tính trực tiếp từ Keycloak");
        }
        if (liveIdentity.realm() == null || liveIdentity.realm().isBlank()) {
            throw ApiProblem.bad("Thiếu thông tin Realm từ Keycloak");
        }
        if (liveIdentity.serviceAccount()) {
            throw ApiProblem.bad("Không được phép bootstrap tài khoản service account");
        }
        if (!liveIdentity.enabled()) {
            throw ApiProblem.bad("Tài khoản mục tiêu đang bị vô hiệu hóa trên Keycloak");
        }
        if (!liveIdentity.emailVerified()) {
            throw ApiProblem.bad("Tài khoản mục tiêu chưa hoàn tất xác minh email trên Keycloak");
        }
        if (liveIdentity.email() == null || liveIdentity.email().isBlank()) {
            throw ApiProblem.bad("Tài khoản mục tiêu thiếu email hợp lệ trên Keycloak");
        }
        if (!liveIdentity.exactSystemRoleAssigned()) {
            throw ApiProblem.bad("Tài khoản mục tiêu chưa được cấp đúng Realm Role 'System' trên Keycloak");
        }
        if (!liveIdentity.exactStaffRoleAssigned()) {
            throw ApiProblem.bad("Tài khoản mục tiêu chưa được cấp Realm Role 'STAFF' theo chính sách IAM");
        }
        if (liveIdentity.realmAdminRoleAssigned()) {
            throw ApiProblem.conflict("Không được phép bootstrap tài khoản đang mang quyền realm-admin/admin");
        }

        byte[] approvalBytes = readRequiredFile(approvalFile, "approvalFile");
        byte[] activationBytes = readRequiredFile(activationFile, "activationFile");

        JsonNode approval = parseJson(approvalBytes, "approvalFile");
        JsonNode activation = parseJson(activationBytes, "activationFile");

        requireFieldEquals(approval, "schemaVersion", SCHEMA_VERSION, "approvalFile");
        requireFieldEquals(approval, "operation", OPERATION_CLAIM, "approvalFile");
        requireFieldEquals(approval, "realm", liveIdentity.realm(), "approvalFile");
        requireFieldEquals(approval, "slotCode", slotCode, "approvalFile");
        requireFieldEquals(approval, "targetKeycloakUserId", liveIdentity.keycloakUserId(), "approvalFile");
        requireEmailEquals(approval, "targetEmail", liveIdentity.email(), "approvalFile");

        String approvedBy = requireNonBlank(approval, "approvedBy", "approvalFile");
        String authorizedOperator = requireNonBlank(approval, "authorizedOperator", "approvalFile");
        String decisionRef = requireNonBlank(approval, "decisionReference", "approvalFile");
        String approvalId = requireUuid(approval, "approvalId", "approvalFile");
        Instant approvedAt = requireIsoInstant(approval, "approvedAt", "approvalFile");
        Instant expiresAt = requireIsoInstant(approval, "expiresAt", "approvalFile");

        Instant now = clock.instant();
        if (approvedAt.isAfter(now.plus(MAX_CLOCK_SKEW))) {
            throw ApiProblem.bad("approvedAt trong approvalFile nằm ở tương lai không hợp lệ");
        }
        if (!expiresAt.isAfter(approvedAt)) {
            throw ApiProblem.bad("expiresAt phải lớn hơn approvedAt trong approvalFile");
        }
        if (Duration.between(approvedAt, expiresAt).compareTo(MAX_APPROVAL_TTL) > 0) {
            throw ApiProblem.bad("Thời hạn approvalFile vượt quá giới hạn tối đa 7 ngày");
        }
        if (now.isAfter(expiresAt)) {
            throw ApiProblem.conflict("Bằng chứng phê duyệt đã hết hạn (expiresAt)");
        }

        // Chống tự phê duyệt: người phê duyệt không được trùng danh tính mục tiêu
        // (UUID, email hoặc username).
        if (approvedBy.equalsIgnoreCase(liveIdentity.keycloakUserId())
                || approvedBy.equalsIgnoreCase(liveIdentity.email())
                || approvedBy.equalsIgnoreCase(liveIdentity.username())) {
            throw ApiProblem.conflict("Người phê duyệt độc lập không được trùng danh tính mục tiêu");
        }

        // Ràng buộc operator thực thi với authorizedOperator đã được Owner ký duyệt.
        if (executingOperator != null && !executingOperator.isBlank()
                && !authorizedOperator.equals(executingOperator.trim())) {
            throw ApiProblem.denied();
        }

        requireFieldEquals(approval, "signatureAlgorithm", SIGNATURE_ALGORITHM, "approvalFile");
        String signatureB64 = requireNonBlank(approval, "signature", "approvalFile");

        String canonicalPayload = canonicalApprovalPayload(
                liveIdentity.realm(),
                slotCode,
                liveIdentity.keycloakUserId(),
                liveIdentity.email(),
                approvedBy,
                authorizedOperator,
                decisionRef,
                approvalId,
                approvedAt.toString(),
                expiresAt.toString());

        verifyEd25519Signature(trustedApproverKey, canonicalPayload, signatureB64);

        // Xác thực activationFile gắn đúng realm, slot, target và thời điểm quan sát
        // gần đây.
        requireFieldEquals(activation, "realm", liveIdentity.realm(), "activationFile");
        requireFieldEquals(activation, "slotCode", slotCode, "activationFile");
        requireFieldEquals(activation, "targetKeycloakUserId", liveIdentity.keycloakUserId(), "activationFile");
        requireEmailEquals(activation, "targetEmail", liveIdentity.email(), "activationFile");
        requireNonBlank(activation, "verificationSource", "activationFile");
        Instant observedAt = requireIsoInstant(activation, "observedAt", "activationFile");
        if (observedAt.isAfter(now.plus(MAX_CLOCK_SKEW))
                || Duration.between(observedAt, now).compareTo(MAX_ACTIVATION_AGE) > 0) {
            throw ApiProblem.conflict("observedAt trong activationFile không còn hiệu lực (tối đa 24 giờ)");
        }
        if (!activation.path("verifiedEmailObserved").asBoolean(false)) {
            throw ApiProblem.bad("activationFile chưa xác nhận verifiedEmailObserved=true");
        }
        if (!activation.path("exactSystemRoleObserved").asBoolean(false)) {
            throw ApiProblem.bad("activationFile chưa xác nhận exactSystemRoleObserved=true");
        }
        if (!activation.path("exactStaffRoleObserved").asBoolean(false)) {
            throw ApiProblem.bad("activationFile chưa xác nhận exactStaffRoleObserved=true");
        }

        return new ValidatedEvidenceBundle(
                sha256Hex(approvalBytes),
                sha256Hex(activationBytes),
                approvedBy,
                authorizedOperator,
                approvalId,
                decisionRef);
    }

    /**
     * Chuỗi ký chuẩn hóa (canonical) tách biệt miền để Owner ký offline bằng
     * Ed25519.
     */
    public static String canonicalApprovalPayload(
            String realm,
            String slotCode,
            String targetKeycloakUserId,
            String targetEmail,
            String approvedBy,
            String authorizedOperator,
            String decisionReference,
            String approvalId,
            String approvedAt,
            String expiresAt) {
        return SCHEMA_VERSION + "\n"
                + "operation=" + OPERATION_CLAIM + "\n"
                + "realm=" + realm.trim() + "\n"
                + "slotCode=" + slotCode.trim() + "\n"
                + "targetKeycloakUserId=" + targetKeycloakUserId.trim() + "\n"
                + "targetEmail=" + targetEmail.trim().toLowerCase() + "\n"
                + "approvedBy=" + approvedBy.trim() + "\n"
                + "authorizedOperator=" + authorizedOperator.trim() + "\n"
                + "decisionReference=" + decisionReference.trim() + "\n"
                + "approvalId=" + approvalId.trim() + "\n"
                + "approvedAt=" + approvedAt.trim() + "\n"
                + "expiresAt=" + expiresAt.trim() + "\n";
    }

    public static PublicKey loadEd25519PublicKey(Path publicKeyFile) {
        byte[] raw = readRequiredFile(publicKeyFile, "approverPublicKeyFile");
        String text = new String(raw, StandardCharsets.UTF_8)
                .replace("-----BEGIN PUBLIC KEY-----", "")
                .replace("-----END PUBLIC KEY-----", "")
                .replaceAll("\\s+", "");
        try {
            byte[] der = Base64.getDecoder().decode(text);
            return KeyFactory.getInstance(SIGNATURE_ALGORITHM).generatePublic(new X509EncodedKeySpec(der));
        } catch (IllegalArgumentException | GeneralSecurityException ex) {
            throw ApiProblem.bad("Khóa công khai Ed25519 của Owner không hợp lệ");
        }
    }

    private static void verifyEd25519Signature(PublicKey publicKey, String canonicalPayload, String signatureB64) {
        try {
            byte[] sigBytes = Base64.getDecoder().decode(signatureB64);
            Signature verifier = Signature.getInstance(SIGNATURE_ALGORITHM);
            verifier.initVerify(publicKey);
            verifier.update(canonicalPayload.getBytes(StandardCharsets.UTF_8));
            if (!verifier.verify(sigBytes)) {
                throw ApiProblem.denied();
            }
        } catch (ApiProblem ex) {
            throw ex;
        } catch (IllegalArgumentException | GeneralSecurityException ex) {
            throw ApiProblem.denied();
        }
    }

    private static byte[] readRequiredFile(Path path, String name) {
        if (path == null || !Files.isRegularFile(path) || !Files.isReadable(path)) {
            throw ApiProblem.bad("Không đọc được tệp bắt buộc: " + name);
        }
        try {
            byte[] bytes = Files.readAllBytes(path);
            if (bytes.length == 0 || bytes.length > 128 * 1024) {
                throw ApiProblem.bad("Kích thước tệp không hợp lệ: " + name);
            }
            return bytes;
        } catch (IOException ex) {
            throw ApiProblem.bad("Lỗi đọc tệp: " + name);
        }
    }

    private static JsonNode parseJson(byte[] bytes, String name) {
        try {
            JsonNode node = OBJECT_MAPPER.readTree(bytes);
            if (node == null || !node.isObject()) {
                throw ApiProblem.bad("Tệp bằng chứng phải là JSON object hợp lệ: " + name);
            }
            return node;
        } catch (IOException ex) {
            throw ApiProblem.bad("Không phân tích được JSON trong tệp bằng chứng: " + name);
        }
    }

    private static String requireNonBlank(JsonNode node, String field, String fileName) {
        String v = node.path(field).asText("").trim();
        if (v.isBlank()) {
            throw ApiProblem.bad("Thiếu trường bắt buộc '" + field + "' trong " + fileName);
        }
        return v;
    }

    private static String requireUuid(JsonNode node, String field, String fileName) {
        String raw = requireNonBlank(node, field, fileName);
        try {
            UUID.fromString(raw);
            return raw;
        } catch (IllegalArgumentException ex) {
            throw ApiProblem.bad("Trường '" + field + "' trong " + fileName + " phải là UUID hợp lệ");
        }
    }

    private static void requireFieldEquals(JsonNode node, String field, String expected, String fileName) {
        String actual = requireNonBlank(node, field, fileName);
        if (!expected.equals(actual)) {
            throw ApiProblem.conflict("Trường '" + field + "' trong " + fileName + " không khớp giá trị đã xác minh");
        }
    }

    private static void requireEmailEquals(JsonNode node, String field, String expectedEmail, String fileName) {
        String actual = requireNonBlank(node, field, fileName);
        if (!expectedEmail.equalsIgnoreCase(actual)) {
            throw ApiProblem
                    .conflict("Trường '" + field + "' trong " + fileName + " không khớp email Keycloak thực tế");
        }
    }

    private static Instant requireIsoInstant(JsonNode node, String field, String fileName) {
        String raw = requireNonBlank(node, field, fileName);
        try {
            return Instant.parse(raw);
        } catch (DateTimeParseException ex) {
            throw ApiProblem.bad("Trường '" + field + "' trong " + fileName + " phải là ISO-8601 Instant hợp lệ");
        }
    }

    static String sha256Hex(byte[] bytes) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(bytes));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }
}
