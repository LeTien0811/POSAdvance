package com.posadvance.platform.membership.internal.service.working;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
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

@ExtendWith(MockitoExtension.class)
class MemberWorkingTerminationTest {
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
    @Mock org.springframework.jdbc.core.JdbcTemplate jdbc;
    MemberWorkingWriteApiImpl service;
    Membership member;
    MemberWorkingContext work;

    @BeforeEach
    void setUp() {
        service = new MemberWorkingWriteApiImpl(workings, histories, members, actors, fence, authorization, roles,
                merchants, bindings, stores, branches, groups, entityManager,
                new ObjectMapper().registerModule(new JavaTimeModule()), null, null, roleAudit, jdbc);
        CurrentActorContext actor = new CurrentActorContext("MERCHANT", "manager-subject", "manager", "merchant",
                "MERCHANT_OWNER", MembershipDomain.MERCHANT, null, null, null, 1L, "assignment", 1L,
                "realm", "ACTIVE", null, null);
        member = new Membership("member", "staff-subject", null, null, null, null, null, null,
                "ACTIVE", null, null, null, null, null, 0L);
        work = MemberWorkingContext.builder().workingId("work").memberId("member").workingSpaceId("merchant")
                .workingScope("MERCHANT").memberType("STAFF").roleId("role")
                .workingStart(LocalDate.of(2026, 1, 1)).timeZoneId("Asia/Ho_Chi_Minh")
                .workingStatus("WORKING").createdBy("manager").version(0L).build();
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
        // Quyền quản lý kỳ thật đã seed; MEMBERSHIP_TERMINATION cũ không có seed.
        when(authorization.lockAndAuthorize("STAFF_MANAGE", null, "manager-subject"))
                .thenReturn(AuthorizationDecisionDto.permit("merchant", "manager", "MERCHANT_OWNER"));
        when(roles.findSummariesByIds(anyList())).thenReturn(Map.of("role",
                new BusinessRoleQueryApi.RoleDirectorySummary("role", "Nhân viên", "PRESET_STAFF", "MERCHANT")));
        when(workings.save(any(MemberWorkingContext.class))).thenAnswer(call -> call.getArgument(0));
        when(fence.withinUsers(anyList(), any())).thenAnswer(call -> ((Supplier<?>) call.getArgument(1)).get());
    }

    @Test
    void terminatingActiveWorkMakesMemberInactive() {
        service.terminateWorking("work", "end of employment");
        assertEquals("INACTIVE", work.getWorkingStatus());
        assertEquals("INACTIVE", member.status());
        assertEquals("WORK_ENDED", member.statusReason());
    }

    @Test
    void terminatingWorkPreservesExistingRestrictionReason() {
        member.status("INACTIVE").statusReason("MANAGER_SUSPENSION");
        service.terminateWorking("work", "end of employment");
        assertEquals("INACTIVE", work.getWorkingStatus());
        assertEquals("MANAGER_SUSPENSION", member.statusReason());
    }
}
