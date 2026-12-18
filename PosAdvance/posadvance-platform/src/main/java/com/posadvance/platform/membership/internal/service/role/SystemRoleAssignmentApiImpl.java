package com.posadvance.platform.membership.internal.service.role;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.membership.api.memberRole.SystemRoleAssignmentApi;
import com.posadvance.platform.membership.internal.entity.MembershipRolesAssignment;
import com.posadvance.platform.membership.internal.repository.role.MemberRoleRepository;
import java.time.LocalDateTime;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Triển khai liên kết SystemMembership–System Role trên bảng liên kết do
 * Membership sở hữu, dùng domain SYSTEM và workAssignmentId là chính
 * SystemMembership để tách hẳn khỏi phân công Group/Merchant/Store của cùng
 * một danh tính (không hợp nhất quyền hai ngữ cảnh, DEC-02/21).
 */
@Service
@RequiredArgsConstructor
public class SystemRoleAssignmentApiImpl implements SystemRoleAssignmentApi {

    private static final String DOMAIN = "SYSTEM";

    private final MemberRoleRepository assignments;

    private static String required(String value) {
        if (value == null || value.isBlank()) {
            throw new BusinessException("SYSTEM_ROLE_ASSIGNMENT_INVALID", HttpStatus.BAD_REQUEST);
        }
        return value.trim();
    }

    private List<MembershipRolesAssignment> lockedLinks(String systemMembershipId) {
        return assignments.lockForWorkAssignment(systemMembershipId, systemMembershipId, DOMAIN);
    }

    @Override
    @Transactional(readOnly = true)
    public List<String> activeRoleIds(String systemMembershipId) {
        String membershipId = required(systemMembershipId);
        return assignments.findActiveForWorkAssignment(membershipId, membershipId, DOMAIN).stream()
                .map(MembershipRolesAssignment::getRoleId)
                .distinct()
                .toList();
    }

    @Override
    @Transactional
    public void assign(String systemMembershipId, String roleId, String assignedBy) {
        String membershipId = required(systemMembershipId);
        String targetRoleId = required(roleId);
        List<MembershipRolesAssignment> links = lockedLinks(membershipId);
        boolean alreadyActive = links.stream().anyMatch(link -> targetRoleId.equals(link.getRoleId())
                && "ACTIVE".equals(link.getStatus()) && link.getRevokedAt() == null);
        if (alreadyActive) {
            return; // Idempotent: retry provisioning không tạo liên kết trùng.
        }
        long nextRevision = links.stream()
                .map(MembershipRolesAssignment::getAssignmentRevision)
                .filter(java.util.Objects::nonNull)
                .mapToLong(Long::longValue).max().orElse(0L) + 1L;
        assignments.save(MembershipRolesAssignment.builder()
                .memberId(membershipId)
                .roleId(targetRoleId)
                .workAssignmentId(membershipId)
                .workAssignmentDomain(DOMAIN)
                .assignmentRevision(nextRevision)
                .assignedBy(required(assignedBy))
                .status("ACTIVE")
                .build());
    }

    @Override
    @Transactional
    public void revoke(String systemMembershipId, String roleId, String revokedBy) {
        String membershipId = required(systemMembershipId);
        String targetRoleId = required(roleId);
        for (MembershipRolesAssignment link : lockedLinks(membershipId)) {
            if (targetRoleId.equals(link.getRoleId()) && "ACTIVE".equals(link.getStatus())
                    && link.getRevokedAt() == null) {
                link.setStatus("REVOKED");
                link.setRevokedAt(LocalDateTime.now());
                link.setRevokedBy(required(revokedBy));
                assignments.save(link);
            }
        }
        // Không có liên kết ACTIVE: coi như đã thu hồi (idempotent).
    }

    @Override
    @Transactional(readOnly = true)
    public long countActiveAssignments(String roleId) {
        String targetRoleId = required(roleId);
        return assignments.findActiveByRole(targetRoleId).stream()
                .filter(link -> DOMAIN.equals(link.getWorkAssignmentDomain()))
                .map(MembershipRolesAssignment::getMemberId)
                .distinct()
                .count();
    }

    @Override
    @Transactional(readOnly = true)
    public java.util.List<String> listActiveAssignmentMemberIds(String roleId) {
        String targetRoleId = required(roleId);
        return assignments.findActiveByRole(targetRoleId).stream()
                .filter(link -> DOMAIN.equals(link.getWorkAssignmentDomain()))
                .map(MembershipRolesAssignment::getMemberId)
                .distinct().sorted().toList();
    }

    @Override
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public long replaceAssignments(String fromRoleId, String toRoleId, String actor) {
        String from = required(fromRoleId);
        String to = required(toRoleId);
        String by = required(actor);
        long moved = 0;
        for (String memberId : listActiveAssignmentMemberIds(from)) {
            // Khóa liên kết của member theo thứ tự memberId tăng dần.
            List<MembershipRolesAssignment> links = lockedLinks(memberId);
            boolean hasTarget = links.stream().anyMatch(link -> to.equals(link.getRoleId())
                    && "ACTIVE".equals(link.getStatus()) && link.getRevokedAt() == null);
            for (MembershipRolesAssignment link : links) {
                if (from.equals(link.getRoleId()) && "ACTIVE".equals(link.getStatus())
                        && link.getRevokedAt() == null) {
                    if (hasTarget) {
                        link.setStatus("REVOKED");
                        link.setRevokedAt(LocalDateTime.now());
                        link.setRevokedBy(by);
                    } else {
                        link.setRoleId(to);
                        link.setAssignedBy(by);
                        hasTarget = true;
                    }
                    assignments.save(link);
                    moved++;
                }
            }
        }
        return moved;
    }
}
