package com.posadvance.platform.admin.internal.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.posadvance.platform.admin.api.AdminPorts;
import com.posadvance.platform.admin.internal.persistence.entity.AdminAuditEventEntity;
import com.posadvance.platform.admin.internal.persistence.entity.SystemMembershipEntity;
import com.posadvance.platform.admin.internal.persistence.repository.AdminAuditEventRepository;
import com.posadvance.platform.admin.internal.persistence.repository.SystemMembershipRepository;
import com.posadvance.platform.admin.internal.web.ApiProblem;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

/**
 * Đọc audit hệ thống: chỉ actor SYSTEM có permission hệ thống; lọc và phân
 * trang chuẩn trên nguồn audit do admin sở hữu.
 */
class SystemAuditReadTest {
    private final UUID membershipId = UUID.randomUUID();

    private SystemAccessGuard guardWithPermissions(List<String> granted) {
        ActorIdentity identity = mock(ActorIdentity.class);
        when(identity.userId()).thenReturn("system-user");
        SystemMembershipRepository memberships = mock(SystemMembershipRepository.class);
        SystemMembershipEntity membership = new SystemMembershipEntity();
        membership.setKeycloakUserId("system-user");
        membership.setStatus("ACTIVE");
        when(memberships.findById(membershipId)).thenReturn(Optional.of(membership));
        AdminPorts.AuthorizationPort authorization = mock(AdminPorts.AuthorizationPort.class);
        when(authorization.effectiveSystemPermissions("system-user", membershipId)).thenReturn(granted);
        return new SystemAccessGuard(identity, memberships, authorization);
    }

    @Test
    void systemActorWithCatalogueOrLegacyAuditPermissionPasses() {
        var permissions = List.of("SYSTEM_AUDIT_READ", "PLATFORM_AUDIT_VIEW");
        assertEquals(membershipId,
                guardWithPermissions(List.of("SYSTEM_AUDIT_READ"))
                        .requireAny("SYSTEM", membershipId, permissions, "AUDIT", null).membershipId());
        assertEquals(membershipId,
                guardWithPermissions(List.of("PLATFORM_AUDIT_VIEW"))
                        .requireAny("SYSTEM", membershipId, permissions, "AUDIT", null).membershipId());
    }

    @Test
    void nonSystemScopeOrMissingPermissionIsDenied() {
        var permissions = List.of("SYSTEM_AUDIT_READ", "PLATFORM_AUDIT_VIEW");
        assertThrows(ApiProblem.class, () -> guardWithPermissions(List.of("SYSTEM_AUDIT_READ"))
                .requireAny("MERCHANT", membershipId, permissions, "AUDIT", null));
        assertThrows(ApiProblem.class, () -> guardWithPermissions(List.of("PLATFORM_DASHBOARD_VIEW"))
                .requireAny("SYSTEM", membershipId, permissions, "AUDIT", null));
    }

    @Test
    void searchAppliesFiltersAndFilteredTotal() {
        AdminAuditEventRepository repository = mock(AdminAuditEventRepository.class);
        AdminAuditEventEntity event = new AdminAuditEventEntity();
        event.setId(UUID.randomUUID());
        event.setEventType("SYSTEM_MEMBERSHIP_CREATED");
        event.setActorUserId("system-user");
        event.setTargetType("SYSTEM_MEMBERSHIP");
        event.setTargetId("target-1");
        event.setCreatedAt(Instant.parse("2026-12-13T00:00:00Z"));
        Instant from = Instant.parse("2026-12-01T00:00:00Z");
        when(repository.search(eq("SYSTEM_MEMBERSHIP_CREATED"), isNull(), isNull(), eq(membershipId),
                eq(from), isNull(), eq(PageRequest.of(1, 30))))
                .thenReturn(new PageImpl<>(List.of(event), PageRequest.of(1, 30), 31));

        var page = new LocalAdminAuditService(repository).search(
                new LocalAdminAuditService.AuditFilter(
                        "SYSTEM_MEMBERSHIP_CREATED", null, null, membershipId, from, null),
                30, 30);

        assertEquals(31, page.total());
        assertEquals(1, page.items().size());
        assertEquals("SYSTEM_MEMBERSHIP_CREATED", page.items().get(0).eventType());
    }

    @Test
    void invalidPaginationAndTimeRangeAreRejectedBeforeQuery() {
        AdminAuditEventRepository repository = mock(AdminAuditEventRepository.class);
        var service = new LocalAdminAuditService(repository);
        assertThrows(ApiProblem.class, () -> service.list(0, 0));
        assertThrows(ApiProblem.class, () -> service.list(101, 0));
        assertThrows(ApiProblem.class, () -> service.list(30, 10));
        assertThrows(ApiProblem.class, () -> service.search(new LocalAdminAuditService.AuditFilter(
                null, null, null, null,
                Instant.parse("2026-12-13T00:00:00Z"), Instant.parse("2026-12-01T00:00:00Z")), 30, 0));
        verifyNoInteractions(repository);
    }
}
