package com.posadvance.platform.membership.internal.service.working;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.posadvance.platform.authorization.api.role.BusinessRoleQueryApi;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.context.MembershipDomain;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.ratelimit.RateLimit;
import com.posadvance.platform.common.security.RequirePermission;
import com.posadvance.platform.common.spi.NativeIdentityFenceApi;
import com.posadvance.platform.common.spi.ScopedPermissionApi;
import com.posadvance.platform.membership.internal.controller.member.WorkingRenewalController;
import com.posadvance.platform.membership.internal.dto.renewal.RenewalDecisionRequest;
import com.posadvance.platform.membership.internal.entity.MemberWorkingContext;
import com.posadvance.platform.membership.internal.entity.MemberWorkingHistory;
import com.posadvance.platform.membership.internal.entity.MemberWorkingRenewal;
import com.posadvance.platform.membership.internal.entity.Membership;
import com.posadvance.platform.membership.internal.enums.WorkingRenewalStatus;
import com.posadvance.platform.membership.internal.repository.MemberContextRepository;
import com.posadvance.platform.membership.internal.repository.working.MemberWorkingContextRepository;
import com.posadvance.platform.membership.internal.repository.working.MemberWorkingHistoryRepository;
import com.posadvance.platform.membership.internal.repository.working.MemberWorkingRenewalRepository;
import com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi;
import com.posadvance.platform.notification.api.NotificationApi;
import com.posadvance.platform.workflow.api.WorkflowSourceReconciliationApi;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.quality.Strictness;
import org.mockito.junit.jupiter.MockitoSettings;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.domain.PageImpl;
import org.springframework.http.HttpStatus;

