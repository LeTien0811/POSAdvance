package com.posadvance.platform.policy.internal.application;

import com.posadvance.platform.policy.api.PolicyPermission;
import com.posadvance.platform.policy.api.dto.CreatePolicyCommandRequest;
import com.posadvance.platform.policy.api.dto.CreatedPolicyResponse;
import com.posadvance.platform.policy.api.dto.ParameterListResponse;
import com.posadvance.platform.policy.api.enums.PolicyOwnerScope;
import com.posadvance.platform.policy.internal.persistence.entity.PolicyDefinition;
import com.posadvance.platform.policy.internal.persistence.entity.PolicyVersion;
import com.posadvance.platform.policy.internal.persistence.entity.PolicyVersionParameterEntity;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.utils.EnumUtils;
import com.posadvance.platform.common.utils.UuidUtils;

@Service
@Slf4j
@RequiredArgsConstructor
public class PolicyCreationService {
        private final PolicyDefinitionService definitionService;
        private final PolicyVersionService versionService;
        private final PolicyParameterService parameterService;
        private final PolicyAuditService auditService;

        @Transactional
        public CreatedPolicyResponse creation(CreatePolicyCommandRequest request, String ownerScope, String ownerId,
                        String createdBy) {
                if (request == null
                                || ownerScope == null
                                || ownerScope.isBlank()
                                || createdBy == null
                                || createdBy.isBlank()) {
                        throw new BusinessException("Dữ liệu không hợp lệ");
                }

                PolicyOwnerScope newOwnerScope = EnumUtils.fromString(PolicyOwnerScope.class, ownerScope);

                UUID parseCreatedId = UuidUtils.parseUuid(createdBy, "CreatedBy không hợp lệ");

                PolicyDefinition definitionSaved = definitionService.createPolicy(request, newOwnerScope, ownerId,
                                parseCreatedId);

                PolicyVersion versionSaved = versionService.write(definitionSaved, request.getFormulaCode(),
                                request.getFormulaVersion(), request.getParameters(),
                                request.getEffectiveFrom(), request.getEffectiveTo(), request.getSourceReference(),
                                parseCreatedId);

                List<PolicyVersionParameterEntity> listVersionParameterSaved = parameterService.create(request,
                                versionSaved.getId());

                auditService.record(definitionSaved.getId(), versionSaved.getId(), parseCreatedId, "POLICY_CREATED",
                                null);

                return toReponse(definitionSaved, versionSaved, listVersionParameterSaved);
        }

        private CreatedPolicyResponse toReponse(PolicyDefinition definitionSaved, PolicyVersion versionSaved,
                        List<PolicyVersionParameterEntity> listVersionParameterSaved) {

                List<ParameterListResponse> listParameter = listVersionParameterSaved == null
                                ? List.of()
                                : listVersionParameterSaved.stream()
                                                .filter(Objects::nonNull)
                                                .map(this::toParameterResponse)
                                                .toList();
                CreatedPolicyResponse response = CreatedPolicyResponse.builder()
                                .policyId(definitionSaved.getId())
                                .versionId(versionSaved.getId())
                                .versionNo(versionSaved.getVersionNo())
                                .status(versionSaved.getStatus().name())
                                .ownerScope(definitionSaved.getOwnerScope().name())
                                .ownerId(definitionSaved.getOwnerId())
                                .ruleTypeCode(definitionSaved.getRuleTypeCode())
                                .parameters(listParameter)
                                .createdAt(definitionSaved.getCreatedAt())
                                .build();

                return response;
        }

        private ParameterListResponse toParameterResponse(PolicyVersionParameterEntity param) {
                return ParameterListResponse.builder()
                                .versionParameterId(param.getId())
                                .parameterKey(param.getParameterKey())
                                .valueDecimal(param.getValueDecimal())
                                .valueBoolean(param.getValueBoolean())
                                .valueText(param.getValueText())
                                .valueUnit(param.getValueUnit())
                                .build();
        }
}
