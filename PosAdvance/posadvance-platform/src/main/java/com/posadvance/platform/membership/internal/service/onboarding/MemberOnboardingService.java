package com.posadvance.platform.membership.internal.service.onboarding;

import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.InvitationIdentityProvider;
import com.posadvance.platform.authorization.api.role.BusinessRoleQueryApi;
import com.posadvance.platform.common.context.MembershipDomain;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.security.SecurityUtils;
import com.posadvance.platform.membership.api.MemberContextApi;
import com.posadvance.platform.membership.api.MemberOnboardingApi;
import com.posadvance.platform.membership.api.membership.MemberQueryApi;
import com.posadvance.platform.membership.internal.dto.session.MerchantSessionResponse;
import com.posadvance.platform.membership.internal.dto.session.MerchantSessionResponse.PendingInvitation;
import com.posadvance.platform.membership.internal.dto.workspace.MerchantWorkspaceResponse;
import com.posadvance.platform.membership.internal.repository.invitation.InvitationQueryRepository;
import com.posadvance.platform.membership.internal.accountstatus.SuspensionExpiryService;
import com.posadvance.platform.membership.internal.repository.MemberContextRepository;
import com.posadvance.platform.membership.internal.repository.working.MemberWorkingContextRepository;
import com.posadvance.platform.group.api.GroupQueryApi;
import com.posadvance.platform.authorization.api.permission.PermissionQueryApi;
import com.posadvance.platform.authorization.api.AuthorizationApi;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class MemberOnboardingService implements MemberOnboardingApi {
    private final MemberQueryApi members;
    private final MemberContextApi contexts;
    private final InvitationQueryRepository invitations;
    private final MerchantQueryApi merchants;
    private final BusinessRoleQueryApi roles;
    private final MemberContextRepository memberContexts;
    private final InvitationIdentityProvider identities;
    private final MemberWorkingContextRepository workings;
    private final GroupQueryApi groups;
    private final com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi branches;
    private final PermissionQueryApi permissions;
    private final AuthorizationApi authorization;
    private final SuspensionExpiryService suspensionExpiry;

    private MerchantSessionResponse noWorkspace(MerchantSessionResponse.UserInfoDto user,
            List<PendingInvitation> pending) {
        if (!pending.isEmpty())
            return response("INVITATION_PENDING", "Bạn có lời mời làm việc", user, pending);
        return response("SETUP_AVAILABLE", "Bạn chưa có công việc hoặc lời mời. Bạn có muốn tạo doanh nghiệp riêng?",
                user, pending);
    }

    @Transactional(readOnly = true)
    public MerchantSessionResponse currentSession() {
        SecurityUtils.requireVerifiedEmail();

        var verifiedIdentity = identities.currentVerified();
        var identity = SecurityUtils.getAuthenticationUserInfo();

        var member = members.findBySubject(identity.subject());

        String memberId = member.map(m -> m.membershipId()).orElse(null);

        List<PendingInvitation> pending = invitations.findPendingForVerifiedEmail(verifiedIdentity.email(), memberId);

        var user = new MerchantSessionResponse.UserInfoDto(identity.name(), verifiedIdentity.email());

        if (member.isEmpty())
            return noWorkspace(user, pending);
        // Lazy expiry trước khi xét trạng thái: đình chỉ hết hạn mở lại ngay.
        if (suspensionExpiry.expireSuspensionIfNeeded(memberId)) {
            member = members.findBySubject(identity.subject());
            if (member.isEmpty())
                return noWorkspace(user, pending);
        }
        var identityMember = member.get();
        var currentWork = workings.findByMemberIdAndWorkingStatusIn(memberId, List.of("PENDING", "WORKING"));
        if (currentWork.size() > 1 || (!"ACTIVE".equals(identityMember.status())
                && !("INACTIVE".equals(identityMember.status()) && currentWork.isEmpty()
                        && memberContexts.findById(memberId)
                                .filter(item -> "WORK_ENDED".equals(item.statusReason())
                                        && !"ADMIN_LOCK".equals(item.statusOrigin()))
                                .isPresent()))) {
            return response("ACCOUNT_RESTRICTED", "Không thể xác nhận công việc hiện tại", user, List.of());
        }
        if (currentWork.isEmpty()) {
            if (memberContexts.hasUnreconciledLegacyWork(memberId)) {
                return response("ACCOUNT_RESTRICTED", "Công việc cần được đối soát", user, List.of());
            }
            return noWorkspace(user, pending);
        }
        var working = currentWork.getFirst();
        if ("PENDING".equals(working.getWorkingStatus())) {
            return response("WORKING_PENDING", "Công việc chưa được kích hoạt", user, pending);
        }
        if ("GROUP".equals(working.getWorkingScope()))
            return groupSession(user, pending);

        CurrentActorContext actor;
        try {
            actor = contexts.initMemberContext();
        } catch (BusinessException ex) {
            return response("ACCOUNT_RESTRICTED", "Không thể xác nhận nơi làm việc hiện tại", user, List.of());
        }

        var verifiedWork = contexts.findCurrentWorking(actor);
        if (verifiedWork.isEmpty()) {
            return response("ACCOUNT_RESTRICTED", "Công việc chưa được đối soát hoặc đã hết hạn", user, List.of());
        }

        boolean roleReady = roles.hasActiveRole(actor);
        var currentRoleId = contexts.findOwnActiveRoleId(actor);
        roleReady = roleReady && currentRoleId.isPresent()
                && currentRoleId.get().equals(verifiedWork.get().roleId());

        if (roleReady && actor.membershipDomain() == MembershipDomain.STORE) {
            var roleId = contexts.findOwnActiveRoleId(actor);
            roleReady = roleId.isPresent() && roles.isUsableForNativeStore(roleId.get(), actor.merchantId());
        }

        if (!roleReady) {
            return response("ACCOUNT_RESTRICTED", "Vai trò làm việc không còn hiệu lực", user, List.of());
        }

        var merchant = merchants.findById(actor.merchantId()).filter(m -> m.isActive())
                .orElseThrow(this::invalidWorkspace);

        // Công bố đầy đủ membershipDomain và storeId đã xác minh từ WorkingContext để
        // client không tự suy luận.
        var workspace = new MerchantWorkspaceResponse(merchant.merchantId(), merchant.displayName(),
                actor.membershipId(), actor.membershipType(), actor.membershipDomain(), actor.storeId());

        return MerchantSessionResponse.builder().sessionStatus("WORKSPACE_READY").message("Chọn Merchant đang làm việc")
                .hasMerchant(true).assignmentAuthority(true).merchantData(user).activeMerchantId(merchant.merchantId())
                .workspaces(List.of(workspace)).invitations(pending).build();
    }

    private MerchantSessionResponse groupSession(MerchantSessionResponse.UserInfoDto user,
            List<PendingInvitation> pending) {
        CurrentActorContext actor;
        try {
            actor = contexts.initMemberContext();
        } catch (BusinessException ex) {
            return response("ACCOUNT_RESTRICTED", "Không thể xác nhận công việc Group", user, List.of());
        }
        if (!"GROUP".equals(actor.membershipScope()) || actor.groupId() == null) {
            return response("ACCOUNT_RESTRICTED", "Không thể xác nhận công việc Group", user, List.of());
        }
        var group = groups.findById(actor.groupId()).filter(item -> "ACTIVE".equals(item.status()));
        if (group.isEmpty())
            return response("ACCOUNT_RESTRICTED", "Group không hoạt động", user, List.of());
        boolean authorized = false;
        for (var permission : permissions.findOwnActivePermissions(actor)) {
            var decision = authorization.author(permission.getCode(), "GROUP", actor.groupId(), null, actor.subject());
            if (decision != null && decision.isAllowed() && actor.membershipId().equals(decision.membershipId())) {
                authorized = true;
                break;
            }
        }
        if (!authorized)
            return response("ACCOUNT_RESTRICTED", "Vai trò Group không còn hiệu lực", user, List.of());
        var workspaces = branches.findActiveMerchantIdsInGroup(actor.groupId()).stream()
                .flatMap(id -> merchants.findById(id).stream())
                .filter(merchant -> merchant.isActive())
                .map(merchant -> new MerchantWorkspaceResponse(merchant.merchantId(), merchant.displayName(),
                        actor.membershipId(), actor.membershipType(), actor.membershipDomain(), null))
                .toList();
        return MerchantSessionResponse.builder().sessionStatus("GROUP_WORKSPACE_READY").message("Group đang làm việc")
                .hasMerchant(!workspaces.isEmpty()).assignmentAuthority(true).merchantData(user)
                .groupId(group.get().groupId())
                .groupName(group.get().name()).workspaceScope("GROUP").workspaces(workspaces).invitations(pending)
                .build();
    }

    private MerchantSessionResponse response(String status, String message, MerchantSessionResponse.UserInfoDto user,
            List<PendingInvitation> pending) {
        return MerchantSessionResponse.builder().sessionStatus(status).message(message).hasMerchant(false)
                .assignmentAuthority(true).merchantData(user).workspaces(List.of()).invitations(pending).build();
    }

    private BusinessException invalidWorkspace() {
        return new BusinessException("USER_CONTEXT_NOT_FOUND", HttpStatus.FORBIDDEN);
    }

    @Override
    public void requireSetupEligible() {
        if (!"SETUP_AVAILABLE".equals(currentSession().getSessionStatus())) {
            throw new BusinessException("MERCHANT_SETUP_NOT_ALLOWED", HttpStatus.FORBIDDEN);
        }
    }
}
