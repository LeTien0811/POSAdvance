package com.posadvance.platform.admin.internal.application;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.posadvance.platform.admin.internal.web.ApiProblem;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.ExitCodeGenerator;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.condition.ConditionalOnNotWebApplication;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.stereotype.Component;

/**
 * Công cụ CLI one-shot dành riêng cho authorized infrastructure operator chạy ở chế độ
 * {@code --spring.main.web-application-type=none} cùng {@code --posadvance.system-bootstrap.enabled=true}.
 * Tuyệt đối không mở HTTP endpoint công khai và không kích hoạt trong tiến trình web runtime.
 */
@Component
@ConditionalOnProperty(name = "posadvance.system-bootstrap.enabled", havingValue = "true")
@ConditionalOnNotWebApplication
public class SystemBootstrapCliRunner implements ApplicationRunner, ExitCodeGenerator {

    private final SystemBootstrapService bootstrapService;
    private final SystemBootstrapIdentityVerifier identityVerifier;
    private final ConfigurableApplicationContext applicationContext;
    private final ObjectMapper objectMapper;
    private int exitCode = 0;

    public SystemBootstrapCliRunner(
            SystemBootstrapService bootstrapService,
            SystemBootstrapIdentityVerifier identityVerifier,
            ConfigurableApplicationContext applicationContext) {
        this.bootstrapService = bootstrapService;
        this.identityVerifier = identityVerifier;
        this.applicationContext = applicationContext;
        this.objectMapper = new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
                .enable(SerializationFeature.INDENT_OUTPUT);
    }

    @Override
    public int getExitCode() {
        return exitCode;
    }

    @Override
    public void run(ApplicationArguments args) {
        String action = option(args, "posadvance.system-bootstrap.cli-action");
        if (action == null || action.isBlank()) {
            return;
        }
        try {
            switch (action.trim().toLowerCase()) {
                case "status" -> handleStatus();
                case "verify" -> handleVerify(args);
                case "claim" -> handleClaim(args);
                default -> fail(400, "INVALID_ACTION", "Hành động CLI không hợp lệ: " + action);
            }
        } catch (ApiProblem problem) {
            fail(problem.status().value(), problem.code(), problem.getMessage());
        } catch (Exception ex) {
            fail(500, "BOOTSTRAP_CLI_ERROR", ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage());
        } finally {
            String autoExit = option(args, "posadvance.system-bootstrap.cli-exit");
            if ("true".equalsIgnoreCase(autoExit) && applicationContext != null) {
                int code = SpringApplication.exit(applicationContext, () -> exitCode);
                System.exit(code);
            }
        }
    }

    private void handleStatus() throws Exception {
        SystemBootstrapService.BootstrapStatus status = bootstrapService.inspectStatus();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("action", "status");
        out.put("ok", true);
        out.put("bootstrapStatus", status);
        System.out.println(objectMapper.writeValueAsString(out));
    }

    private void handleVerify(ApplicationArguments args) throws Exception {
        String slot = requireOption(args, "posadvance.system-bootstrap.slot");
        String targetUserId = requireOption(args, "posadvance.system-bootstrap.target-user-id");
        String operator = option(args, "posadvance.system-bootstrap.operator");
        // Mức 1: operator có quyền truy cập Keycloak Admin + terminal là tin cậy;
        // evidence ký số là tuỳ chọn, chỉ verify khi truyền đủ 3 file.
        var liveIdentity = identityVerifier.verifyLiveIdentity(targetUserId);
        var evidence = validateEvidenceIfPresent(args, slot, liveIdentity, operator);
        // 3. Kiểm tra trạng thái slot & role catalog (chỉ đọc, không ghi DB).
        var status = bootstrapService.inspectStatus();

        boolean slotOpen = status.slots().stream()
                .anyMatch(s -> slot.equals(s.slotCode()) && "OPEN".equals(s.state()));
        String requiredRole = SystemBootstrapService.SLOT_INITIAL_SYSTEM_ADMIN.equals(slot)
                ? "SYSTEM_ADMIN"
                : "SYSTEM_AUDITOR";
        boolean roleReady = "SYSTEM_ADMIN".equals(requiredRole)
                ? status.systemAdminRoleReady()
                : status.systemAuditorRoleReady();

        if (!slotOpen) {
            throw ApiProblem.conflict("Slot bootstrap không ở trạng thái OPEN: " + slot);
        }
        if (!roleReady) {
            throw ApiProblem.conflict("Vai trò hệ thống chuẩn chưa sẵn sàng trong catalog: " + requiredRole);
        }

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("action", "verify");
        out.put("ok", true);
        out.put("slotCode", slot);
        out.put("targetKeycloakUserId", liveIdentity.keycloakUserId());
        out.put("username", liveIdentity.username());
        out.put("enabled", liveIdentity.enabled());
        out.put("emailVerified", liveIdentity.emailVerified());
        out.put("exactSystemRoleAssigned", liveIdentity.exactSystemRoleAssigned());
        out.put("exactStaffRoleAssigned", liveIdentity.exactStaffRoleAssigned());
        out.put("realmAdminRoleAssigned", liveIdentity.realmAdminRoleAssigned());
        out.put("requiredSystemRoleReady", true);
        out.put("approvalId", evidence == null ? null : evidence.approvalId());
        out.put("authorizedOperator", evidence == null ? operator : evidence.authorizedOperator());
        out.put("approvalEvidenceSha256", evidence == null ? localHash(slot, liveIdentity.keycloakUserId(), operator) : evidence.approvalSha256());
        out.put("activationEvidenceSha256", evidence == null ? localHash(slot, operator, liveIdentity.keycloakUserId()) : evidence.activationSha256());
        out.put("decisionReference", evidence == null ? "OPERATOR_CLI_CLAIM" : evidence.decisionReference());
        System.out.println(objectMapper.writeValueAsString(out));
    }

