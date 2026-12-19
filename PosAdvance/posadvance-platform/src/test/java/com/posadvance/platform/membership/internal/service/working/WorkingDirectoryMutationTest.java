package com.posadvance.platform.membership.internal.service.working;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.posadvance.platform.authorization.api.AuthorizationApi;
import com.posadvance.platform.authorization.api.dto.authorization.AuthorizationDecisionDto;
import com.posadvance.platform.authorization.api.role.BusinessRoleQueryApi;
import com.posadvance.platform.authorization.api.role.RoleAuditWriteApi;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.context.MembershipDomain;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.spi.NativeIdentityFenceApi;
import com.posadvance.platform.group.api.GroupQueryApi;
import com.posadvance.platform.membership.internal.entity.MemberWorkingContext;
import com.posadvance.platform.membership.internal.entity.Membership;
import com.posadvance.platform.membership.internal.repository.MemberContextRepository;
import com.posadvance.platform.membership.internal.repository.working.MemberWorkingContextRepository;
import com.posadvance.platform.membership.internal.repository.working.MemberWorkingHistoryRepository;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;
import com.posadvance.platform.merchant.api.merchant.MerchantStoreAssignmentApi;
import com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi;
import com.posadvance.platform.store.api.StoreQueryApi;
import jakarta.persistence.EntityManager;
import java.time.LocalDate;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.quality.Strictness;
import org.mockito.junit.jupiter.MockitoSettings;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Commit 2 danh bạ kỳ làm việc: trạng thái hiệu lực, ranh giới sửa kỳ,
 * đổi role cho member ACTIVE, rào self/Owner, expectedVersion và sự kiện
 * REFRESH phiên. Chưa chạy trong môi trường Muse (NOT_RUN).
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class WorkingDirectoryMutationTest {
    @Mock MemberWorkingContextRepository workings;
    @Mock MemberWorkingHistoryRepository histories;
    @Mock MemberContextRepository members;
    @Mock CurrentActorContextProvider actors;
    @Mock NativeIdentityFenceApi fence;
    @Mock AuthorizationApi authorization;
    @Mock BusinessRoleQueryApi roles;
    @Mock MerchantQueryApi merchants;
    @Mock MerchantStoreAssignmentApi bindings;
    @Mock StoreQueryApi stores;
    @Mock OrganizationBranchApi branches;
    @Mock GroupQueryApi groups;
    @Mock EntityManager entityManager;
    @Mock RoleAuditWriteApi roleAudit;
    @Mock JdbcTemplate jdbc;

    MemberWorkingWriteApiImpl service;
    Membership member;
    MemberWorkingContext work;
    CurrentActorContext actor;

    @BeforeEach
    void setUp() {
        service = new MemberWorkingWriteApiImpl(workings, histories, members, actors, fence, authorization, roles,
                merchants, bindings, stores, branches, groups, entityManager,
                new ObjectMapper().registerModule(new JavaTimeModule()), null, null, roleAudit, jdbc);
        actor = new CurrentActorContext("MERCHANT", "manager-subject", "manager", "merchant",
                "MERCHANT_OWNER", MembershipDomain.MERCHANT, null, null, null, 1L, "assignment", 1L,
                "realm", "ACTIVE", null, null);
        member = new Membership("member", "staff-subject", null, null, "Nhân viên", null, null, null,
                "ACTIVE", null, null, null, null, null, 0L);
        work = MemberWorkingContext.builder().workingId("work").memberId("member").workingSpaceId("merchant")
                .workingScope("MERCHANT").memberType("STAFF").roleId("role-old")
                .workingStart(LocalDate.now().minusDays(30)).workingEnd(LocalDate.now().plusDays(30))
                .timeZoneId("Asia/Ho_Chi_Minh").workingStatus("WORKING").createdBy("manager").version(3L).build();
        when(actors.current()).thenReturn(actor);
        when(workings.findByWorkingId("work")).thenReturn(Optional.of(work));
        when(members.findById("member")).thenReturn(Optional.of(member));
        when(members.lockMember("member", "staff-subject")).thenReturn(Optional.of(member));
        when(members.lockMember("manager", "manager-subject")).thenReturn(Optional.of(new Membership(
                "manager", "manager-subject", null, null, null, null, null, null, "ACTIVE", null, null, null,
                null, null, 1L)));
        when(workings.lockById("work")).thenReturn(Optional.of(work));
        when(branches.findActiveMerchantBranch("merchant"))
                .thenReturn(Optional.of(new OrganizationBranchApi.Branch(null, "merchant", null)));
        when(merchants.findMerchantTimeZone("merchant")).thenReturn(Optional.of("Asia/Ho_Chi_Minh"));
        when(authorization.lockAndAuthorize(any(), any(), eq("manager-subject")))
                .thenReturn(AuthorizationDecisionDto.permit("merchant", "manager", "MERCHANT_OWNER"));
        when(roles.findSummariesByIds(anyList())).thenReturn(Map.of("role-old",
                new BusinessRoleQueryApi.RoleDirectorySummary("role-old", "Nhân viên", "PRESET_STAFF", "MERCHANT")));
        when(workings.save(any(MemberWorkingContext.class))).thenAnswer(call -> call.getArgument(0));
        when(fence.withinUsers(anyList(), any())).thenAnswer(call -> ((Supplier<?>) call.getArgument(1)).get());
    }

    @Test
    void effectiveStatusUsesHalfOpenTerm() {
        LocalDate start = LocalDate.of(2026, 1, 10);
        LocalDate end = LocalDate.of(2026, 2, 10);
        assertEquals("PENDING", WorkingTermPolicy.effectiveStatus("PENDING", start, end, start.minusDays(1)));
        assertEquals("WORKING", WorkingTermPolicy.effectiveStatus("PENDING", start, end, start));
        assertEquals("WORKING", WorkingTermPolicy.effectiveStatus("WORKING", start, end, end.minusDays(1)));
        // workingEnd là mốc loại trừ; scheduler chậm vẫn hiển thị đã kết thúc.
        assertEquals("INACTIVE", WorkingTermPolicy.effectiveStatus("WORKING", start, end, end));
        assertTrue(WorkingTermPolicy.overdue("WORKING", end, end));
        assertEquals("WORKING", WorkingTermPolicy.effectiveStatus("WORKING", start, null, end.plusYears(1)));
        assertEquals("Sắp bắt đầu", WorkingTermPolicy.effectiveStatusLabel("PENDING"));
        assertEquals("Đang làm việc", WorkingTermPolicy.effectiveStatusLabel("WORKING"));
        assertEquals("Đã kết thúc", WorkingTermPolicy.effectiveStatusLabel("INACTIVE"));
        assertEquals("Bị khóa", WorkingTermPolicy.membershipBadgeLabel("INACTIVE", null, "ADMIN_LOCK"));
        assertEquals("Đình chỉ",
                WorkingTermPolicy.membershipBadgeLabel("INACTIVE", "MANAGER_SUSPENSION", "LIFECYCLE"));
    }

    @Test
    void directTermEditOnlyShortens() {
        LocalDate today = LocalDate.of(2026, 1, 20);
        LocalDate start = LocalDate.of(2026, 1, 1);
        LocalDate end = LocalDate.of(2026, 3, 1);
        assertEquals("WORKING", WorkingTermPolicy.validateDirectTermEdit("WORKING", start, end,
                start, LocalDate.of(2026, 2, 1), today));
        BusinessException extend = assertThrows(BusinessException.class,
                () -> WorkingTermPolicy.validateDirectTermEdit("WORKING", start, end,
                        start, LocalDate.of(2026, 4, 1), today));
        assertEquals(HttpStatus.CONFLICT, extend.getStatus());
        assertEquals("WORKING_EXTENSION_REQUIRES_RENEWAL", extend.getErrorCode());
        assertThrows(BusinessException.class, () -> WorkingTermPolicy.validateDirectTermEdit(
                "WORKING", start, end, start, null, today));
        assertThrows(BusinessException.class, () -> WorkingTermPolicy.validateDirectTermEdit(
                "WORKING", start, end, start.plusDays(1), end, today));
        // PENDING chỉnh được ngày nhưng vẫn không kéo dài ngày kết thúc.
        LocalDate futureStart = LocalDate.of(2026, 2, 1);
        assertEquals("PENDING", WorkingTermPolicy.validateDirectTermEdit("PENDING", futureStart, end,
                futureStart.plusDays(7), end, today));
        assertThrows(BusinessException.class, () -> WorkingTermPolicy.validateDirectTermEdit(
                "PENDING", futureStart, end, futureStart, end.plusDays(30), today));
    }

    @Test
    void changeRoleRequiresActiveMemberAndRefreshesSession() {
        service.updateRole("work", "role-new", "Điều chuyển vị trí", 3L);
        assertEquals("role-new", work.getRoleId());
        verify(roles).lockRoleForWorkingChange("role-new", "member", "MERCHANT", "merchant");
        verify(roleAudit).recordMemberRoleChange("member", "role-new", "ROLE_ASSIGNMENT", "role-old", "role-new");
        // REFRESH qua outbox MB-05, không REVOKE để không đá phiên System.
        verify(jdbc).update(contains("'REFRESH'"), eq("staff-subject"), contains("working-role_assignment-work-"));
    }

    @Test
    void changeRoleBlockedWhenMemberInactive() {
        member.status("INACTIVE").statusReason("MANAGER_SUSPENSION").statusOrigin("LIFECYCLE");
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.updateRole("work", "role-new", "Lý do", 3L));
        assertEquals(HttpStatus.CONFLICT, ex.getStatus());
        assertEquals("role-old", work.getRoleId());
    }

    @Test
    void staleExpectedVersionConflicts() {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.terminateWorking("work", "Chấm dứt", 2L));
        assertEquals(HttpStatus.CONFLICT, ex.getStatus());
        assertEquals("WORKING_VERSION_CONFLICT", ex.getErrorCode());
        assertEquals("WORKING", work.getWorkingStatus());
    }

    @Test
    void ownerTargetIsProtected() {
        when(roles.findSummariesByIds(anyList())).thenReturn(Map.of("role-old",
                new BusinessRoleQueryApi.RoleDirectorySummary("role-old", "Chủ doanh nghiệp",
                        "V2_MERCHANT_OWNER", "MERCHANT")));
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.suspendMember("work", "Đình chỉ", 3L));
        assertEquals(HttpStatus.FORBIDDEN, ex.getStatus());
        assertEquals("ACTIVE", member.status());
    }

    @Test
    void selfActionIsForbidden() {
        CurrentActorContext self = new CurrentActorContext("MERCHANT", "staff-subject", "member", "merchant",
                "MERCHANT_STAFF", MembershipDomain.MERCHANT, null, null, null, 1L, "assignment", 1L,
                "realm", "ACTIVE", null, null);
        when(actors.current()).thenReturn(self);
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.terminateWorking("work", "Tự chấm dứt", 3L));
        assertEquals(HttpStatus.FORBIDDEN, ex.getStatus());
    }

    @Test
    void terminateEnqueuesRefreshNotRevoke() {
        service.terminateWorking("work", "Hết hợp đồng", 3L);
        assertEquals("INACTIVE", work.getWorkingStatus());
        assertFalse("ACTIVE".equals(member.status()));
        verify(jdbc).update(contains("'REFRESH'"), eq("staff-subject"), contains("working-membership_termination-work-"));
    }
}
