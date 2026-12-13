package com.posadvance.platform.policy.internal.webs;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.enums.RoleScope;
import com.posadvance.platform.common.security.RequirePermission;
import com.posadvance.platform.policy.api.PolicyPermission;
import com.posadvance.platform.policy.api.dto.CreatePolicyCommandRequest;
import com.posadvance.platform.policy.api.dto.CreatedPolicyResponse;
import com.posadvance.platform.policy.api.enums.PolicyOwnerScope;
import com.posadvance.platform.policy.internal.application.PolicyCreationService;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

@RestController
@RequestMapping("/api/v1/policies")
@Slf4j
@RequiredArgsConstructor
public class PolicyController {
    private final CurrentActorContextProvider currentActorContextProvider;
    private final PolicyCreationService policyCreationService;

    @PostMapping("/definitions")
    @RequirePermission(action = PolicyPermission.POLICY_MANAGE, resourceType = "POLICY")
    public ResponseEntity<CreatedPolicyResponse> postMethodName(
            @RequestBody @Valid CreatePolicyCommandRequest request) {
        CurrentActorContext actor = currentActorContextProvider.current();
        if (actor == null
                || actor.keycloakUserId() == null
                || request == null) {
            throw new BusinessException("Invalid context");
        }

        String ownerScope = actor.membershipScope();
        String ownerType = actor.membershipType();
        String createdBy = null;
        String ownerId = null;

        if (ownerScope.isBlank() || ownerType.isBlank()) {
            throw new BusinessException("Bạn chưa có quyền thực hiện yêu cầu", HttpStatus.METHOD_NOT_ALLOWED);
        }

        if (PolicyOwnerScope.MERCHANT.name().contains(ownerScope)) {
            if (RoleScope.SYSTEM.name().contains(ownerType)) {
                throw new BusinessException("Bạn chưa có quyền thực hiện yêu cầu", HttpStatus.METHOD_NOT_ALLOWED);
            }
            ownerId = actor.merchantId();
            createdBy = actor.membershipId();
        } else if (PolicyOwnerScope.SYSTEM.name().contains(ownerScope)) {
            ownerId = null;
            createdBy = actor.keycloakUserId();
        } else {
            throw new BusinessException("Bạn chưa có quyền thực hiện yêu cầu", HttpStatus.METHOD_NOT_ALLOWED);
        }

        return ResponseEntity
                .ok(policyCreationService.creation(request, ownerScope, ownerId, createdBy));
    }

}
