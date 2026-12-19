package com.posadvance.platform.membership.internal.service.invitation;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.posadvance.platform.authorization.api.role.BusinessRoleQueryApi;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.spi.ScopedPermissionApi;
import com.posadvance.platform.membership.internal.dto.invitation.CreateStaffInvitationRequest;
import com.posadvance.platform.membership.internal.dto.invitation.CreateStoreInvitationRequest;
import com.posadvance.platform.membership.api.MemberContextApi;
import com.posadvance.platform.membership.api.invitation.InvitationIdentityRules;
import com.posadvance.platform.merchant.api.merchant.MerchantStoreAssignmentApi;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;
import com.posadvance.platform.store.api.StoreQueryApi;
import com.posadvance.platform.store.api.dto.StoreStatus;
import com.posadvance.platform.workflow.api.ApprovalCommandHandler;
import java.io.IOException;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class InvitationApprovalCommands implements ApprovalCommandHandler {
    private final InvitationIssueService invitations;
    private final BusinessRoleQueryApi roles;
    private final ScopedPermissionApi permissions;
    private final MerchantStoreAssignmentApi bindings;
    private final MerchantQueryApi merchants;
    private final StoreQueryApi stores;
    private final ObjectMapper mapper;
    private final MemberContextApi members;
    private final InvitationDraftRecords drafts;

    @Override
    public Set<String> types() {
        return Set.of("MERCHANT_INVITATION", "STORE_INVITATION");
    }

    private JsonNode arguments(String payload, int expected) {
        try {
            JsonNode args = mapper.readTree(payload);
            if (args == null || !args.isArray() || args.size() != expected)
                throw invalid();
            return args;
        } catch (IOException ex) {
            throw invalid();
        }
    }

    private <T> T convert(JsonNode value, Class<T> type) {
        try {
            return mapper.treeToValue(value, type);
        } catch (IOException ex) {
            throw invalid();
        }
    }

    private void checkPerson(String firstName, String lastName, String email, Set<String> roleIds) {
        if (firstName == null || firstName.isBlank() || firstName.length() > 120
                || lastName == null || lastName.isBlank() || lastName.length() > 120
                || email == null || email.isBlank() || email.length() > 320
                || roleIds == null || roleIds.size() != 1 || roleIds.iterator().next() == null
                || roleIds.iterator().next().isBlank())
            throw invalid();
        InvitationIdentityRules.normalizedEmail(email);
    }

    private void checkStore(CurrentActorContext actor, String storeId, Map<String, String> evidence) {
        if (storeId == null || storeId.isBlank()
                || ("STORE".equals(actor.membershipScope()) && !storeId.equals(actor.storeId())))
            throw denied();
        var binding = bindings.findActiveAssignmentByStoreId(storeId)
                .filter(b -> actor.merchantId().equals(b.merchantId())).orElseThrow(this::denied);
        stores.findStoreById(storeId).filter(s -> s.status() == StoreStatus.ACTIVE)
                .orElseThrow(this::denied);
        // Không đóng băng Store.version: sửa metadata Store không được làm
        // lời mời đang chờ bị stale. Chỉ đóng băng binding và múi giờ.
        evidence.put("binding:" + storeId, binding.assignmentId() + ":" + binding.version());
        evidence.put("timeZone:" + storeId,
                stores.findStoreTimeZone(storeId).orElseThrow(this::denied));
    }

    static void checkWorkingTerm(LocalDate start, LocalDate end, String zone, String expectedZone) {
        if (start == null || zone == null || expectedZone == null || !expectedZone.equals(zone)
                || (end != null && !end.isAfter(start))) throw invalid();
        try {
            LocalDate today = LocalDate.now(ZoneId.of(zone));
            if (end != null && !today.isBefore(end)) throw invalid();
        } catch (DateTimeException ex) {
            throw invalid();
        }
    }

    InvitationDraftService.Candidates candidates(CurrentActorContext actor, String scope, String storeId) {
        requireInvitationPermissions(actor);
        if (!("STORE".equals(scope) || "MERCHANT".equals(scope))) throw invalid();
        if ("STORE".equals(scope) && storeId == null) throw invalid();
        if ("STORE".equals(actor.membershipScope()) && !"STORE".equals(scope)) throw denied();
        if (storeId != null) checkStore(actor, storeId, new TreeMap<>());
        String zone = "STORE".equals(scope)
                ? stores.findStoreTimeZone(storeId).orElseThrow(this::denied)
                : merchants.findMerchantTimeZone(actor.merchantId()).orElseThrow(this::denied);
        // Role ứng viên xét theo đúng tổ chức đích (Phương án A); đường cũ
        // chỉ hiện role gán được.
        String targetSpaceId = "STORE".equals(scope) ? storeId : actor.merchantId();
        var candidates = roles.invitationCandidates(actor, scope, targetSpaceId).stream()
                .filter(role -> role.assignable())
                .filter(role -> storeId != null || !"STORE".equals(role.roleScope())).toList();
        return new InvitationDraftService.Candidates(zone, candidates);
    }

    private void requireInvitationPermissions(CurrentActorContext actor) {
        if (actor == null || actor.merchantId() == null || !permissions.allowed(actor, "MEMBERSHIP_INVITATION")
                || !permissions.allowed(actor, "ROLE_ASSIGN"))
            throw denied();
    }

    @Override
    public Prepared prepare(String type, String payload, CurrentActorContext actor) {
        requireInvitationPermissions(actor);
        Set<String> roleIds;
        String targetScope;
        String recipientEmail;
        String storeId = null;
        Set<String> selectedStores = new TreeSet<>();
        if ("MERCHANT_INVITATION".equals(type)) {
            var request = convert(arguments(payload, 1).get(0), CreateStaffInvitationRequest.class);
            if (request == null)
                throw invalid();
            drafts.validate(actor, request.draftId(), request.draftVersion(), null,
                    InvitationDraftRecords.content(request), false);
            checkPerson(request.firstName(), request.lastName(), request.email(), request.resolvedRoleIds());
            if ("STORE".equals(actor.membershipScope()) || request.storeIds() == null
                    || !("MERCHANT".equals(request.membershipScope()) || "STORE".equals(request.membershipScope())))
                throw denied();
            // Đích Store luôn đi đường Store native; Staff scope STORE chỉ
            // còn đọc/chấp nhận lời mời cũ, không tạo mới.
            if ("STORE".equals(request.membershipScope()))
                throw new BusinessException(
                        "Lời mời vào cửa hàng phải tạo qua đường mời cửa hàng, không tạo mới qua lời mời nhân viên Merchant.",
                        HttpStatus.CONFLICT, "INVITATION_STORE_TARGET_REQUIRES_STORE_NATIVE");
            if ("STORE".equals(request.membershipScope()) && request.storeIds().size() != 1)
                throw invalid();
            String zone = "STORE".equals(request.membershipScope())
                    ? stores.findStoreTimeZone(request.storeIds().iterator().next()).orElseThrow(this::denied)
                    : merchants.findMerchantTimeZone(actor.merchantId()).orElseThrow(this::denied);
            checkWorkingTerm(request.workingStart(), request.workingEnd(), request.timeZoneId(), zone);
            roleIds = request.resolvedRoleIds();
            targetScope = request.membershipScope();
            recipientEmail = request.email();
            selectedStores.addAll(request.storeIds());
        } else if ("STORE_INVITATION".equals(type)) {
            JsonNode args = arguments(payload, 2);
            storeId = args.get(0).asText();
            var request = convert(args.get(1), CreateStoreInvitationRequest.class);
            if (request == null)
                throw invalid();
            drafts.validate(actor, request.draftId(), request.draftVersion(), storeId,
                    InvitationDraftRecords.content(request), false);
            checkPerson(request.firstName(), request.lastName(), request.email(), request.resolvedRoleIds());
            checkWorkingTerm(request.workingStart(), request.workingEnd(), request.timeZoneId(),
                    stores.findStoreTimeZone(storeId).orElseThrow(this::denied));
            roleIds = request.resolvedRoleIds();
            targetScope = "STORE";
            recipientEmail = request.email();
            selectedStores.add(storeId);
        } else {
            throw invalid();
        }
        String actorEmail = members.findWorkflowContactEmail(actor).orElseThrow(this::denied);
        if (actorEmail.trim().equalsIgnoreCase(recipientEmail.trim()))
            throw denied();
        Map<String, String> evidence = new TreeMap<>();
        for (String selectedStore : selectedStores)
            checkStore(actor, selectedStore, evidence);
        String targetSpaceId = "STORE".equals(targetScope) ? storeId : actor.merchantId();
        evidence.put("invitationTargetScope", targetScope);
        evidence.put("invitationTargetId", targetSpaceId);
        // Đóng băng cờ Owner đúng tổ chức đích để chấp nhận không chết oan
        // khi issuer đổi vị trí sau khi lời mời đã được duyệt.
        evidence.put("invitationVerifiedOwner",
                Boolean.toString(roles.verifiedOwnerForTarget(actor, targetScope, targetSpaceId)));
        for (String roleId : roleIds) {
            var role = roles.inspectInvitationRole(actor, roleId, targetScope, targetSpaceId);
            evidence.put("role:" + roleId, role.version().toString());
            evidence.put("rolePermissions:" + roleId, role.permissionFingerprint());
        }
        return new Prepared(actor.merchantId(), storeId, List.of(), new ArrayList<>(roleIds), List.of(), evidence,
                new ArrayList<>(selectedStores));
    }

    @Override
    public Object replay(String type, String payload) {
        if ("MERCHANT_INVITATION".equals(type)) {
            return invitations.createStaff(convert(arguments(payload, 1).get(0), CreateStaffInvitationRequest.class));
        }
        if ("STORE_INVITATION".equals(type)) {
            JsonNode args = arguments(payload, 2);
            return invitations.createStore(args.get(0).asText(),
                    convert(args.get(1), CreateStoreInvitationRequest.class));
        }
        throw invalid();
    }

    private static BusinessException invalid() {
        return new BusinessException("INVITATION_REQUEST_INVALID", HttpStatus.BAD_REQUEST);
    }

    private BusinessException denied() {
        return new BusinessException("INVITATION_SCOPE_DENIED", HttpStatus.FORBIDDEN);
    }
}
