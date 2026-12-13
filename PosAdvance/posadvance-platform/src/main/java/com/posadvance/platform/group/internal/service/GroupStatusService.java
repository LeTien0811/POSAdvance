package com.posadvance.platform.group.internal.service;

import com.posadvance.platform.admin.api.SystemGroupAuthorityApi;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.group.internal.entity.Group;
import com.posadvance.platform.group.internal.repository.GroupRepository;
import com.posadvance.platform.membership.api.MemberContextApi;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class GroupStatusService {
    public record Status(String groupId, String status, String suspensionSource, Instant suspendedAt, Long version) {}

    private final GroupRepository groups;
    private final MemberContextApi members;
    private final SystemGroupAuthorityApi system;
    private final JdbcTemplate jdbc;
    private final EntityManager entityManager;

    private Group lockGroup(String id) {
        var group = groups.lockById(id).orElseThrow(GroupStatusService::denied);
        entityManager.refresh(group, LockModeType.PESSIMISTIC_WRITE);
        return group;
    }

    @Transactional
    public Status change(String groupId, String next, Long version, String reason, UUID systemMembershipId) {
        if (groupId == null || groupId.isBlank() || reason == null || reason.isBlank() || reason.length() > 1000
                || !("ACTIVE".equals(next) || "INACTIVE".equals(next))) throw conflict();
        var group = lockGroup(groupId);
        boolean manager = systemMembershipId != null;
        String actor = manager ? system.requireGroupAuthority(systemMembershipId, SystemGroupAuthorityApi.STATUS, groupId)
                : members.lockAuthenticatedGroupOwnerForStatus(groupId);
        String actorType = manager ? "SYSTEM" : "OWNER";
        if (!Objects.equals(version, group.getVersion())) throw conflict();
        String previous = group.getStatus();
        String previousSource = group.getSuspensionSource();
        if ("ACTIVE".equals(previous) && "INACTIVE".equals(next)) {
            group.setSuspensionSource(actorType);
            group.setSuspendedBy(actor);
            group.setSuspensionReason(reason);
            group.setSuspendedAt(Instant.now());
        } else if ("INACTIVE".equals(previous) && "ACTIVE".equals(next)) {
            if (!canRecover(previousSource, manager)) throw denied();
            group.setSuspensionSource(null);
            group.setSuspendedBy(null);
            group.setSuspensionReason(null);
            group.setSuspendedAt(null);
        } else throw conflict();
        group.setStatus(next);
        groups.flush();
        jdbc.update("""
                INSERT INTO group_schema.group_status_audit
                    (audit_id, group_id, from_status, to_status, suspension_source, actor_type, actor_id, reason, occurred_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, CURRENT_TIMESTAMP)
                """, UUID.randomUUID(), groupId, previous, next,
                "INACTIVE".equals(next) ? actorType : previousSource, actorType, actor, reason);
        return view(group);
    }

    @Transactional
    public Status status(String groupId, UUID systemMembershipId) {
        var group = lockGroup(groupId);
        if (systemMembershipId == null) members.lockAuthenticatedGroupOwnerForStatus(groupId);
        else system.requireGroupAuthority(systemMembershipId, SystemGroupAuthorityApi.STATUS, groupId);
        return view(group);
    }

    @Transactional
    public Status salesAuthority(String groupId, UUID systemMembershipId) {
        system.requireGroupAuthority(systemMembershipId, SystemGroupAuthorityApi.SALES_READ, groupId);
        return view(groups.findById(groupId).orElseThrow(GroupStatusService::denied));
    }

    static boolean canRecover(String source, boolean systemManager) {
        return "OWNER".equals(source) || (systemManager && "SYSTEM".equals(source));
    }

    private static Status view(Group group) {
        return new Status(group.getGroupId(), group.getStatus(), group.getSuspensionSource(),
                group.getSuspendedAt(), group.getVersion());
    }

    private static BusinessException denied() {
        return new BusinessException("GROUP_STATUS_ACCESS_DENIED", HttpStatus.FORBIDDEN);
    }

    private static BusinessException conflict() {
        return new BusinessException("GROUP_STATUS_CONFLICT", HttpStatus.CONFLICT);
    }
}