    private void handleClaim(ApplicationArguments args) throws Exception {
        String slot = requireOption(args, "posadvance.system-bootstrap.slot");
        String targetUserId = requireOption(args, "posadvance.system-bootstrap.target-user-id");
        String operator = requireOption(args, "posadvance.system-bootstrap.operator");
        var liveIdentity = identityVerifier.verifyLiveIdentity(targetUserId);
        var evidence = validateEvidenceIfPresent(args, slot, liveIdentity, operator);

        // 3. Thực thi đóng slot nguyên tử + tạo SystemMembership ACTIVE + gán vai trò chuẩn + ghi audit.
        var receipt = bootstrapService.claimAndCloseSlot(new SystemBootstrapService.BootstrapClaimCommand(
                slot,
                liveIdentity.keycloakUserId(),
                operator,
                evidence == null ? localHash(slot, liveIdentity.keycloakUserId(), operator) : evidence.approvalSha256(),
                evidence == null ? localHash(slot, operator, liveIdentity.keycloakUserId()) : evidence.activationSha256(),
                liveIdentity.emailVerified()));

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("action", "claim");
        out.put("ok", true);
        out.put("receipt", receipt);
        out.put("approvalEvidenceSha256", evidence == null ? localHash(slot, liveIdentity.keycloakUserId(), operator) : evidence.approvalSha256());
        out.put("activationEvidenceSha256", evidence == null ? localHash(slot, operator, liveIdentity.keycloakUserId()) : evidence.activationSha256());
        out.put("decisionReference", evidence == null ? "OPERATOR_CLI_CLAIM" : evidence.decisionReference());
        System.out.println(objectMapper.writeValueAsString(out));
    }


    private BootstrapEvidenceValidator.ValidatedEvidenceBundle validateEvidenceIfPresent(
            ApplicationArguments args, String slot,
            SystemBootstrapIdentityVerifier.VerifiedBootstrapIdentity liveIdentity, String operator) {
        String key = option(args, "posadvance.system-bootstrap.approver-public-key-file");
        String approval = option(args, "posadvance.system-bootstrap.approval-file");
        String activation = option(args, "posadvance.system-bootstrap.activation-file");
        if (key == null && approval == null && activation == null) return null;
        if (key == null || approval == null || activation == null) {
            throw ApiProblem.bad("Evidence tuỳ chọn phải truyền đủ 3 file hoặc không truyền file nào");
        }
        return BootstrapEvidenceValidator.validateFiles(slot, liveIdentity, operator,
                Path.of(key), Path.of(approval), Path.of(activation));
    }

    private static String localHash(String... parts) {
        try {
            var digest = java.security.MessageDigest.getInstance("SHA-256");
            return java.util.HexFormat.of().formatHex(
                    digest.digest(String.join(":", parts).getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static String option(ApplicationArguments args, String key) {
        var values = args.getOptionValues(key);
        if (values == null || values.isEmpty()) {
            return null;
        }
        return values.get(0);
    }

    private static String requireOption(ApplicationArguments args, String key) {
        String value = option(args, key);
        if (value == null || value.isBlank()) {
            throw ApiProblem.bad("Thiếu tham số bắt buộc: --" + key);
        }
        return value.trim();
    }

    private void fail(int httpStatus, String code, String message) {
        this.exitCode = 1;
        Map<String, Object> err = new LinkedHashMap<>();
        err.put("ok", false);
        err.put("status", httpStatus);
        err.put("code", code);
        err.put("message", message);
        try {
            System.err.println(objectMapper.writeValueAsString(err));
        } catch (Exception ignored) {
            System.err.println("{\"ok\":false,\"code\":\"" + code + "\"}");
        }
    }
}
