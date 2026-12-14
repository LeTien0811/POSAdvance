package com.posadvance.platform.admin.internal.application;

import com.posadvance.platform.admin.api.AdminPorts;
import com.posadvance.platform.admin.internal.persistence.entity.SystemBootstrapSlotEntity;
import com.posadvance.platform.admin.internal.persistence.entity.SystemMembershipEntity;
import com.posadvance.platform.admin.internal.persistence.repository.SystemBootstrapSlotRepository;
import com.posadvance.platform.admin.internal.persistence.repository.SystemMembershipRepository;
import com.posadvance.platform.admin.internal.web.ApiProblem;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SystemBootstrapServiceTest {
    private static final String APPROVAL_HASH = "a".repeat(64);
    private static final String ACTIVATION_HASH = "b".repeat(64);

    private SystemBootstrapSlotRepository slots;
    private SystemMembershipRepository memberships;
    private AdminAuditWriter audit;
    private EntityManager entityManager;
    private AdminPorts.AuthorizationPort authorization;
    private SystemBootstrapService service;

    @BeforeEach
    void setUp() {
        slots = mock(SystemBootstrapSlotRepository.class);
        memberships = mock(SystemMembershipRepository.class);
        audit = mock(AdminAuditWriter.class);
        entityManager = mock(EntityManager.class);
        authorization = mock(AdminPorts.AuthorizationPort.class);
        Query guardQuery = mock(Query.class);
        when(entityManager.createNativeQuery(anyString())).thenReturn(guardQuery);
        when(guardQuery.getSingleResult()).thenReturn(1);
        when(memberships.saveAndFlush(any(SystemMembershipEntity.class)))
                .thenAnswer(inv -> inv.getArgument(0));
        when(slots.saveAndFlush(any(SystemBootstrapSlotEntity.class)))
                .thenAnswer(inv -> inv.getArgument(0));
        when(authorization.hasActiveSystemRole("SYSTEM_ADMIN")).thenReturn(true);
        when(authorization.hasActiveSystemRole("SYSTEM_AUDITOR")).thenReturn(true);
        service = new SystemBootstrapService(slots, memberships, audit, entityManager, authorization);
    }

    @Test
    void claimsAndAtomicallyClosesInitialAdminThenIndependentReviewerWithRoleAssignment() {
        String adminSub = UUID.randomUUID().toString();
        String reviewerSub = UUID.randomUUID().toString();
        var adminSlot = openSlot(SystemBootstrapService.SLOT_INITIAL_SYSTEM_ADMIN);
        var reviewerSlot = openSlot(SystemBootstrapService.SLOT_INITIAL_REVIEWER);

        when(slots.lockBySlotCode(SystemBootstrapService.SLOT_INITIAL_SYSTEM_ADMIN)).thenReturn(Optional.of(adminSlot));
        when(slots.lockBySlotCode(SystemBootstrapService.SLOT_INITIAL_REVIEWER)).thenReturn(Optional.of(reviewerSlot));
        when(slots.existsByClaimedSubject(anyString())).thenReturn(false);
        when(memberships.findByKeycloakUserId(anyString())).thenReturn(Optional.empty());

        // Reviewer trước khi Admin đóng slot phải bị từ chối 409
        var prematureReviewer = assertThrows(ApiProblem.class, () -> service.claimAndCloseSlot(
                new SystemBootstrapService.BootstrapClaimCommand(
                        SystemBootstrapService.SLOT_INITIAL_REVIEWER,
                        reviewerSub,
                        "bootstrap-operator",
                        APPROVAL_HASH,
                        ACTIVATION_HASH,
                        true)));
        assertEquals(409, prematureReviewer.status().value());

        var adminReceipt = service.claimAndCloseSlot(new SystemBootstrapService.BootstrapClaimCommand(
                SystemBootstrapService.SLOT_INITIAL_SYSTEM_ADMIN,
                adminSub,
                "bootstrap-operator",
                APPROVAL_HASH,
                ACTIVATION_HASH,
                true));
        assertEquals("CLOSED", adminReceipt.state());
        assertEquals("SYSTEM_ADMIN", adminReceipt.membershipType());
        assertEquals("SYSTEM_ADMIN", adminReceipt.assignedRoleCode());
        assertEquals("CLOSED", adminSlot.getState());
        verify(authorization).assignInitialBootstrapSystemRole(
                eq(adminReceipt.membershipId()), eq("SYSTEM_ADMIN"), eq("bootstrap-operator"));

        // Thử lặp lại trên slot đã đóng phải bị từ chối 409
        var retryEx = assertThrows(ApiProblem.class, () -> service.claimAndCloseSlot(
                new SystemBootstrapService.BootstrapClaimCommand(
                        SystemBootstrapService.SLOT_INITIAL_SYSTEM_ADMIN,
                        UUID.randomUUID().toString(),
                        "bootstrap-operator",
                        APPROVAL_HASH,
                        ACTIVATION_HASH,
                        true)));
        assertEquals(409, retryEx.status().value());

        // Reviewer trùng subject với Admin phải bị từ chối 409
        var samePersonEx = assertThrows(ApiProblem.class, () -> service.claimAndCloseSlot(
                new SystemBootstrapService.BootstrapClaimCommand(
                        SystemBootstrapService.SLOT_INITIAL_REVIEWER,
                        adminSub,
                        "bootstrap-operator",
                        APPROVAL_HASH,
                        ACTIVATION_HASH,
                        true)));
        assertEquals(409, samePersonEx.status().value());

        // Reviewer độc lập khác subject thành công, được gán đúng SYSTEM_AUDITOR và đóng slot thứ hai
        var reviewerReceipt = service.claimAndCloseSlot(new SystemBootstrapService.BootstrapClaimCommand(
                SystemBootstrapService.SLOT_INITIAL_REVIEWER,
                reviewerSub,
                "bootstrap-operator",
                APPROVAL_HASH,
                ACTIVATION_HASH,
                true));
        assertEquals("CLOSED", reviewerReceipt.state());
        assertEquals("SYSTEM_AUDITOR", reviewerReceipt.membershipType());
        assertEquals("SYSTEM_AUDITOR", reviewerReceipt.assignedRoleCode());
        assertEquals("CLOSED", reviewerSlot.getState());
        verify(authorization).assignInitialBootstrapSystemRole(
                eq(reviewerReceipt.membershipId()), eq("SYSTEM_AUDITOR"), eq("bootstrap-operator"));
    }

    @Test
    void rejectsBootstrapWhenCanonicalSystemRoleCatalogIsMissing() {
        when(authorization.hasActiveSystemRole("SYSTEM_ADMIN")).thenReturn(false);
        var ex = assertThrows(ApiProblem.class, () -> service.claimAndCloseSlot(
                new SystemBootstrapService.BootstrapClaimCommand(
                        SystemBootstrapService.SLOT_INITIAL_SYSTEM_ADMIN,
                        UUID.randomUUID().toString(),
                        "bootstrap-operator",
                        APPROVAL_HASH,
                        ACTIVATION_HASH,
                        true)));
        assertEquals(409, ex.status().value());
        verify(memberships, never()).saveAndFlush(any());
        verify(authorization, never()).assignInitialBootstrapSystemRole(any(), anyString(), anyString());
    }

    @Test
    void rejectsBootstrapWithoutVerifiedEmailOrEvidenceHashes() {
        String adminSub = UUID.randomUUID().toString();
        var unverifiedEx = assertThrows(ApiProblem.class, () -> service.claimAndCloseSlot(
                new SystemBootstrapService.BootstrapClaimCommand(
                        SystemBootstrapService.SLOT_INITIAL_SYSTEM_ADMIN,
                        adminSub,
                        "bootstrap-operator",
                        APPROVAL_HASH,
                        ACTIVATION_HASH,
                        false)));
        assertEquals(400, unverifiedEx.status().value());

        var badHashEx = assertThrows(ApiProblem.class, () -> service.claimAndCloseSlot(
                new SystemBootstrapService.BootstrapClaimCommand(
                        SystemBootstrapService.SLOT_INITIAL_SYSTEM_ADMIN,
                        adminSub,
                        "bootstrap-operator",
                        "not-a-sha256",
                        ACTIVATION_HASH,
                        true)));
        assertEquals(400, badHashEx.status().value());

        verify(memberships, never()).saveAndFlush(any());
    }

    @Test
    void inspectStatusReportsSlotsAndRoleReadiness() {
        when(slots.findAll()).thenReturn(List.of(
                openSlot(SystemBootstrapService.SLOT_INITIAL_REVIEWER),
                openSlot(SystemBootstrapService.SLOT_INITIAL_SYSTEM_ADMIN)));
        when(memberships.countByMembershipTypeAndStatus("SYSTEM_ADMIN", "ACTIVE")).thenReturn(0L);
        when(memberships.countByMembershipTypeAndStatus("SYSTEM_AUDITOR", "ACTIVE")).thenReturn(0L);

        var status = service.inspectStatus();
        assertEquals(2, status.slots().size());
        assertEquals(SystemBootstrapService.SLOT_INITIAL_REVIEWER, status.slots().get(0).slotCode());
        assertEquals(SystemBootstrapService.SLOT_INITIAL_SYSTEM_ADMIN, status.slots().get(1).slotCode());
        assertTrue(status.systemAdminRoleReady());
        assertTrue(status.systemAuditorRoleReady());
    }

    private static SystemBootstrapSlotEntity openSlot(String code) {
        var slot = new SystemBootstrapSlotEntity();
        slot.setSlotCode(code);
        slot.setState("OPEN");
        return slot;
    }
}
