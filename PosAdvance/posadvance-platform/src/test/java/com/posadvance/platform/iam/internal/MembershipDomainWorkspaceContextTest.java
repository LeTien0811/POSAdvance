package com.posadvance.platform.iam.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.posadvance.platform.authorization.api.AuthorizationApi;
import com.posadvance.platform.authorization.api.dto.authorization.AuthorizationDecisionDto;
import com.posadvance.platform.authorization.api.dto.permission.PermissionsResponse;
import com.posadvance.platform.authorization.api.permission.PermissionQueryApi;
import com.posadvance.platform.authorization.api.permission.PermissionScope;
import com.posadvance.platform.authorization.api.role.BusinessRoleQueryApi;
import com.posadvance.platform.authorization.api.workspace.WorkspaceAccessApi;
import com.posadvance.platform.authorization.internal.controller.WorkspaceViewController;
import com.posadvance.platform.common.context.ApprovedExecutionActorApi;
import com.posadvance.platform.common.context.AuthenticatedIdentity;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.context.InvitationIdentityProvider;
import com.posadvance.platform.common.context.MembershipDomain;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.group.api.GroupQueryApi;
import com.posadvance.platform.group.api.GroupSummary;
import com.posadvance.platform.membership.api.MemberContextApi;
import com.posadvance.platform.membership.api.dto.MembershipDto;
import com.posadvance.platform.membership.api.membership.MemberQueryApi;
import com.posadvance.platform.membership.api.working.WorkingContextView;
import com.posadvance.platform.membership.internal.entity.MemberWorkingContext;
import com.posadvance.platform.membership.internal.entity.Membership;
import com.posadvance.platform.membership.internal.repository.MemberContextRepository;
import com.posadvance.platform.membership.internal.repository.invitation.InvitationQueryRepository;
import com.posadvance.platform.membership.internal.repository.working.MemberWorkingContextRepository;
import com.posadvance.platform.membership.internal.service.MemberContextApiImpl;
import com.posadvance.platform.membership.internal.service.onboarding.MemberOnboardingService;
import com.posadvance.platform.merchant.api.dto.MerchantStatus;
import com.posadvance.platform.merchant.api.dto.MerchantSummaryDto;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;
import com.posadvance.platform.merchant.api.merchant.MerchantStoreAssignmentApi;
import com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi;
import com.posadvance.platform.store.api.StoreQueryApi;
import com.posadvance.platform.store.api.dto.StoreStatus;
import com.posadvance.platform.store.api.dto.StoreSummaryDto;
import jakarta.persistence.EntityManager;
import java.lang.reflect.Field;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * Kiểm thử hồi quy BUG-IAM-009/010 cho contract MembershipDomain và phân giải WorkingContext:
 * CTX-01, CTX-02, CTX-03, CTX-04, CTX-07, CTX-08, CTX-09, CTX-13.
 */
class MembershipDomainWorkspaceContextTest {

    private static final String ISSUER = "https://auth.example.test/realms/BanHangSo";
    private static final String GROUP_ID = "grp-1";
    private static final String MERCHANT_ID = "mrc-1";
    private static final String FOREIGN_MERCHANT_ID = "mrc-foreign";
    private static final String STORE_ID = "str-assigned";
    private static final String OTHER_STORE_ID = "str-other";
    private static final String ROLE_ID = "role-staff-e2e";

    private MemberContextRepository memberRepo;
    private MemberWorkingContextRepository workingRepo;
    private GroupQueryApi groups;
    private OrganizationBranchApi branches;
    private MerchantQueryApi merchants;
    private MerchantStoreAssignmentApi bindings;
    private StoreQueryApi stores;
    private MemberContextApiImpl memberContext;
    private CurrentActorContextProviderImpl actorProvider;
    private MockHttpServletRequest request;

