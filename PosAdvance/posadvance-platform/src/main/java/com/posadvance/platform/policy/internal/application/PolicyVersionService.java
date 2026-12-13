package com.posadvance.platform.policy.internal.application;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.policy.api.FormulaKey;
import com.posadvance.platform.policy.api.FormulaRegistry;
import com.posadvance.platform.policy.api.FormulaCompatibilityResult;
import com.posadvance.platform.policy.api.enums.PolicyLifecycleStatus;
import com.posadvance.platform.policy.internal.persistence.entity.PolicyDefinition;
import com.posadvance.platform.policy.internal.persistence.entity.PolicyVersion;
import com.posadvance.platform.policy.internal.persistence.repository.PolicyVersionRepository;
import com.posadvance.platform.policy.internal.registry.PolicyParameterInput;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Service
@Slf4j
@RequiredArgsConstructor
public class PolicyVersionService {
        private final PolicyVersionRepository versionRepository;
        private final FormulaRegistry formulaRegistry;

        @Transactional
        public PolicyVersion write(PolicyDefinition policySaved,
                        String formulaCode, Integer formulaVersion, List<PolicyParameterInput> parameters,
                        Instant effectiveFrom,
                        Instant effectiveTo, String sourceReference, UUID createdBy) {

                if (policySaved == null || policySaved.getId() == null) {
                        throw new BusinessException(
                                        "Policy Definition chưa hợp lệ");
                }

                String normalizedFormulaCode = formulaCode == null || formulaCode.isBlank()
                                ? null
                                : formulaCode.trim();

                boolean hasFormula = normalizedFormulaCode != null;
                boolean hasFormulaVersion = formulaVersion != null;

                if (hasFormula != hasFormulaVersion) {
                        throw new BusinessException(
                                        "FormulaCode và FormulaVersion phải đi cùng nhau");
                }

                if (hasFormulaVersion && formulaVersion < 1) {
                        throw new BusinessException(
                                        "FormulaVersion phải lớn hơn hoặc bằng 1");
                }

                if (hasFormula) {
                        FormulaKey fKey = new FormulaKey(normalizedFormulaCode, formulaVersion);
                        if (!formulaRegistry.isRegistered(fKey)) {
                                throw new BusinessException("FORMULA_NOT_REGISTERED: Formula " + fKey + " chưa được đăng ký trong hệ thống");
                        }
                        FormulaCompatibilityResult comp = formulaRegistry.checkCompatibility(fKey, policySaved.getRuleTypeCode(), 1);
                        if (!comp.isCompatible()) {
                                throw new BusinessException("FORMULA_INCOMPATIBLE: " + String.join("; ", comp.getViolations()));
                        }
                }

                int versionNo = 1;
                UUID basedOnSourceVersionId = null;

                PolicyVersion save = PolicyVersion.builder()
                                .policyId(policySaved.getId())
                                .versionNo(versionNo)
                                .basedOnSourceVersionId(
                                                basedOnSourceVersionId)
                                .status(PolicyLifecycleStatus.DRAFT)
                                .formulaCode(formulaCode)
                                .formulaVersion(formulaVersion)
                                .createdBy(createdBy)
                                .effectiveFrom(effectiveFrom)
                                .effectiveTo(effectiveTo)
                                .sourceReference(sourceReference).build();
                versionRepository.save(save);
                return save;
        }
}
