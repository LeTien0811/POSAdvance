package com.posadvance.platform.authorization.internal.controller;

import com.posadvance.platform.authorization.api.AuthorizationApi;
import com.posadvance.platform.admin.api.AdminPorts.AuthorizationPort;
import java.util.UUID;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.exception.BusinessException;
import java.util.List;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Xác minh quyền của bearer người dùng chuyển tiếp từ Machine Service. */
@RestController
@RequestMapping("/api/v1/internal/machine")
public class MachineAuthorizationController {
    private static final Pattern MACHINE_PERMISSION = Pattern.compile("machine(?:\\.[a-z][a-z0-9_]{0,39}){1,5}");

    private final AuthorizationApi authorization;
    private final CurrentActorContextProvider actors;
    private final MachineChatDelegationService chatDelegations;
    private final AuthorizationPort systemAuthorization;

    public MachineAuthorizationController(AuthorizationApi authorization, CurrentActorContextProvider actors,
                                          MachineChatDelegationService chatDelegations, AuthorizationPort systemAuthorization) {
        this.authorization = authorization;
        this.actors = actors;
        this.chatDelegations = chatDelegations;
        this.systemAuthorization = systemAuthorization;
    }

    public record VerifyRequest(String requiredPermission, String resourceType, String resourceId,
                                String requestedMerchantId, String originalActorSubject, String delegationMode) {
        public VerifyRequest(String requiredPermission, String resourceType, String resourceId,
                             String requestedMerchantId, String originalActorSubject) {
            this(requiredPermission, resourceType, resourceId, requestedMerchantId, originalActorSubject, null);
        }
    }

    public record VerifiedScope(String subject, String groupId, String merchantId, String storeId,
                                List<String> permissions, boolean isSystemActor, String chatDelegation,
                                boolean ownerSelfReviewAllowed) {}

    @PostMapping("/authorization")
    public VerifiedScope verify(@RequestBody VerifyRequest request, JwtAuthenticationToken authentication) {
        // Subject khai trong JSON không phải bằng chứng ủy quyền.
        if (request.originalActorSubject() != null || authentication == null || !authentication.isAuthenticated()
                || request.requiredPermission() == null
                || !MACHINE_PERMISSION.matcher(request.requiredPermission()).matches()) {
            throw denied();
        }
        var actor = actors.current();
        if (actor == null || !authentication.getToken().getSubject().equals(actor.subject())
                || (request.requestedMerchantId() != null && !request.requestedMerchantId().equals(actor.merchantId()))) {
            throw denied();
        }

        // Core xác minh nhánh tổ chức. Machine kiểm ID tài nguyên do Machine sở hữu trong nhánh này.
        String scopeId = switch (actor.membershipScope()) {
            case "SYSTEM" -> actor.membershipId();
            case "GROUP" -> actor.groupId();
            case "MERCHANT" -> actor.merchantId();
            case "STORE" -> actor.storeId();
            default -> null;
        };
        if (scopeId == null || scopeId.isBlank()) {
            throw denied();
        }
        var decision = authorization.author(request.requiredPermission(), actor.membershipScope(),
                scopeId, actor.storeId(), actor.subject());
        if (decision == null || !decision.allowed()) {
            if (decision != null && "OPERATIONAL_SHIFT_REQUIRED".equals(decision.reason())) {
                throw new BusinessException("OPERATIONAL_SHIFT_REQUIRED", HttpStatus.FORBIDDEN);
            }
            throw denied();
        }
        String delegation = null;
        if (request.delegationMode() != null) {
            if (!"CHAT_V1".equals(request.delegationMode())
                    || !"machine.ai.request.create".equals(request.requiredPermission())
                    || !"ai_request".equals(request.resourceType())
                    || "SYSTEM".equals(actor.membershipScope())) throw denied();
            delegation = chatDelegations.issue(actor, request.resourceId());
        }
        boolean selfReview = "SYSTEM".equals(actor.membershipScope())
                && "machine.legal.approve".equals(request.requiredPermission())
                && "legal_document".equals(request.resourceType())
                && request.resourceId() != null && !request.resourceId().isBlank()
                && systemAuthorization.isSoleActiveSystemAdmin(actor.subject(), UUID.fromString(actor.membershipId()));
        return new VerifiedScope(actor.subject(), actor.groupId(), actor.merchantId(), actor.storeId(),
                List.of(request.requiredPermission()), "SYSTEM".equals(actor.membershipScope()), delegation, selfReview);
    }

    public record ChatContinuation(String requestId, String actorSubject, String groupId,
                                   String merchantId, String storeId, String permission, String delegation) {}

    @PostMapping("/chat-continuation")
    public VerifiedScope continueChat(@RequestBody ChatContinuation request, JwtAuthenticationToken authentication) {
        CurrentActorContext saved = chatDelegations.verify(request, authentication);
        var decision = authorization.authorizeMachineChatContinuation(saved);
        if (decision == null || !decision.allowed()) throw denied();
        return new VerifiedScope(saved.subject(), saved.groupId(), saved.merchantId(), saved.storeId(),
                List.of(request.permission()), false, null, false);
    }

    private static BusinessException denied() {
        return new BusinessException("MACHINE_AUTHORIZATION_DENIED", HttpStatus.FORBIDDEN);
    }
}
