package com.posadvance.platform.finance.internal.shift;

import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.MembershipDomain;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.spi.ScopedPermissionApi;
import com.posadvance.platform.membership.api.MemberContextApi;
import com.posadvance.platform.membership.api.working.WorkingContextView;
import com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class OperationalShiftServiceTest {
    private final MemberContextApi members = mock(MemberContextApi.class);
    private final OperationalShiftStore rows = mock(OperationalShiftStore.class);
    private final OrganizationBranchApi branches = mock(OrganizationBranchApi.class);
    private final ScopedPermissionApi permissions = mock(ScopedPermissionApi.class);
    private final CurrentActorContext staff = new CurrentActorContext("STORE", "subject", "member", "merchant",
            "MERCHANT_STAFF", MembershipDomain.MERCHANT, "store", null, null, 0L, null, null, "issuer",
            "ACTIVE", "binding", 0L, "group", "work", "role");
    private final OperationalShiftService service =
            new OperationalShiftService(() -> staff, members, branches, permissions, rows, null, null);

    private final Clock fixedClock = Clock.fixed(Instant.parse("2026-12-15T10:00:00Z"), ZoneOffset.UTC);

    @BeforeEach
    void configure() {
        ReflectionTestUtils.setField(service, "enforce", true);
        service.clock(fixedClock);
        var working = new WorkingContextView("work", "member", "store", "STORE", "STAFF",
                "role", null, null, null, "WORKING", 0L);
        when(members.lockCurrentWorking(staff)).thenReturn(Optional.of(working));
    }

    @Test
    void checksMerchantDomainStoreStaffForReadsAndFencedWrites() {
        assertFalse(service.allows(staff, "store", false));
        assertThrows(BusinessException.class, () -> service.fence("merchant", "store"));

        when(rows.current(staff, "store", false)).thenReturn(Optional.of(shift("OPEN")));
        when(rows.current(staff, "store", true)).thenReturn(Optional.of(shift("OPEN")));
        assertTrue(service.allows(staff, "store", false));
        assertDoesNotThrow(() -> service.fence("merchant", "store"));
        verify(rows, times(2)).current(staff, "store", true);
        assertThrows(BusinessException.class, () -> service.fence("merchant", "other-store"));
    }

    @Test
    void closingAndClosedRejectNewWorkButExplicitExemptionAllows() {
        for (String state : new String[] {"CLOSING", "CLOSED"}) {
            when(rows.current(staff, "store", false)).thenReturn(Optional.of(shift(state)));
            when(rows.current(staff, "store", true)).thenReturn(Optional.of(shift(state)));
            assertFalse(service.allows(staff, "store", false));
            assertThrows(BusinessException.class, () -> service.fence("merchant", "store"));
        }
        assertTrue(service.allows(staff, "store", true));
        when(permissions.allowed(staff, com.posadvance.platform.finance.api.shift.OperationalShiftGate.EXEMPT))
                .thenReturn(true);
        assertDoesNotThrow(() -> service.fence("merchant", "store"));
    }

    @Test
    void rejectsSelfManagementWithoutManagementGrant() {
        when(branches.findActiveStoreBranch("store"))
                .thenReturn(Optional.of(new OrganizationBranchApi.Branch("group", "merchant", "store")));
        assertThrows(BusinessException.class, () -> service.openShift(
                "store", "member", "MERCHANT", OffsetDateTime.ofInstant(fixedClock.instant().plusSeconds(3600), ZoneOffset.UTC)));
        assertThrows(BusinessException.class, () -> service.extendShift(
                "store", UUID.randomUUID(), 0, OffsetDateTime.ofInstant(fixedClock.instant().plusSeconds(7200), ZoneOffset.UTC), "Lý do", "ext-1"));
        assertThrows(BusinessException.class, () -> service.startClosing("store", UUID.randomUUID(), 0));
        verifyNoInteractions(rows);
    }

    @Test
    void enforcesAuthorizedUntilBoundaryFailClosedAtDeadlineAndForLegacyNullDeadline() {
        var working = new WorkingContextView("work", "member", "store", "STORE", "STAFF",
                "role", null, null, null, "WORKING", 0L);
        when(branches.findActiveStoreBranch("store"))
                .thenReturn(Optional.of(new OrganizationBranchApi.Branch("group", "merchant", "store")));
        when(members.findCurrentWorking(staff)).thenReturn(Optional.of(working));
        Instant now = fixedClock.instant();
        var atBoundary = new OperationalShiftStore.Shift(UUID.randomUUID(), "store", "member", "MERCHANT", "subject",
                "OPEN", "manager", OffsetDateTime.ofInstant(now.minusSeconds(3600), ZoneOffset.UTC),
                OffsetDateTime.ofInstant(now, ZoneOffset.UTC), null, null, null, null, null, 0L, "work", null);
        when(rows.current(staff, "store", false)).thenReturn(Optional.of(atBoundary));
        when(rows.current(staff, "store", true)).thenReturn(Optional.of(atBoundary));
        assertFalse(service.allows(staff, "store", false));
        assertEquals("OPERATIONAL_SHIFT_REQUIRED",
                assertThrows(BusinessException.class, () -> service.fence("merchant", "store")).getMessage());
        assertEquals("EXPIRED", service.own("store").effectiveStatus());

        var legacyNullDeadline = new OperationalShiftStore.Shift(UUID.randomUUID(), "store", "member", "MERCHANT", "subject",
                "OPEN", "manager", OffsetDateTime.ofInstant(now.minusSeconds(3600), ZoneOffset.UTC),
                null, null, null, null, null, null, 0L, "work", null);
        when(rows.current(staff, "store", false)).thenReturn(Optional.of(legacyNullDeadline));
        assertFalse(service.allows(staff, "store", false));
        var legacyStatus = service.own("store");
        assertEquals("EXPIRED", legacyStatus.effectiveStatus());
        assertEquals("SHIFT_DEADLINE_MISSING", legacyStatus.reason());

        var validShift = new OperationalShiftStore.Shift(UUID.randomUUID(), "store", "member", "MERCHANT", "subject",
                "OPEN", "manager", OffsetDateTime.ofInstant(now.minusSeconds(60), ZoneOffset.UTC),
                OffsetDateTime.ofInstant(now.plusSeconds(1), ZoneOffset.UTC), null, null, null, null, null, 0L, "work", null);
        when(rows.current(staff, "store", false)).thenReturn(Optional.of(validShift));
        when(rows.current(staff, "store", true)).thenReturn(Optional.of(validShift));
        assertTrue(service.allows(staff, "store", false));
        assertDoesNotThrow(() -> service.fence("merchant", "store"));
    }

    @Test
    void allowsManagerToExtendAndStartClosingExpiredShiftWithAudit() {
        var manager = new CurrentActorContext("STORE", "sub-mgr", "mem-mgr", "merchant",
                "MERCHANT_STAFF", MembershipDomain.MERCHANT, "store", null, null, 0L, null, null, "issuer",
                "ACTIVE", "binding", 0L, "group", "work-mgr", "role-mgr");
        var mgrWorking = new WorkingContextView("work-mgr", "mem-mgr", "store", "STORE", "STAFF",
                "role-mgr", null, null, null, "WORKING", 0L);
        var staffWorking = new WorkingContextView("work", "member", "store", "STORE", "STAFF",
                "role", null, null, null, "WORKING", 0L);
        var mgrService = new OperationalShiftService(() -> manager, members, branches, permissions, rows, null, null);
        mgrService.clock(fixedClock);
        when(branches.findActiveStoreBranch("store"))
                .thenReturn(Optional.of(new OrganizationBranchApi.Branch("group", "merchant", "store")));
        when(permissions.allowed(manager, com.posadvance.platform.finance.api.FinancePermissions.CASH_SHIFT_MANAGEMENT))
                .thenReturn(true);
        when(members.findCurrentWorking(manager)).thenReturn(Optional.of(mgrWorking));
        when(members.findWorkflowMembers("merchant", "store")).thenReturn(List.of(staff));
        when(members.lockWorkflowMember(staff)).thenReturn(staff);
        when(members.findWorkflowWorking(staff)).thenReturn(Optional.of(staffWorking));

        UUID shiftId = UUID.randomUUID();
        Instant now = fixedClock.instant();
        var expired = new OperationalShiftStore.Shift(shiftId, "store", "member", "MERCHANT", "subject",
                "OPEN", "sub-mgr", OffsetDateTime.ofInstant(now.minusSeconds(7200), ZoneOffset.UTC),
                OffsetDateTime.ofInstant(now.minusSeconds(60), ZoneOffset.UTC),
                null, null, null, null, null, 2L, "work", null);
        OffsetDateTime nextDeadline = OffsetDateTime.ofInstant(now.plusSeconds(3600), ZoneOffset.UTC);
        var extended = new OperationalShiftStore.Shift(shiftId, "store", "member", "MERCHANT", "subject",
                "OPEN", "sub-mgr", expired.openedAt(), nextDeadline,
                null, null, null, null, null, 3L, "work", null);
        when(rows.lock("merchant", "store", shiftId)).thenReturn(Optional.of(expired), Optional.of(extended));
        when(rows.extend(shiftId, nextDeadline, 2L)).thenReturn(true);

        var out = mgrService.extendShift("store", shiftId, 2L, nextDeadline, "Khách cuối giờ đông", "key-ext-1");
        assertEquals("OPEN", out.effectiveStatus());
        assertEquals(nextDeadline, out.authorizedUntil());
        verify(rows).insertExtensionAudit(argThat(a -> a.shiftId().equals(shiftId)
                && "Khách cuối giờ đông".equals(a.reason())
                && a.previousVersion() == 2L && a.newVersion() == 3L));

        // Cho phép startClosing ngay cả khi ca đã hết hạn (không bắt buộc gia hạn trước khi đóng).
        var closing = new OperationalShiftStore.Shift(shiftId, "store", "member", "MERCHANT", "subject",
                "CLOSING", "sub-mgr", expired.openedAt(), expired.authorizedUntil(),
                "sub-mgr", OffsetDateTime.ofInstant(now, ZoneOffset.UTC), null, null, null, 3L, "work", null);
        when(rows.lock("merchant", "store", shiftId)).thenReturn(Optional.of(expired), Optional.of(closing));
        assertEquals("CLOSING", mgrService.startClosing("store", shiftId, 2L).effectiveStatus());
    }

    @Test
    void preventsStaffBypassWhenSwitchingToMerchantContextAndAllowsOwnerWithoutStoreId() {
        var staffInMerchantView = new CurrentActorContext("MERCHANT", "subject", "member", "merchant",
                "MERCHANT_STAFF", MembershipDomain.MERCHANT, null, null, null, 0L, null, null, "issuer",
                "ACTIVE", "binding", 0L, "group", "work", "role");
        assertFalse(service.allows(staffInMerchantView, null, false));
        assertFalse(service.allows(staffInMerchantView, "store", false));

        var ownerInMerchantView = new CurrentActorContext("MERCHANT", "subject-owner", "owner-member", "merchant",
                "MERCHANT_OWNER", MembershipDomain.MERCHANT, null, null, null, 0L, null, null, "issuer",
                "ACTIVE", "binding", 0L, "group", "work-owner", "role-owner");
        assertTrue(service.allows(ownerInMerchantView, null, false));

        var workingOwner = new WorkingContextView("work-owner", "owner-member", null, "MERCHANT", "OWNER",
                "role-owner", null, null, null, "WORKING", 0L);
        var ownerService = new OperationalShiftService(() -> ownerInMerchantView, members, branches, permissions, rows, null, null);
        ReflectionTestUtils.setField(ownerService, "enforce", true);
        when(members.lockCurrentWorking(ownerInMerchantView)).thenReturn(Optional.of(workingOwner));
        when(branches.findActiveStoreBranch("store"))
                .thenReturn(Optional.of(new OrganizationBranchApi.Branch("group", "merchant", "store")));
        assertDoesNotThrow(() -> ownerService.fence("merchant", "store"));
    }

    @Test
    void allowsExemptManagerWithoutStoreIdWithinSameMerchantAndRejectsCrossTenantOrRevokedWorking() {
        var exemptManager = new CurrentActorContext("MERCHANT", "subject-mgr", "mgr-member", "merchant",
                "MERCHANT_MANAGER", MembershipDomain.MERCHANT, null, null, null, 0L, null, null, "issuer",
                "ACTIVE", "binding", 0L, "group", "work-mgr", "role-mgr");
        var mgrWorking = new WorkingContextView("work-mgr", "mgr-member", null, "MERCHANT", "MANAGER",
                "role-mgr", null, null, null, "WORKING", 0L);
        var mgrService = new OperationalShiftService(() -> exemptManager, members, branches, permissions, rows, null, null);
        ReflectionTestUtils.setField(mgrService, "enforce", true);
        when(members.lockCurrentWorking(exemptManager)).thenReturn(Optional.of(mgrWorking));
        when(permissions.allowed(exemptManager, com.posadvance.platform.finance.api.shift.OperationalShiftGate.EXEMPT))
                .thenReturn(true);
        when(branches.findActiveStoreBranch("store"))
                .thenReturn(Optional.of(new OrganizationBranchApi.Branch("group", "merchant", "store")));
        assertDoesNotThrow(() -> mgrService.fence("merchant", "store"));

        when(branches.findActiveStoreBranch("foreign-store"))
                .thenReturn(Optional.of(new OrganizationBranchApi.Branch("other-group", "other-merchant", "foreign-store")));
        assertThrows(BusinessException.class, () -> mgrService.fence("merchant", "foreign-store"));

        when(members.lockCurrentWorking(staff)).thenReturn(Optional.empty());
        when(rows.current(staff, "store", true)).thenReturn(Optional.of(shift("OPEN")));
        assertThrows(BusinessException.class, () -> service.fence("merchant", "store"));
    }

    private OperationalShiftStore.Shift shift(String state) {
        OffsetDateTime opened = OffsetDateTime.ofInstant(fixedClock.instant().minusSeconds(600), ZoneOffset.UTC);
        return new OperationalShiftStore.Shift(UUID.randomUUID(), "store", "member", "MERCHANT", "subject",
                state, "manager", opened, OffsetDateTime.ofInstant(fixedClock.instant().plusSeconds(3600), ZoneOffset.UTC),
                null, null, null, null, null, 0L, "work", null);
    }
}