/**
 * Commit 3/6 gia hạn WorkingContext: một đơn sống, sửa sau ký phải ký lại,
 * kỳ Không thời hạn/terminate bị chặn, hết hạn tự nhiên được gia hạn, member
 * tự ký không cần MEMBERSHIP_DIRECTORY, không duyệt chéo nhánh, người lập
 * không tự duyệt. Chưa chạy trong môi trường Muse (NOT_RUN).
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class WorkingRenewalContextTest {
    @Mock MemberWorkingRenewalRepository renewals;
    @Mock MemberWorkingContextRepository workings;
    @Mock MemberWorkingHistoryRepository histories;
    @Mock MemberContextRepository members;
    @Mock MemberWorkingWriteApiImpl writer;
    @Mock CurrentActorContextProvider actors;
    @Mock NativeIdentityFenceApi identities;
    @Mock ScopedPermissionApi permissions;
    @Mock NotificationApi notifications;
    @Mock ObjectProvider<WorkflowSourceReconciliationApi> workflow;
    @Mock BusinessRoleQueryApi roles;
    @Mock OrganizationBranchApi branches;
    @Mock EntityManager entityManager;
    @Spy ObjectMapper mapper = new ObjectMapper();

    @InjectMocks WorkingRenewalService service;

    private final LocalDate today = LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh"));

    private MemberWorkingContext work(String status, LocalDate start, LocalDate end) {
        return MemberWorkingContext.builder().workingId("work").memberId("member")
                .workingSpaceId("store-a").workingScope("STORE").memberType("STAFF").roleId("role")
                .workingStart(start).workingEnd(end).timeZoneId("Asia/Ho_Chi_Minh")
                .workingStatus(status).createdBy("creator").version(1L).build();
    }

    private Membership member(String status, String reason, String origin) {
        return new Membership("member", "staff-subject", null, null, "Nhân viên", null, null, null,
                status, reason, null, origin, null, null, 0L);
    }

    private CurrentActorContext actor(String scope, String membershipId, String merchantId,
            String storeId, String groupId) {
        return new CurrentActorContext(scope, membershipId + "-subject", membershipId, merchantId,
                "STAFF", MembershipDomain.MERCHANT, storeId, null, null, 1L, null, null,
                "realm", "ACTIVE", null, null, groupId, null, "manager-role");
    }

    @Test
    void liveStatusesExcludeTerminalStates() {
        // Một đơn sống/working_id; APPLIED/REJECTED/CANCELLED không chặn đơn mới.
        assertEquals(List.of(WorkingRenewalStatus.DRAFT, WorkingRenewalStatus.PENDING_SIGNATURE,
                WorkingRenewalStatus.PENDING_APPROVAL, WorkingRenewalStatus.APPROVED),
                WorkingRenewalService.LIVE_STATUSES);
        assertFalse(WorkingRenewalService.LIVE_STATUSES.contains(WorkingRenewalStatus.APPLIED));
        assertFalse(WorkingRenewalService.LIVE_STATUSES.contains(WorkingRenewalStatus.REJECTED));
        assertFalse(WorkingRenewalService.LIVE_STATUSES.contains(WorkingRenewalStatus.CANCELLED));
    }

    @Test
    void editAfterSigningClearsSignatureAndRequiresResign() {
        var work = work("WORKING", today.minusDays(30), today.plusDays(30));
        var renewal = new MemberWorkingRenewal(work, "creator");
        renewal.revise(today.plusDays(30), today.plusDays(90), "role", "kỳ mới");
        renewal.submit("signed-hash", Instant.now());
        renewal.sign(Instant.now());
        long signedRevision = renewal.getContentRevision();

        renewal.revise(today.plusDays(30), today.plusDays(120), "role", "sửa sau ký");

        assertEquals(WorkingRenewalStatus.DRAFT, renewal.getStatus());
        assertEquals(signedRevision + 1, renewal.getContentRevision());
        assertNull(renewal.getSignedAt());
        assertNull(renewal.getSignedRevision());
        assertNull(renewal.getContentHash());
    }

    @Test
    void unlimitedTermCannotBeRenewed() {
        var work = work("WORKING", today.minusDays(30), null);
        var ex = assertThrows(BusinessException.class,
                () -> service.validateRenewable(work, member("ACTIVE", null, null)));
        assertEquals(HttpStatus.CONFLICT, ex.getStatus());
    }

    @Test
    void terminatedTermCannotBeRenewed() {
        var work = work("INACTIVE", today.minusDays(60), today.plusDays(30));
        var ex = assertThrows(BusinessException.class,
                () -> service.validateRenewable(work, member("INACTIVE", "WORK_ENDED", "LIFECYCLE")));
        assertEquals(HttpStatus.CONFLICT, ex.getStatus());
    }

    @Test
    void naturallyExpiredTermCanBeRenewed() {
        var work = work("INACTIVE", today.minusDays(60), today.minusDays(1));
        when(histories.findByWorkingIdOrderByChangedAtDesc(eq("work"), any()))
                .thenReturn(new PageImpl<>(List.of(MemberWorkingHistory.builder()
                        .workingId("work").action("EXPIRE").build())));
        when(workings.findByMemberIdAndWorkingStatusIn(eq("member"), anyList()))
                .thenReturn(List.of());

        service.validateRenewable(work, member("INACTIVE", "WORK_ENDED", "LIFECYCLE"));
    }

    @Test
    void workingTermCanBeRenewedButPendingCannot() {
        service.validateRenewable(work("WORKING", today.minusDays(30), today.plusDays(30)),
                member("ACTIVE", null, null));
        assertThrows(BusinessException.class, () -> service.validateRenewable(
                work("PENDING", today.plusDays(10), today.plusDays(40)),
                member("ACTIVE", null, null)));
    }

    @Test
    void memberSelfServiceEndpointsDoNotRequireDirectoryPermission() throws Exception {
        var sign = WorkingRenewalController.class.getMethod("sign", String.class,
                RenewalDecisionRequest.class);
        var ownDetail = WorkingRenewalController.class.getMethod("ownDetail", String.class);
        assertNull(sign.getAnnotation(RequirePermission.class));
        assertNull(ownDetail.getAnnotation(RequirePermission.class));
        assertTrue(sign.getAnnotation(RateLimit.class) != null);
        assertTrue(ownDetail.getAnnotation(RateLimit.class) != null);
    }

    @Test
    void reviewerMustBeInBranchAndCreatorCannotSelfApprove() {
        var work = work("WORKING", today.minusDays(30), today.plusDays(30));
        var renewal = new MemberWorkingRenewal(work, "creator");
        renewal.revise(today.plusDays(30), today.plusDays(90), "role", "kỳ mới");
        when(workings.findByWorkingId("work")).thenReturn(Optional.of(work));
        when(permissions.allowed(any(), eq("STAFF_MANAGE"))).thenReturn(true);

        var creator = actor("STORE", "creator", "merchant-a", "store-a", "group");
        var siblingMerchantManager = actor("MERCHANT", "manager-b", "merchant-b", null, "group");
        var groupManager = actor("GROUP", "group-manager", null, null, "group");

        when(writer.targetBranch(siblingMerchantManager, "STORE", "store-a"))
                .thenThrow(new BusinessException("WORKING_ACCESS_DENIED", HttpStatus.FORBIDDEN));
        when(writer.targetBranch(groupManager, "STORE", "store-a"))
                .thenReturn(new OrganizationBranchApi.Branch("group", "merchant-a", "store-a"));

        // Người lập không phải reviewer đủ điều kiện (tự duyệt bị chặn,
        // trừ DEC-03 khi không còn quản lý khác trong nhánh).
        assertFalse(service.eligibleReviewer(renewal, creator));
        // Quản lý Merchant anh em không duyệt chéo nhánh.
        assertFalse(service.eligibleReviewer(renewal, siblingMerchantManager));
        // Quản lý Group trong nhánh duyệt được kỳ Store con.
        assertTrue(service.eligibleReviewer(renewal, groupManager));
    }

    @Test
    void managePermissionsAreRealSeededCodes() {
        assertEquals(List.of("STAFF_MANAGE", "MEMBER_MANAGE"),
                WorkingRenewalService.MANAGE_PERMISSIONS);
        assertTrue(WorkingRenewalService.READ_PERMISSIONS.contains("MEMBERSHIP_DIRECTORY"));
        assertFalse(WorkingRenewalService.MANAGE.contains("MEMBERSHIP_MANAGEMENT"));
    }
}
