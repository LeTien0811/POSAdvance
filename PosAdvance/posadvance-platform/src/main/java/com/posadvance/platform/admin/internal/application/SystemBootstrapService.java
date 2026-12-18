package com.posadvance.platform.admin.internal.application;

import com.posadvance.platform.admin.api.AdminPorts;
import com.posadvance.platform.admin.internal.persistence.entity.SystemBootstrapSlotEntity;
import com.posadvance.platform.admin.internal.persistence.entity.SystemMembershipEntity;
import com.posadvance.platform.admin.internal.persistence.repository.SystemBootstrapSlotRepository;
import com.posadvance.platform.admin.internal.persistence.repository.SystemMembershipRepository;
import com.posadvance.platform.admin.internal.web.ApiProblem;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Điều phối bootstrap có kiểm soát cho Initial System Administrator và
 * Independent Reviewer:
 * - Tắt mặc định (posadvance.system-bootstrap.enabled=false).
 * - Khóa toàn cục system_membership_guard + slot để đóng slot nguyên tử
 * (atomic), chống retry/đua tranh.
 * - Bắt buộc bằng chứng phê duyệt (approvalEvidenceHash) và bằng chứng kích
 * hoạt tài khoản đáng tin cậy
 * (activationEvidenceHash, đã xác minh email) trước khi ghi SystemMembership.
 * - Gán vai trò khởi tạo chuẩn (SYSTEM_ADMIN / SYSTEM_AUDITOR) trong cùng DB
 * transaction.
 * - Cấm tuyệt đối một cá nhân giữ cả hai vai trò Admin và Reviewer độc lập.
 */
@Service
@ConditionalOnProperty(name = "posadvance.system-bootstrap.enabled", havingValue = "true")
public class SystemBootstrapService {
    public static final String SLOT_INITIAL_SYSTEM_ADMIN = "INITIAL_SYSTEM_ADMIN";
    public static final String SLOT_INITIAL_REVIEWER = "INITIAL_REVIEWER";

    private static final Pattern SHA256_HEX = Pattern.compile("[0-9a-f]{64}");

    private final SystemBootstrapSlotRepository slots;
    private final SystemMembershipRepository memberships;
    private final AdminAuditWriter audit;
    private final EntityManager entityManager;
    private final AdminPorts.AuthorizationPort authorization;

    @Autowired
    public SystemBootstrapService(
            SystemBootstrapSlotRepository slots,
            SystemMembershipRepository memberships,
            AdminAuditWriter audit,
            EntityManager entityManager,
            AdminPorts.AuthorizationPort authorization) {
        this.slots = slots;
        this.memberships = memberships;
        this.audit = audit;
        this.entityManager = entityManager;
        this.authorization = authorization;
    }

    public record BootstrapClaimCommand(
            String slotCode,
            String targetKeycloakUserId,
            String operatorSubject,
            String approvalEvidenceHash,
            String activationEvidenceHash,
            boolean emailVerifiedProven) {
    }

    public record BootstrapClaimReceipt(
            String slotCode,
            String state,
            UUID membershipId,
            String membershipType,
            String assignedRoleCode,
            String claimedSubject,
            Instant closedAt) {
    }

    public record SlotSnapshot(
            String slotCode,
            String state,
            String claimedSubject,
            UUID claimedMembershipId,
            Instant closedAt) {
    }

    public record BootstrapStatus(
            List<SlotSnapshot> slots,
            long activeAdminCount,
            long activeAuditorCount,
            boolean systemAdminRoleReady,
            boolean systemAuditorRoleReady) {
    }

    @Transactional(readOnly = true)
    public BootstrapStatus inspectStatus() {
        List<SlotSnapshot> snapshots = slots.findAll().stream()
                .sorted(Comparator.comparing(SystemBootstrapSlotEntity::getSlotCode))
                .map(s -> new SlotSnapshot(
                        s.getSlotCode(),
                        s.getState(),
                        s.getClaimedSubject(),
                        s.getClaimedMembershipId(),
                        s.getClosedAt()))
                .toList();
        return new BootstrapStatus(
                snapshots,
                memberships.countByMembershipTypeAndStatus("SYSTEM_ADMIN", "ACTIVE"),
                memberships.countByMembershipTypeAndStatus("SYSTEM_AUDITOR", "ACTIVE"),
                authorization.hasActiveSystemRole("SYSTEM_ADMIN"),
                authorization.hasActiveSystemRole("SYSTEM_AUDITOR"));
    }

