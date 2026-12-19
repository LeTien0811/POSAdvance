package com.posadvance.platform.workflow.internal.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.spi.ScopedPermissionApi;
import com.posadvance.platform.membership.api.MemberContextApi;
import com.posadvance.platform.merchant.api.merchant.MerchantStoreAssignmentApi;
import com.posadvance.platform.store.api.StoreQueryApi;
import com.posadvance.platform.store.api.dto.StoreStatus;
import com.posadvance.platform.workflow.api.ApprovalCommandHandler;
import java.util.Objects;
import org.springframework.beans.factory.ObjectProvider;
import com.posadvance.platform.workflow.internal.persistence.ApprovalRequestRepository;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Chỉ trả dữ liệu yêu cầu trong phạm vi actor hiện tại. */
@RestController
@RequestMapping("/api/v1/approvals/requests")
@RequiredArgsConstructor
class ApprovalReadController {
    private final ObjectMapper mapper;
    private final ObjectProvider<ApprovalCommandHandler> commandHandlers;
    private final ApprovalRequestRepository requests;
    private final CurrentActorContextProvider actors;
    private final ScopedPermissionApi authorization;
    private final MemberContextApi memberContext;
    private final MerchantStoreAssignmentApi bindings;
    private final StoreQueryApi stores;

    private static BusinessException denied() {
        return new BusinessException("APPROVAL_ACCESS_DENIED", HttpStatus.FORBIDDEN);
    }

    /** Quyền duyệt workflow có thể là danh sách any-of phân tách dấu phẩy. */
    private boolean allowedAny(CurrentActorContext actor, String permission) {
        if (permission == null) return false;
        for (String code : permission.split(",")) {
            if (!code.isBlank() && authorization.allowed(actor, code.trim())) return true;
        }
        return false;
    }

    private void requireStoreScope(CurrentActorContext actor, String storeId) {
        if (storeId == null) {
            if ("STORE".equals(actor.membershipScope())) throw denied();
            return;
        }
        if ("STORE".equals(actor.membershipScope()) && !storeId.equals(actor.storeId())) throw denied();
        if (bindings.findActiveAssignmentByStoreId(storeId)
                .filter(binding -> actor.merchantId().equals(binding.merchantId())).isEmpty()
                || stores.findStatus(storeId) != StoreStatus.ACTIVE) throw denied();
    }

    @GetMapping("/{id}")
    @Transactional(readOnly = true)
    public Map<String, Object> detail(@PathVariable String id) {
        CurrentActorContext actor = memberContext.refreshCurrentContext(actors.current());
        var request = requests.findById(id).orElseThrow(ApprovalReadController::denied);
        if (request.getGroupId() != null) {
            if (!"GROUP".equals(actor.membershipScope()) || !request.getGroupId().equals(actor.groupId())) throw denied();
        } else if (actor.merchantId() == null || !Objects.equals(actor.merchantId(), request.getMerchantId())) throw denied();
        requireStoreScope(actor, request.getStoreId());
        boolean requester = actor.membershipId().equals(request.getRequesterMembershipId())
                && actor.membershipDomain() == request.getRequesterDomain()
                && actor.subject().equals(request.getRequesterUserId());
        if (!requester) {
            var handlers = commandHandlers.orderedStream()
                    .filter(handler -> handler.types().contains(request.getCommandType())).toList();
            if (actor.subject().equals(request.getRequesterUserId()) || handlers.size() != 1
                    || !allowedAny(actor, request.getApprovalPermission())
                    || !handlers.getFirst().eligibleReviewer(request.getProposal(), actor)) throw denied();
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("requestId", request.getRequestId());
        result.put("status", request.getStatus());
        result.put("version", request.getVersion());
        result.put("membershipDomain", request.getRequesterDomain());
        result.put("storeId", request.getStoreId());
        result.put("groupId", request.getGroupId());
        result.put("merchantId", request.getMerchantId());
        result.put("commandType", request.getCommandType());
        result.put("proposalHash", request.getProposalHash());
        result.put("correctionRequested", request.isCorrectionRequested());
        result.put("decisionReason", request.getDecisionReason());
        result.put("policyVersion", request.getPolicyVersion());
        result.put("createdAt", request.getCreatedAt());
        try {
            result.put("proposal", mapper.readTree(request.getProposal()));
        } catch (java.io.IOException ex) {
            throw new BusinessException("APPROVAL_PROPOSAL_INVALID", HttpStatus.CONFLICT);
        }
        return result;
    }
}
