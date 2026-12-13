package com.posadvance.platform.policy.internal.application;

import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.utils.EnumUtils;
import com.posadvance.platform.common.utils.UuidUtils;
import com.posadvance.platform.policy.api.dto.CreatePolicyCommandRequest;
import com.posadvance.platform.policy.api.enums.PolicyKind;
import com.posadvance.platform.policy.api.enums.PolicyMergeStrategy;
import com.posadvance.platform.policy.api.enums.PolicyOwnerScope;
import com.posadvance.platform.policy.internal.persistence.entity.PolicyDefinition;
import com.posadvance.platform.policy.internal.persistence.repository.PolicyDefinitionRepository;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Service
@Slf4j
@RequiredArgsConstructor
public class PolicyDefinitionService {

        private final PolicyDefinitionRepository definitionRepository;

        @Transactional
        public PolicyDefinition createPolicy(CreatePolicyCommandRequest request, PolicyOwnerScope ownerScope,
                        String ownerId, UUID createdBy) {
                if (request == null || ownerScope == null || ownerScope.name().isBlank() || ownerId.isBlank()) {
                        throw new BusinessException("Dữ liệu không hợp lệ!", HttpStatus.BAD_REQUEST);
                }

                UUID parsedOwnerId = UuidUtils.parseUuid(ownerId, "ownerId không hợp lệ");

                if (definitionRepository.existsByPolicyCodeAndOwnerScopeAndOwnerId(
                                request.getPolicyCode(), ownerScope, parsedOwnerId)) {
                        throw new BusinessException("Policy đã tồn tại trong phạm vi này!", HttpStatus.CONFLICT);
                }

                UUID parsedSourcePolicyId = request.getSourcePolicyId() == null || request.getSourcePolicyId().isBlank()
                                ? null
                                : UuidUtils.parseUuid(request.getSourcePolicyId(), "sourcePolicyId không hợp lệ");

                PolicyKind policyKindRequest = EnumUtils.fromString(PolicyKind.class, request.getPolicyKind());
                PolicyMergeStrategy policyMergeStrategyRequest = EnumUtils.fromString(PolicyMergeStrategy.class,
                                request.getMergeStrategy());

                PolicyDefinition save = PolicyDefinition.builder()
                                .policyCode(request.getPolicyCode())
                                .ruleTypeCode(request.getRuleTypeCode())
                                .policyKind(policyKindRequest)
                                .ownerScope(ownerScope)
                                .ownerId(parsedOwnerId)
                                .createdBy(createdBy)
                                .description(request.getDescription())
                                .sourcePolicyId(parsedSourcePolicyId)
                                .mergeStrategy(policyMergeStrategyRequest)
                                .mandatory(request.getMandatory())
                                .build();
                PolicyDefinition saved = definitionRepository.save(save);
                return saved;
        }
}
