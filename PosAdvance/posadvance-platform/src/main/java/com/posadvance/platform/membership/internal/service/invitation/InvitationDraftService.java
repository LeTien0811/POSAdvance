package com.posadvance.platform.membership.internal.service.invitation;

import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.spi.AuthorizationFenceApi;
import com.posadvance.platform.common.spi.ScopedPermissionApi;
import com.posadvance.platform.membership.internal.dto.invitation.*;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class InvitationDraftService {
    private final InvitationDraftRecords drafts;
    private final InvitationApprovalCommands checks;
    private final InvitationIssueService issue;
    private final InvitationReadService read;
    private final com.posadvance.platform.membership.internal.repository.invitation.StaffInvitationRepository staff;
    private final com.posadvance.platform.membership.internal.repository.invitation.StoreInvitationRepository stores;
    private final CurrentActorContextProvider actors;
    private final AuthorizationFenceApi fences;
    private final ScopedPermissionApi permissions;

    public record Candidates(String timeZoneId,
            List<com.posadvance.platform.authorization.api.role.BusinessRoleQueryApi.InvitationCandidate> roles) {}

    @Transactional(readOnly = true)
    public Candidates candidates(String scope, String storeId) {
        return checks.candidates(actors.current(), scope, storeId);
    }

    @Transactional
    public InvitationDraftResponse saveStaff(String id, Long version, CreateStaffInvitationRequest request) {
        var content = InvitationDraftRecords.content(request);
        return save(id, version, null, "MERCHANT_INVITATION", List.of(content), content);
    }

    @Transactional
    public InvitationDraftResponse saveStore(String store, String id, Long version, CreateStoreInvitationRequest request) {
        var content = InvitationDraftRecords.content(request);
        return save(id, version, store, "STORE_INVITATION", List.of(store, content), content);
    }

    private InvitationDraftResponse save(String id, Long version, String store, String type, List<?> args, Object payload) {
        var actor = actors.current();
        String json = drafts.encode(args);
        var prepared = checks.prepare(type, json, actor);
        return fences.withinMany(actor.merchantId(), prepared.storeScopes(), List.of(actor), prepared.roleIds(),
                prepared.permissionIds(), () -> {
                    checks.prepare(type, json, actor);
                    return drafts.save(actor, id, store, version, payload).response();
                });
    }

    @Transactional(readOnly = true)
    public InvitationDraftResponse detail(String store, String id) {
        return drafts.owned(actors.current(), id, store, false).response();
    }

    public StaffInvitationResponse sendStaff(String id, Long version) {
        var draft = drafts.owned(actors.current(), id, null, false);
        if (drafts.isSentVersion(draft, version)) {
            return staff.findById(draft.sentInvitationId())
                    .filter(invitation -> draft.merchant().equals(invitation.getMerchantId()))
                    .map(read::staffResponse).orElseThrow(drafts::conflict);
        }
        drafts.requireVersion(draft, version);
        var payload = drafts.payload(draft, CreateStaffInvitationRequest.class);
        return issue.createStaff(InvitationDraftRecords.reference(payload, id, version));
    }

    public InvitationReadService.StoreInvitationResponse sendStore(String store, String id, Long version) {
        var draft = drafts.owned(actors.current(), id, store, false);
        if (drafts.isSentVersion(draft, version)) {
            return stores.findById(draft.sentInvitationId())
                    .filter(invitation -> store.equals(invitation.getStoreId()))
                    .map(invitation -> read.storeResponse(invitation, draft.merchant())).orElseThrow(drafts::conflict);
        }
        drafts.requireVersion(draft, version);
        var payload = drafts.payload(draft, CreateStoreInvitationRequest.class);
        return issue.createStore(store, InvitationDraftRecords.reference(payload, id, version));
    }

    @Transactional
    public void cancel(String store, String id, Long version) {
        var actor = actors.current();
        fences.within(actor.merchantId(), store, List.of(actor), List.of(), List.of(), () -> {
            if (!permissions.allowed(actor, "MEMBERSHIP_INVITATION")) {
                throw new BusinessException("INVITATION_SCOPE_DENIED", HttpStatus.FORBIDDEN);
            }
            drafts.cancel(actor, id, store, version);
            return null;
        });
    }
}