    @SuppressWarnings("unchecked")
    @BeforeEach
    void setUp() throws Exception {
        memberRepo = mock(MemberContextRepository.class);
        workingRepo = mock(MemberWorkingContextRepository.class);
        groups = mock(GroupQueryApi.class);
        branches = mock(OrganizationBranchApi.class);
        merchants = mock(MerchantQueryApi.class);
        bindings = mock(MerchantStoreAssignmentApi.class);
        stores = mock(StoreQueryApi.class);
        EntityManager em = mock(EntityManager.class);
        ObjectProvider<ApprovedExecutionActorApi> approvedActors = mock(ObjectProvider.class);
        when(approvedActors.getIfAvailable()).thenReturn(null);

        memberContext = new MemberContextApiImpl(
                memberRepo, workingRepo, groups, branches, merchants, bindings, stores, em, approvedActors,
                mock(com.posadvance.platform.membership.internal.accountstatus.SuspensionExpiryService.class));
        Field issuerField = MemberContextApiImpl.class.getDeclaredField("memberIssuer");
        issuerField.setAccessible(true);
        issuerField.set(memberContext, ISSUER);

        actorProvider = new CurrentActorContextProviderImpl(
                memberContext, approvedActors, mock(ObjectProvider.class));
        request = new MockHttpServletRequest();
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));

        when(branches.findActiveStoreBranch(STORE_ID))
                .thenReturn(Optional.of(new OrganizationBranchApi.Branch(GROUP_ID, MERCHANT_ID, STORE_ID)));
        when(branches.findActiveStoreBranch(OTHER_STORE_ID))
                .thenReturn(Optional.of(new OrganizationBranchApi.Branch(GROUP_ID, MERCHANT_ID, OTHER_STORE_ID)));
        when(branches.findActiveMerchantBranch(MERCHANT_ID))
                .thenReturn(Optional.of(new OrganizationBranchApi.Branch(GROUP_ID, MERCHANT_ID, null)));
        when(branches.findActiveMerchantBranch(FOREIGN_MERCHANT_ID))
                .thenReturn(Optional.of(new OrganizationBranchApi.Branch("grp-other", FOREIGN_MERCHANT_ID, null)));
        when(stores.findStatus(STORE_ID)).thenReturn(StoreStatus.ACTIVE);
        when(stores.findStatus(OTHER_STORE_ID)).thenReturn(StoreStatus.ACTIVE);
        when(bindings.findActiveAssignmentByStoreId(STORE_ID))
                .thenReturn(Optional.of(new MerchantStoreAssignmentApi.Binding("bind-1", MERCHANT_ID, STORE_ID, 1L)));
        when(bindings.findActiveAssignmentByStoreId(OTHER_STORE_ID))
                .thenReturn(Optional.of(new MerchantStoreAssignmentApi.Binding("bind-2", MERCHANT_ID, OTHER_STORE_ID, 1L)));
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    void ctx01_storeDomainStaffResolvesWithExplicitStoreDomainAndPublishesDomainInSessionAndViews() {
        authenticateAs("sub-store", "staff-qa02-1@example.test");
        stubMember("mem-store", "sub-store", "staff-qa02-1@example.test", "ACTIVE",
                working("wrk-store", "mem-store", STORE_ID, "STORE", "STAFF", ROLE_ID, "STORE"));

        request.addHeader("X-Membership-Domain", "STORE");
        request.addHeader("X-Membership-Id", "mem-store");
        request.addHeader("X-Merchant-Id", MERCHANT_ID);
        request.addHeader("X-Store-Id", STORE_ID);

        CurrentActorContext actor = actorProvider.current();
        assertEquals(MembershipDomain.STORE, actor.membershipDomain());
        assertEquals("STORE_STAFF", actor.membershipType());
        assertEquals("STORE", actor.membershipScope());
        assertEquals(MERCHANT_ID, actor.merchantId());
        assertEquals(STORE_ID, actor.storeId());

        // /api/v1/me công bố chính xác membershipDomain=STORE và storeId từ WorkingContext.
        var session = onboardingServiceFor(actor).currentSession();
        assertEquals("WORKSPACE_READY", session.getSessionStatus());
        assertEquals(1, session.getWorkspaces().size());
        assertEquals(MembershipDomain.STORE, session.getWorkspaces().getFirst().membershipDomain());
        assertEquals(STORE_ID, session.getWorkspaces().getFirst().storeId());

        // /api/v1/authorization/views công bố đúng storeId + membershipDomain + quyền STORE_OVERVIEW/POS_OPERATION.
        var views = workspaceViewControllerFor(actor).resolve(null);
        assertEquals(MembershipDomain.STORE, views.membershipDomain());
        assertEquals(STORE_ID, views.storeId());
        assertEquals("STORE", views.membershipScope());
        assertTrue(views.views().stream().anyMatch(v -> "STORE_OVERVIEW".equals(v.id())));
        assertTrue(views.views().stream().anyMatch(v -> "POS".equals(v.id()) && v.actions().contains("POS_OPERATION")));
    }

    @Test
    void ctx02_merchantDomainStaffWithStoreScopeResolvesWithMerchantDomainAndRejectsSpoofedStoreDomain() {
        authenticateAs("sub-mrc-store", "staff-qa02-fresh@example.test");
        stubMember("mem-mrc-store", "sub-mrc-store", "staff-qa02-fresh@example.test", "ACTIVE",
                working("wrk-mrc-store", "mem-mrc-store", STORE_ID, "STORE", "STAFF", ROLE_ID, "MERCHANT"));

        request.addHeader("X-Membership-Domain", "MERCHANT");
        request.addHeader("X-Membership-Id", "mem-mrc-store");
        request.addHeader("X-Merchant-Id", MERCHANT_ID);

        CurrentActorContext actor = actorProvider.current();
        assertEquals(MembershipDomain.MERCHANT, actor.membershipDomain());
        assertEquals("MERCHANT_STAFF", actor.membershipType());
        assertEquals("STORE", actor.membershipScope());
        assertEquals(STORE_ID, actor.storeId());

        var session = onboardingServiceFor(actor).currentSession();
        assertEquals(MembershipDomain.MERCHANT, session.getWorkspaces().getFirst().membershipDomain());
        assertEquals(STORE_ID, session.getWorkspaces().getFirst().storeId());

        // CTX-07: Gửi giả mạo X-Membership-Domain=STORE cho nhân viên MERCHANT-domain phải bị từ chối.
        resetRequest();
        request.addHeader("X-Membership-Domain", "STORE");
        request.addHeader("X-Merchant-Id", MERCHANT_ID);
        BusinessException ex = assertThrows(BusinessException.class, actorProvider::current);
        assertEquals("USER_CONTEXT_NOT_FOUND", ex.getMessage());
    }

    @Test
    void ctx03_groupOwnerResolvesGroupAndMerchantContextButRejectsForgedStoreDomain() {
        authenticateAs("sub-owner", "owner@example.test");
        when(groups.findById(GROUP_ID))
                .thenReturn(Optional.of(new GroupSummary(GROUP_ID, "Group 1", "Asia/Ho_Chi_Minh", "ACTIVE", 1L)));
        stubMember("mem-owner", "sub-owner", "owner@example.test", "ACTIVE",
                working("wrk-owner", "mem-owner", GROUP_ID, "GROUP", "OWNER", "role-group-owner", null));

        request.addHeader("X-Membership-Domain", "GROUP");
        request.addHeader("X-Merchant-Id", MERCHANT_ID);
        CurrentActorContext actor = actorProvider.current();
        assertEquals(MembershipDomain.GROUP, actor.membershipDomain());
        assertEquals("GROUP_OWNER", actor.membershipType());
        assertEquals(MERCHANT_ID, actor.merchantId());
        assertNull(actor.storeId());

        // CTX-07: GROUP_OWNER giả mạo X-Membership-Domain=STORE phải bị từ chối fail-closed.
        resetRequest();
        request.addHeader("X-Membership-Domain", "STORE");
        request.addHeader("X-Merchant-Id", MERCHANT_ID);
        BusinessException ex = assertThrows(BusinessException.class, actorProvider::current);
        assertEquals("USER_CONTEXT_NOT_FOUND", ex.getMessage());
    }

    @Test
    void ctx04_merchantScopeMemberResolvesMerchantDomainAndRejectsGroupOrStoreDomain() {
        authenticateAs("sub-mrc", "manager@example.test");
        stubMember("mem-mrc", "sub-mrc", "manager@example.test", "ACTIVE",
                working("wrk-mrc", "mem-mrc", MERCHANT_ID, "MERCHANT", "STAFF", "role-mgr", "MERCHANT"));

        request.addHeader("X-Membership-Domain", "MERCHANT");
        request.addHeader("X-Merchant-Id", MERCHANT_ID);
        CurrentActorContext actor = actorProvider.current();
        assertEquals(MembershipDomain.MERCHANT, actor.membershipDomain());
        assertEquals("MERCHANT", actor.membershipScope());
        assertNull(actor.storeId());

        resetRequest();
        request.addHeader("X-Membership-Domain", "GROUP");
        request.addHeader("X-Merchant-Id", MERCHANT_ID);
        assertThrows(BusinessException.class, actorProvider::current);
    }

    @Test
    void ctx07_storeDomainStaffWithoutDomainHeaderDoesNotFallbackAndFailsClosed() {
        authenticateAs("sub-store", "staff-qa02-1@example.test");
        stubMember("mem-store", "sub-store", "staff-qa02-1@example.test", "ACTIVE",
                working("wrk-store", "mem-store", STORE_ID, "STORE", "STAFF", ROLE_ID, "STORE"));

        // Không gửi X-Membership-Domain -> mặc định MERCHANT -> KHÔNG tự chuyển sang STORE để né 403.
        request.addHeader("X-Merchant-Id", MERCHANT_ID);
        BusinessException ex = assertThrows(BusinessException.class, actorProvider::current);
        assertEquals("USER_CONTEXT_NOT_FOUND", ex.getMessage());

        // Domain không hợp lệ cũng bị từ chối fail-closed.
        resetRequest();
        request.addHeader("X-Membership-Domain", "INVALID_DOMAIN");
        request.addHeader("X-Merchant-Id", MERCHANT_ID);
        assertThrows(BusinessException.class, actorProvider::current);
    }

    @Test
    void ctx08_and_ctx09_storeStaffCannotAccessUnassignedStoreOrForeignMerchant() {
        authenticateAs("sub-store", "staff-qa02-1@example.test");
        stubMember("mem-store", "sub-store", "staff-qa02-1@example.test", "ACTIVE",
                working("wrk-store", "mem-store", STORE_ID, "STORE", "STAFF", ROLE_ID, "STORE"));

        // CTX-08: Store khác trong cùng Merchant bị từ chối.
        request.addHeader("X-Membership-Domain", "STORE");
        request.addHeader("X-Merchant-Id", MERCHANT_ID);
        request.addHeader("X-Store-Id", OTHER_STORE_ID);
        assertThrows(BusinessException.class, actorProvider::current);

        // CTX-09: Merchant thuộc Group khác bị từ chối.
        resetRequest();
        request.addHeader("X-Membership-Domain", "STORE");
        request.addHeader("X-Merchant-Id", FOREIGN_MERCHANT_ID);
        assertThrows(BusinessException.class, actorProvider::current);
    }

    @Test
    void ctx13_inactiveMembershipFailsClosed() {
        authenticateAs("sub-inactive", "revoked@example.test");
        stubMember("mem-inactive", "sub-inactive", "revoked@example.test", "INACTIVE",
                working("wrk-inactive", "mem-inactive", STORE_ID, "STORE", "STAFF", ROLE_ID, "STORE"));

        request.addHeader("X-Membership-Domain", "STORE");
        request.addHeader("X-Merchant-Id", MERCHANT_ID);
        assertThrows(BusinessException.class, actorProvider::current);
    }

    private void resetRequest() {
        request = new MockHttpServletRequest();
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
    }

    private void stubMember(String membershipId, String subject, String email, String status,
            MemberWorkingContext work) {
        var member = new Membership(membershipId, subject, "Staff", "QA", "Staff QA", email,
                null, null, status, null, null, null, Instant.now(), null, 1L);
        when(memberRepo.findBySubject(subject)).thenReturn(Optional.of(member));
        when(memberRepo.findById(membershipId)).thenReturn(Optional.of(member));
        when(workingRepo.findByMemberIdAndWorkingStatusIn(eq(membershipId), any()))
                .thenReturn(List.of(work));
    }

    private MemberWorkingContext working(String workingId, String memberId, String spaceId,
            String scope, String memberType, String roleId, String invitationDomain) {
        return MemberWorkingContext.builder()
                .workingId(workingId)
                .memberId(memberId)
                .workingSpaceId(spaceId)
                .workingScope(scope)
                .memberType(memberType)
                .roleId(roleId)
                .workingStart(LocalDate.now().minusDays(1))
                .timeZoneId("Asia/Ho_Chi_Minh")
                .workingStatus("WORKING")
                .invitationDomain(invitationDomain)
                .version(0L)
                .build();
    }

    private MemberOnboardingService onboardingServiceFor(CurrentActorContext actor) {
        MemberQueryApi memberQuery = mock(MemberQueryApi.class);
        MemberContextApi contexts = mock(MemberContextApi.class);
        InvitationQueryRepository invitations = mock(InvitationQueryRepository.class);
        MerchantQueryApi merchantQuery = mock(MerchantQueryApi.class);
        BusinessRoleQueryApi roleQuery = mock(BusinessRoleQueryApi.class);
        InvitationIdentityProvider identityProvider = mock(InvitationIdentityProvider.class);
        PermissionQueryApi permQuery = mock(PermissionQueryApi.class);
        AuthorizationApi authApi = mock(AuthorizationApi.class);

        when(identityProvider.currentVerified()).thenReturn(
                new AuthenticatedIdentity(actor.subject(), "staff@example.test", true));
        when(memberQuery.findBySubject(actor.subject())).thenReturn(Optional.of(
                new MembershipDto(actor.membershipId(), "ACTIVE", Instant.now(), 1L)));
        when(invitations.findPendingForVerifiedEmail(any(), any())).thenReturn(List.of());
        when(contexts.initMemberContext()).thenReturn(actor);
        when(contexts.findCurrentWorking(actor)).thenReturn(Optional.of(
                new WorkingContextView(actor.workingId(), actor.membershipId(), actor.storeId(),
                        actor.membershipScope(), "STAFF", actor.roleId(),
                        LocalDate.now().minusDays(1), null, "Asia/Ho_Chi_Minh", "WORKING", 0L)));
        when(contexts.findOwnActiveRoleId(actor)).thenReturn(Optional.of(actor.roleId()));
        when(roleQuery.hasActiveRole(actor)).thenReturn(true);
        when(roleQuery.isUsableForNativeStore(actor.roleId(), actor.merchantId())).thenReturn(true);
        when(merchantQuery.findById(actor.merchantId())).thenReturn(Optional.of(
                new MerchantSummaryDto(actor.merchantId(), "Cửa Hàng Test E2E", "0101010101", MerchantStatus.ACTIVE)));

        return new MemberOnboardingService(memberQuery, contexts, invitations, merchantQuery, roleQuery,
                memberRepo, identityProvider, workingRepo, groups, branches, permQuery, authApi,
                mock(com.posadvance.platform.membership.internal.accountstatus.SuspensionExpiryService.class));
    }

    private WorkspaceViewController workspaceViewControllerFor(CurrentActorContext actor) {
        CurrentActorContextProvider provider = () -> actor;
        AuthorizationApi authApi = mock(AuthorizationApi.class);
        WorkspaceAccessApi workspaceAccess = mock(WorkspaceAccessApi.class);
        PermissionQueryApi permQuery = mock(PermissionQueryApi.class);

        when(workspaceAccess.visibleStoreIds(actor)).thenReturn(List.of(STORE_ID));
        when(stores.findStoresByIds(List.of(STORE_ID))).thenReturn(Map.of(
                STORE_ID, new StoreSummaryDto(STORE_ID, "Chi Nhánh Test E2E 2", null, null,
                        "PHYSICAL_STORE", StoreStatus.ACTIVE, null, null, "Asia/Ho_Chi_Minh",
                        null, 1L, null, null, null, null)));
        when(permQuery.findOwnActivePermissions(actor)).thenReturn(List.of(
                PermissionsResponse.builder().code("STORE_OVERVIEW").permissionScope(PermissionScope.STORE).status("ACTIVE").build(),
                PermissionsResponse.builder().code("POS_OPERATION").permissionScope(PermissionScope.STORE).status("ACTIVE").build()));
        when(authApi.author(any(), any(), any(), any(), eq(actor.subject())))
                .thenReturn(AuthorizationDecisionDto.deny("NOT_GRANTED"));
        when(authApi.author("STORE_OVERVIEW", "STORE", STORE_ID, STORE_ID, actor.subject()))
                .thenReturn(AuthorizationDecisionDto.permit(MERCHANT_ID, actor.membershipId(), actor.membershipType()));
        when(authApi.author("POS_OPERATION", "STORE", STORE_ID, STORE_ID, actor.subject()))
                .thenReturn(AuthorizationDecisionDto.permit(MERCHANT_ID, actor.membershipId(), actor.membershipType()));

        return new WorkspaceViewController(provider, authApi, branches, workspaceAccess, stores, permQuery,
                mock(com.posadvance.platform.group.api.GroupQueryApi.class),
                mock(com.posadvance.platform.merchant.api.merchant.MerchantQueryApi.class),
                mock(com.posadvance.platform.authorization.api.role.BusinessRoleQueryApi.class));
    }

    private void authenticateAs(String subject, String email) {
        Jwt jwt = Jwt.withTokenValue("synthetic-test-token")
                .header("alg", "RS256")
                .issuer(ISSUER)
                .subject(subject)
                .claim("email", email)
                .claim("email_verified", true)
                .claim("preferred_username", "staff")
                .issuedAt(Instant.parse("2026-12-14T00:00:00Z"))
                .expiresAt(Instant.parse("2026-12-15T00:00:00Z"))
                .build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt, List.of()));
    }
}
