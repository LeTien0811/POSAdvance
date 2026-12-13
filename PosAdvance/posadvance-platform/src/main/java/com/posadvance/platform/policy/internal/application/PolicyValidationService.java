package com.posadvance.platform.policy.internal.application;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.policy.api.PolicyValidationApi;
import com.posadvance.platform.policy.api.dto.*;
import com.posadvance.platform.policy.internal.registry.PolicyRuleRegistry;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * Service triển khai Public API PolicyValidationApi (PM-13).
 * Cung cấp tra cứu RuleType, Parameter Schema, kiểm tra xung đột và kiểm tra tương thích.
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class PolicyValidationService implements PolicyValidationApi {

    private final PolicyRuleRegistry ruleRegistry;
    private final PolicyConflictChecker conflictChecker;
    private final com.posadvance.platform.policy.api.FormulaRegistry formulaRegistry;

    @Override
    public List<RuleTypeSummaryResponse> getSupportedRuleTypes() {
        return ruleRegistry.catalog().stream()
                .map(ruleRegistry::toSummary)
                .toList();
    }

    @Override
    public RuleTypeSummaryResponse getRuleTypeSummary(String ruleTypeCode) {
        if (ruleTypeCode == null || ruleTypeCode.isBlank()) {
            throw new BusinessException("Mã loại quy tắc không được để trống", HttpStatus.BAD_REQUEST);
        }
        try {
            PolicyRuleRegistry.RuleDescriptor rule = ruleRegistry.require(ruleTypeCode);
            return ruleRegistry.toSummary(rule);
        } catch (IllegalArgumentException ex) {
            throw new BusinessException("Không tìm thấy RuleType: " + ruleTypeCode, HttpStatus.NOT_FOUND);
        }
    }

    @Override
    public ParameterSchemaResponse getParameterSchema(String ruleTypeCode, int schemaVersion) {
        if (ruleTypeCode == null || ruleTypeCode.isBlank()) {
            throw new BusinessException("Mã loại quy tắc không được để trống", HttpStatus.BAD_REQUEST);
        }
        try {
            PolicyRuleRegistry.RuleDescriptor rule = ruleRegistry.require(ruleTypeCode);
            if (rule.schemaVersion() != schemaVersion) {
                throw new BusinessException("Phiên bản schema " + schemaVersion + " không được hỗ trợ cho " + ruleTypeCode
                        + " (phiên bản hiện hành: " + rule.schemaVersion() + ")", HttpStatus.BAD_REQUEST);
            }
            return ruleRegistry.toSchema(rule);
        } catch (IllegalArgumentException ex) {
            throw new BusinessException("Không tìm thấy RuleType: " + ruleTypeCode, HttpStatus.NOT_FOUND);
        }
    }

    @Override
    public ValidationResult validateConfiguration(RuleConfigurationValidationRequest request) {
        if (request == null) {
            throw new BusinessException("Yêu cầu kiểm tra cấu hình không được để trống", HttpStatus.BAD_REQUEST);
        }

        String kindStr = request.getPolicyKind() != null ? request.getPolicyKind().name() : null;
        String mergeStr = request.getMergeStrategy() != null ? request.getMergeStrategy().name() : null;

        ValidationResult result = ruleRegistry.validateDetailed(
                request.getRuleTypeCode(),
                request.getSchemaVersion(),
                kindStr,
                mergeStr,
                request.getParameters(),
                request.getFormulaCode(),
                request.getFormulaVersion());

        // Kiểm tra bổ sung qua FormulaRegistry nếu có cấu hình Formula
        if (request.getFormulaCode() != null && !request.getFormulaCode().isBlank()
                && request.getFormulaVersion() != null && request.getFormulaVersion() >= 1) {
            com.posadvance.platform.policy.api.FormulaKey fKey = new com.posadvance.platform.policy.api.FormulaKey(
                    request.getFormulaCode(), request.getFormulaVersion());
            com.posadvance.platform.policy.api.FormulaCompatibilityResult comp = formulaRegistry.checkCompatibility(
                    fKey, request.getRuleTypeCode(), request.getSchemaVersion() != null ? request.getSchemaVersion() : 1);

            if (!comp.isCompatible()) {
                List<ValidationViolation> currentViolations = new java.util.ArrayList<>(result.getViolations());
                for (String v : comp.getViolations()) {
                    currentViolations.add(ValidationViolation.builder()
                            .field("formulaCode")
                            .code("FORMULA_COMPATIBILITY_ERROR")
                            .message(v)
                            .build());
                }
                return ValidationResult.invalid(currentViolations);
            }
        }

        return result;
    }

    @Override
    public PolicyConflictResponse checkConflicts(PolicyConflictCheckRequest request) {
        if (request == null) {
            throw new BusinessException("Yêu cầu kiểm tra xung đột không được để trống", HttpStatus.BAD_REQUEST);
        }
        return conflictChecker.check(request);
    }

    @Override
    public boolean isFormulaCompatible(String ruleTypeCode, String formulaCode, Integer formulaVersion) {
        return ruleRegistry.isFormulaCompatible(ruleTypeCode, formulaCode, formulaVersion);
    }
}