    @Transactional
    public BootstrapClaimReceipt claimAndCloseSlot(BootstrapClaimCommand command) {
        if (command == null || command.slotCode() == null) {
            throw ApiProblem.bad("Thiếu mã slot bootstrap");
        }
        String slotCode = command.slotCode().trim();
        if (!SLOT_INITIAL_SYSTEM_ADMIN.equals(slotCode) && !SLOT_INITIAL_REVIEWER.equals(slotCode)) {
            throw ApiProblem.bad("Mã slot bootstrap không hợp lệ");
        }
        String targetSubject = requireUuidSubject(command.targetKeycloakUserId(), "targetKeycloakUserId");
        String operatorSubject = requireNonBlank(command.operatorSubject(), "operatorSubject");
        String approvalHash = requireSha256(command.approvalEvidenceHash(), "approvalEvidenceHash");
        String activationHash = requireSha256(command.activationEvidenceHash(), "activationEvidenceHash");
        if (!command.emailVerifiedProven()) {
            throw ApiProblem.bad("Bắt buộc xác minh email và kích hoạt đáng tin cậy trước khi bootstrap");
        }

        String membershipType = SLOT_INITIAL_SYSTEM_ADMIN.equals(slotCode) ? "SYSTEM_ADMIN" : "SYSTEM_AUDITOR";
        if (!authorization.hasActiveSystemRole(membershipType)) {
            throw ApiProblem.conflict("Thiếu vai trò hệ thống chuẩn ACTIVE trong catalog: " + membershipType);
        }

        // Khóa nối tiếp toàn cục để bảo đảm đóng slot nguyên tử kể cả khi retry hoặc
        // gọi song song.
        lockSystemGuard();

        SystemBootstrapSlotEntity slot = slots.lockBySlotCode(slotCode)
                .orElseThrow(() -> ApiProblem.conflict("Không tìm thấy slot bootstrap: " + slotCode));
        if (!"OPEN".equals(slot.getState())) {
            throw ApiProblem.conflict("Slot bootstrap đã đóng: " + slotCode);
        }

        if (SLOT_INITIAL_REVIEWER.equals(slotCode)) {
            SystemBootstrapSlotEntity adminSlot = slots.lockBySlotCode(SLOT_INITIAL_SYSTEM_ADMIN)
                    .orElseThrow(() -> ApiProblem.conflict("Slot INITIAL_SYSTEM_ADMIN chưa tồn tại"));
            if (!"CLOSED".equals(adminSlot.getState()) || adminSlot.getClaimedSubject() == null) {
                throw ApiProblem.conflict("Phải hoàn tất INITIAL_SYSTEM_ADMIN trước khi cấp INITIAL_REVIEWER");
            }
            if (targetSubject.equals(adminSlot.getClaimedSubject())) {
                throw ApiProblem.conflict("Reviewer độc lập không được trùng danh tính với System Administrator");
            }
        }

        if (slots.existsByClaimedSubject(targetSubject)
                || memberships.findByKeycloakUserId(targetSubject).isPresent()) {
            throw ApiProblem.conflict("Danh tính mục tiêu đã tồn tại trong bootstrap hoặc SystemMembership");
        }

        Instant now = Instant.now();

        SystemMembershipEntity membership = new SystemMembershipEntity();
        membership.setId(UUID.randomUUID());
        membership.setKeycloakUserId(targetSubject);
        membership.setMembershipType(membershipType);
        membership.setStatus("ACTIVE");
        membership.setCreatedAt(now);
        membership.setUpdatedAt(now);
        membership.setCreatedBy(operatorSubject);
        membership.setUpdatedBy(operatorSubject);
        memberships.saveAndFlush(membership);

        // Gán vai trò SYSTEM_ADMIN hoặc SYSTEM_AUDITOR nguyên tử trong cùng transaction
        // để tránh tài khoản không có quyền.
        authorization.assignInitialBootstrapSystemRole(membership.getId(), membershipType, operatorSubject);

        slot.setState("CLOSED");
        slot.setClaimedSubject(targetSubject);
        slot.setClaimedMembershipId(membership.getId());
        slot.setApprovalEvidenceHash(approvalHash);
        slot.setActivationEvidenceHash(activationHash);
        slot.setClaimedAt(now);
        slot.setClosedAt(now);
        slots.saveAndFlush(slot);

        audit.record(
                new SystemAccessGuard.SystemActor(operatorSubject, membership.getId()),
                "SYSTEM_BOOTSTRAP_SLOT_CLOSED",
                "SYSTEM_BOOTSTRAP_SLOT",
                slotCode,
                "Closed " + slotCode + " for " + membershipType
                        + " with verified live Keycloak identity, role assignment and evidence hashes");

        return new BootstrapClaimReceipt(
                slotCode,
                slot.getState(),
                membership.getId(),
                membershipType,
                membershipType,
                targetSubject,
                now);
    }

    private void lockSystemGuard() {
        entityManager
                .createNativeQuery(
                        "SELECT guard_id FROM admin_schema.system_membership_guard WHERE guard_id=1 FOR UPDATE")
                .getSingleResult();
    }

    private static String requireUuidSubject(String raw, String field) {
        String value = requireNonBlank(raw, field);
        try {
            UUID.fromString(value);
            return value;
        } catch (IllegalArgumentException ex) {
            throw ApiProblem.bad(field + " phải là UUID hợp lệ");
        }
    }

    private static String requireSha256(String raw, String field) {
        String value = requireNonBlank(raw, field).toLowerCase();
        if (!SHA256_HEX.matcher(value).matches()) {
            throw ApiProblem.bad(field + " phải là SHA-256 hex 64 ký tự");
        }
        return value;
    }

    private static String requireNonBlank(String raw, String field) {
        if (raw == null || raw.isBlank()) {
            throw ApiProblem.bad("Thiếu trường bắt buộc: " + field);
        }
        return raw.trim();
    }
}
