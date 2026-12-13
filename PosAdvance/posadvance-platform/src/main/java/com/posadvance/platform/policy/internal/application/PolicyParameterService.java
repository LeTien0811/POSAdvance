package com.posadvance.platform.policy.internal.application;

import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.policy.api.dto.CreatePolicyCommandRequest;
import com.posadvance.platform.policy.internal.persistence.entity.PolicyVersionParameterEntity;
import com.posadvance.platform.policy.internal.persistence.repository.PolicyVersionParameterRepository;
import com.posadvance.platform.policy.internal.registry.PolicyParameterAssembler;
import com.posadvance.platform.policy.internal.registry.PolicyParameterInput;
import com.posadvance.platform.policy.internal.registry.PolicyRuleRegistry;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Service
@Slf4j
@RequiredArgsConstructor
public class PolicyParameterService {
    private final PolicyVersionParameterRepository parameterRepository;
    private final PolicyRuleRegistry ruleRegistry;
    private final PolicyParameterAssembler assembler;

    public List<PolicyVersionParameterEntity> create(CreatePolicyCommandRequest request, UUID versionId) {
        if (request == null || request.getParameters() == null || versionId == null) {
            throw new BusinessException("Dữ liệu không hợp lệ", HttpStatus.FORBIDDEN);
        }

        List<PolicyParameterInput> validated = ruleRegistry.validate(request.getRuleTypeCode(),
                1, request.getParameters());

        PolicyRuleRegistry.RuleDescriptor rule = ruleRegistry.require(request.getRuleTypeCode());

        List<PolicyVersionParameterEntity> rows = assembler.createRows(versionId, validated);

        List<PolicyVersionParameterEntity> listSaved = parameterRepository.saveAll(rows);
        return listSaved;
    }
}
