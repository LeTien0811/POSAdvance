package com.posadvance.platform.admin.internal.application;

import com.posadvance.platform.admin.api.AdminContracts.*;
import com.posadvance.platform.admin.api.SystemMembershipQueryApi;
import com.posadvance.platform.admin.internal.persistence.entity.SystemMembershipEntity;
import com.posadvance.platform.admin.internal.persistence.repository.SystemMembershipRepository;
import com.posadvance.platform.admin.api.AdminPorts.AuthorizationPort;
import com.posadvance.platform.admin.internal.web.ApiProblem;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;

import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.Instant;
import java.util.*;

@Service
@RequiredArgsConstructor
public class SystemMembershipService implements SystemMembershipQueryApi {
    private final SystemMembershipRepository repository;
    private final AdminAuditWriter audit;
    @Lazy
    private final AuthorizationPort authorization;
    private final EntityManager em;

    private static void requireType(String type) {
        if (!Set.of("SYSTEM_ADMIN", "SYSTEM_OPERATOR", "SYSTEM_AUDITOR", "SYSTEM_MANAGER").contains(type))
            throw ApiProblem.bad("Invalid System membershipType");
    }

    private SystemMembershipView view(SystemMembershipEntity e) {
        return new SystemMembershipView(e.getId(), e.getKeycloakUserId(), e.getMembershipType(), e.getStatus(),
                e.getRevision(), e.getCreatedAt());
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<SystemMembershipView> activeByMembershipId(UUID id) {
        if (id == null)
            return Optional.empty();
        return repository.findById(id).filter(e -> "ACTIVE".equals(e.getStatus())).map(this::view);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<SystemMembershipView> activeByKeycloakUserId(String userId) {
        if (userId == null || userId.isBlank())
            return Optional.empty();
        return repository.findByKeycloakUserId(userId).filter(e -> "ACTIVE".equals(e.getStatus())).map(this::view);
    }

    @Transactional(readOnly = true)
    public List<SystemMembershipView> all() {
        return repository.findAll().stream().map(this::view).toList();
    }

    @Transactional
    public SystemMembershipView create(CreateSystemMembership input, SystemAccessGuard.SystemActor actor) {
        if (input == null || input.keycloakUserId() == null || input.keycloakUserId().isBlank())
            throw ApiProblem.bad("Missing Keycloak user ID");
        requireType(input.membershipType());
        // A single global lock serializes changes to SystemMembership; avoids duplicate
        // provisioning races.
        lockSystemGuard();

        if (repository.findByKeycloakUserId(input.keycloakUserId().trim()).isPresent()) {
            throw ApiProblem.conflict("SystemMembership already exists");
        }

        Instant now = Instant.now();
        SystemMembershipEntity e = new SystemMembershipEntity();
        e.setId(UUID.randomUUID());
        e.setKeycloakUserId(input.keycloakUserId().trim());
        e.setMembershipType(input.membershipType());
        e.setStatus("ACTIVE");
        e.setCreatedAt(now);
        e.setUpdatedAt(now);
        e.setCreatedBy(actor.keycloakUserId());
        e.setUpdatedBy(actor.keycloakUserId());
        repository.saveAndFlush(e);
        audit.record(actor, "SYSTEM_MEMBERSHIP_CREATED", "SYSTEM_MEMBERSHIP", e.getId().toString(),
                "Provisioned without automatic role assignment");
        return view(e);
    }

    @Transactional
    public SystemMembershipView changeStatus(UUID id, ChangeMembershipStatus input,
            SystemAccessGuard.SystemActor actor) {
        if (input == null || !Set.of("ACTIVE", "INACTIVE").contains(input.status()))
            throw ApiProblem.bad("status must be ACTIVE or INACTIVE");
        if (input.reason() == null || input.reason().isBlank())
            throw ApiProblem.bad("Reason is required");
        lockSystemGuard();
        SystemMembershipEntity e = repository.findById(id)
                .orElseThrow(() -> ApiProblem.notFound("SystemMembership not found"));
        if (e.getRevision() != input.expectedRevision())
            throw ApiProblem.conflict("Stale revision");
        if ("ACTIVE".equals(e.getStatus()) && "INACTIVE".equals(input.status())) {
            if (actor.membershipId().equals(id))
                throw ApiProblem.conflict("Cannot deactivate your own active SystemMembership");
            // Chỉ SYSTEM_ADMIN mới ngừng dùng được membership SYSTEM_ADMIN,
            // admin cấp thấp hơn không khóa được người giữ quyền cao nhất.
            if ("SYSTEM_ADMIN".equals(e.getMembershipType())
                    && repository.findById(actor.membershipId())
                            .filter(a -> "SYSTEM_ADMIN".equals(a.getMembershipType())
                                    && "ACTIVE".equals(a.getStatus()))
                            .isEmpty())
                throw ApiProblem.denied();
            if ("SYSTEM_ADMIN".equals(e.getMembershipType())
                    && repository.countByMembershipTypeAndStatus("SYSTEM_ADMIN", "ACTIVE") <= 1)
                throw ApiProblem.conflict("Cannot deactivate last active SYSTEM_ADMIN membership");
        }
        if (!e.getStatus().equals(input.status())) {
            e.setStatus(input.status());
            e.setUpdatedAt(Instant.now());
            e.setUpdatedBy(actor.keycloakUserId());
            // Explicit flush makes JPA @Version reflect persisted revision before response
            // mapping.
            repository.flush();
            audit.record(actor, "SYSTEM_MEMBERSHIP_STATUS_CHANGED", "SYSTEM_MEMBERSHIP", id.toString(),
                    input.reason().trim());
        }
        return view(e);
    }

    public void assignRole(UUID membershipId, RoleChange input, SystemAccessGuard.SystemActor actor) {
        validateRoleRequest(input);
        if (actor.membershipId().equals(membershipId)) {
            throw ApiProblem.conflict("Cannot grant a System role to your own membership");
        }

        SystemMembershipEntity target = repository.findById(membershipId)
                .orElseThrow(() -> ApiProblem.notFound("SystemMembership not found"));

        if (!"ACTIVE".equals(target.getStatus())) {
            throw ApiProblem.conflict("Target SystemMembership not ACTIVE");
        }

        // Role assignment is OWNED BY Authorization. It MUST audit its own mutation and
        // enforce role grant ceiling.
        authorization.assignSystemRole(actor.keycloakUserId(), membershipId, input.roleCode(), input.reason());
    }

    public void revokeRole(UUID membershipId, RoleChange input, SystemAccessGuard.SystemActor actor) {
        validateRoleRequest(input);
        repository.findById(membershipId).orElseThrow(() -> ApiProblem.notFound("SystemMembership not found"));
        if (actor.membershipId().equals(membershipId)) {
            throw ApiProblem.conflict("Cannot self-revoke System role through AdminManager");
        }

        authorization.revokeSystemRole(actor.keycloakUserId(), membershipId, input.roleCode(), input.reason());
    }

    private static void validateRoleRequest(RoleChange request) {
        if (request == null || request.roleCode() == null || !request.roleCode().matches("[A-Z][A-Z0-9_]{2,63}")
                || request.reason() == null || request.reason().isBlank())
            throw ApiProblem.bad("Valid roleCode and reason required");
    }

    private void lockSystemGuard() {
        em.createNativeQuery("SELECT guard_id FROM admin_schema.system_membership_guard WHERE guard_id=1 FOR UPDATE")
                .getSingleResult();
    }
}
