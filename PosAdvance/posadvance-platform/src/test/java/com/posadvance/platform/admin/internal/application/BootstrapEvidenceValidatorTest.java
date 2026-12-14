package com.posadvance.platform.admin.internal.application;

import com.posadvance.platform.admin.internal.application.SystemBootstrapIdentityVerifier.VerifiedBootstrapIdentity;
import com.posadvance.platform.admin.internal.web.ApiProblem;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.Signature;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class BootstrapEvidenceValidatorTest {

    private static final Instant NOW = Instant.parse("2026-12-14T04:00:00Z");
    private static final Clock FIXED_CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    @Test
    void acceptsValidEd25519SignedApprovalAndFreshActivation(@TempDir Path tempDir) throws Exception {
        KeyPair ownerKeyPair = generateEd25519KeyPair();
        String targetUuid = UUID.randomUUID().toString();
        String approvalId = UUID.randomUUID().toString();
        var identity = verifiedIdentity(targetUuid, "admin.one@example.com", true, true, false);

        Path pubKeyFile = writePublicKeyPem(tempDir.resolve("owner.pub"), ownerKeyPair);
        Path approvalFile = writeSignedApproval(
                tempDir.resolve("approval.json"),
                ownerKeyPair.getPrivate(),
                "BanHangSo",
                "INITIAL_SYSTEM_ADMIN",
                targetUuid,
                "admin.one@example.com",
                "owner-approver",
                "ubuntu@ip-172-31-1-1",
                "OWNER-GRAD09B-01",
                approvalId,
                NOW.minusSeconds(60),
                NOW.plusSeconds(3600));
        Path activationFile = writeActivation(
                tempDir.resolve("activation.json"),
                "BanHangSo",
                "INITIAL_SYSTEM_ADMIN",
                targetUuid,
                "admin.one@example.com",
                NOW.minusSeconds(30));

        var pubKey = BootstrapEvidenceValidator.loadEd25519PublicKey(pubKeyFile);
        var bundle = BootstrapEvidenceValidator.validateFiles(
                "INITIAL_SYSTEM_ADMIN",
                identity,
                "ubuntu@ip-172-31-1-1",
                pubKey,
                approvalFile,
                activationFile,
                FIXED_CLOCK);

        assertEquals(64, bundle.approvalSha256().length());
        assertEquals(64, bundle.activationSha256().length());
        assertEquals("owner-approver", bundle.approvedBy());
        assertEquals("ubuntu@ip-172-31-1-1", bundle.authorizedOperator());
        assertEquals(approvalId, bundle.approvalId());
    }

    @Test
    void rejectsForgedTamperedWrongKeyWrongOperatorAndExpiredApproval(@TempDir Path tempDir) throws Exception {
        KeyPair ownerKeyPair = generateEd25519KeyPair();
        KeyPair attackerKeyPair = generateEd25519KeyPair();
        String targetUuid = UUID.randomUUID().toString();
        var identity = verifiedIdentity(targetUuid, "admin.one@example.com", true, true, false);
        Path activationFile = writeActivation(
                tempDir.resolve("activation.json"),
                "BanHangSo",
                "INITIAL_SYSTEM_ADMIN",
                targetUuid,
                "admin.one@example.com",
                NOW.minusSeconds(30));

        // 1. Ký bằng khóa giả (attackerKeyPair) -> 403 FORBIDDEN
        Path forgedFile = writeSignedApproval(
                tempDir.resolve("forged.json"),
                attackerKeyPair.getPrivate(),
                "BanHangSo",
                "INITIAL_SYSTEM_ADMIN",
                targetUuid,
                "admin.one@example.com",
                "owner-approver",
                "ubuntu@host",
                "REF-1",
                UUID.randomUUID().toString(),
                NOW.minusSeconds(60),
                NOW.plusSeconds(3600));
        var forgedEx = assertThrows(ApiProblem.class, () -> BootstrapEvidenceValidator.validateFiles(
                "INITIAL_SYSTEM_ADMIN", identity, "ubuntu@host", ownerKeyPair.getPublic(), forgedFile, activationFile, FIXED_CLOCK));
        assertEquals(403, forgedEx.status().value());

        // 2. Sửa trường decisionReference sau khi ký -> 403 FORBIDDEN
        Path validFile = writeSignedApproval(
                tempDir.resolve("valid.json"),
                ownerKeyPair.getPrivate(),
                "BanHangSo",
                "INITIAL_SYSTEM_ADMIN",
                targetUuid,
                "admin.one@example.com",
                "owner-approver",
                "ubuntu@host",
                "REF-ORIG",
                UUID.randomUUID().toString(),
                NOW.minusSeconds(60),
                NOW.plusSeconds(3600));
        Path tamperedFile = tempDir.resolve("tampered.json");
        Files.writeString(tamperedFile, Files.readString(validFile).replace("REF-ORIG", "REF-EDIT"));
        var tamperedEx = assertThrows(ApiProblem.class, () -> BootstrapEvidenceValidator.validateFiles(
                "INITIAL_SYSTEM_ADMIN", identity, "ubuntu@host", ownerKeyPair.getPublic(), tamperedFile, activationFile, FIXED_CLOCK));
        assertEquals(403, tamperedEx.status().value());

        // 3. Operator thực thi không khớp authorizedOperator đã ký -> 403 FORBIDDEN
        var wrongOpEx = assertThrows(ApiProblem.class, () -> BootstrapEvidenceValidator.validateFiles(
                "INITIAL_SYSTEM_ADMIN", identity, "rogue@host", ownerKeyPair.getPublic(), validFile, activationFile, FIXED_CLOCK));
        assertEquals(403, wrongOpEx.status().value());

        // 4. Approval đã hết hạn -> 409 CONFLICT
        Path expiredFile = writeSignedApproval(
                tempDir.resolve("expired.json"),
                ownerKeyPair.getPrivate(),
                "BanHangSo",
                "INITIAL_SYSTEM_ADMIN",
                targetUuid,
                "admin.one@example.com",
                "owner-approver",
                "ubuntu@host",
                "REF-EXP",
                UUID.randomUUID().toString(),
                NOW.minusSeconds(7200),
                NOW.minusSeconds(60));
        var expiredEx = assertThrows(ApiProblem.class, () -> BootstrapEvidenceValidator.validateFiles(
                "INITIAL_SYSTEM_ADMIN", identity, "ubuntu@host", ownerKeyPair.getPublic(), expiredFile, activationFile, FIXED_CLOCK));
        assertEquals(409, expiredEx.status().value());

        // 5. Tự phê duyệt -> 409 CONFLICT
        Path selfApproved = writeSignedApproval(
                tempDir.resolve("self.json"),
                ownerKeyPair.getPrivate(),
                "BanHangSo",
                "INITIAL_SYSTEM_ADMIN",
                targetUuid,
                "admin.one@example.com",
                "admin.one@example.com",
                "ubuntu@host",
                "REF-SELF",
                UUID.randomUUID().toString(),
                NOW.minusSeconds(60),
                NOW.plusSeconds(3600));
        var selfEx = assertThrows(ApiProblem.class, () -> BootstrapEvidenceValidator.validateFiles(
                "INITIAL_SYSTEM_ADMIN", identity, "ubuntu@host", ownerKeyPair.getPublic(), selfApproved, activationFile, FIXED_CLOCK));
        assertEquals(409, selfEx.status().value());
    }

    @Test
    void rejectsMissingStaffRoleOrRealmAdminPrivilege(@TempDir Path tempDir) throws Exception {
        KeyPair ownerKeyPair = generateEd25519KeyPair();
        String targetUuid = UUID.randomUUID().toString();
        Path approvalFile = writeSignedApproval(
                tempDir.resolve("approval.json"),
                ownerKeyPair.getPrivate(),
                "BanHangSo",
                "INITIAL_SYSTEM_ADMIN",
                targetUuid,
                "admin.one@example.com",
                "owner-approver",
                "ubuntu@host",
                "REF-1",
                UUID.randomUUID().toString(),
                NOW.minusSeconds(60),
                NOW.plusSeconds(3600));
        Path activationFile = writeActivation(
                tempDir.resolve("activation.json"),
                "BanHangSo",
                "INITIAL_SYSTEM_ADMIN",
                targetUuid,
                "admin.one@example.com",
                NOW.minusSeconds(30));

        // Thiếu STAFF role -> 400
        var noStaff = verifiedIdentity(targetUuid, "admin.one@example.com", true, false, false);
        var noStaffEx = assertThrows(ApiProblem.class, () -> BootstrapEvidenceValidator.validateFiles(
                "INITIAL_SYSTEM_ADMIN", noStaff, "ubuntu@host", ownerKeyPair.getPublic(), approvalFile, activationFile, FIXED_CLOCK));
        assertEquals(400, noStaffEx.status().value());

        // Có realm-admin -> 409
        var realmAdmin = verifiedIdentity(targetUuid, "admin.one@example.com", true, true, true);
        var realmAdminEx = assertThrows(ApiProblem.class, () -> BootstrapEvidenceValidator.validateFiles(
                "INITIAL_SYSTEM_ADMIN", realmAdmin, "ubuntu@host", ownerKeyPair.getPublic(), approvalFile, activationFile, FIXED_CLOCK));
        assertEquals(409, realmAdminEx.status().value());
    }

    private static KeyPair generateEd25519KeyPair() throws Exception {
        return KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
    }

    private static Path writePublicKeyPem(Path file, KeyPair kp) throws Exception {
        String b64 = Base64.getMimeEncoder(64, "\n".getBytes(StandardCharsets.UTF_8))
                .encodeToString(kp.getPublic().getEncoded());
        Files.writeString(file, "-----BEGIN PUBLIC KEY-----\n" + b64 + "\n-----END PUBLIC KEY-----\n");
        return file;
    }

    private static Path writeSignedApproval(
            Path file,
            PrivateKey privateKey,
            String realm,
            String slotCode,
            String targetUuid,
            String targetEmail,
            String approvedBy,
            String authorizedOperator,
            String decisionRef,
            String approvalId,
            Instant approvedAt,
            Instant expiresAt) throws Exception {
        String payload = BootstrapEvidenceValidator.canonicalApprovalPayload(
                realm, slotCode, targetUuid, targetEmail, approvedBy, authorizedOperator,
                decisionRef, approvalId, approvedAt.toString(), expiresAt.toString());
        Signature signer = Signature.getInstance("Ed25519");
        signer.initSign(privateKey);
        signer.update(payload.getBytes(StandardCharsets.UTF_8));
        String sigB64 = Base64.getEncoder().encodeToString(signer.sign());

        String json = """
                {
                  "schemaVersion": "POSADVANCE_SYSTEM_BOOTSTRAP_V2",
                  "operation": "SYSTEM_BOOTSTRAP_CLAIM",
                  "realm": "%s",
                  "slotCode": "%s",
                  "targetKeycloakUserId": "%s",
                  "targetEmail": "%s",
                  "approvedBy": "%s",
                  "authorizedOperator": "%s",
                  "decisionReference": "%s",
                  "approvalId": "%s",
                  "approvedAt": "%s",
                  "expiresAt": "%s",
                  "signatureAlgorithm": "Ed25519",
                  "signature": "%s"
                }
                """.formatted(realm, slotCode, targetUuid, targetEmail, approvedBy, authorizedOperator,
                decisionRef, approvalId, approvedAt, expiresAt, sigB64);
        Files.writeString(file, json);
        return file;
    }

    private static Path writeActivation(
            Path file, String realm, String slotCode, String targetUuid, String targetEmail, Instant observedAt)
            throws Exception {
        String json = """
                {
                  "realm": "%s",
                  "slotCode": "%s",
                  "targetKeycloakUserId": "%s",
                  "targetEmail": "%s",
                  "verificationSource": "keycloak-banhangso-live-check",
                  "observedAt": "%s",
                  "verifiedEmailObserved": true,
                  "exactSystemRoleObserved": true,
                  "exactStaffRoleObserved": true
                }
                """.formatted(realm, slotCode, targetUuid, targetEmail, observedAt);
        Files.writeString(file, json);
        return file;
    }

    private static VerifiedBootstrapIdentity verifiedIdentity(
            String uuid, String email, boolean hasSystem, boolean hasStaff, boolean hasRealmAdmin) {
        return new VerifiedBootstrapIdentity(
                "BanHangSo", uuid, "admin.one", email, true, true, false, hasSystem, hasStaff, hasRealmAdmin);
    }
}
