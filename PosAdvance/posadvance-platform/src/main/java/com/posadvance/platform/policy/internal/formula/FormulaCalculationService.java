package com.posadvance.platform.policy.internal.formula;

import com.posadvance.platform.policy.api.*;
import com.posadvance.platform.policy.api.spi.TypedFormula;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.Optional;
import java.util.Set;

/**
 * Triển khai quản lý công thức chính sách (Formula Calculation Service - PM-08 / PM-13).
 * Đóng vai trò Facade kết nối giữa FormulaRegistry và FormulaExecutor.
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class FormulaCalculationService implements FormulaCalculationApi {

    private final FormulaRegistry formulaRegistry;
    private final FormulaExecutor formulaExecutor;

    @Override
    public Optional<TypedFormula<?, ?>> findFormula(String formulaCode, int formulaVersion) {
        if (formulaCode == null || formulaVersion < 1) {
            return Optional.empty();
        }
        return formulaRegistry.find(new FormulaKey(formulaCode, formulaVersion));
    }

    @Override
    public Set<String> getSupportedFormulaCodes(String ruleTypeCode) {
        if (ruleTypeCode == null || ruleTypeCode.isBlank()) {
            return Set.of();
        }
        return formulaRegistry.findByRuleType(ruleTypeCode).stream()
                .map(d -> d.getKey().getFormulaCode())
                .collect(java.util.stream.Collectors.toSet());
    }

    @Override
    public boolean isFormulaCompatible(String ruleTypeCode, String formulaCode, int formulaVersion) {
        if (formulaCode == null || formulaVersion < 1) {
            return false;
        }
        FormulaCompatibilityResult result = formulaRegistry.checkCompatibility(
                new FormulaKey(formulaCode, formulaVersion),
                ruleTypeCode,
                null
        );
        return result.isCompatible();
    }

    @Override
    public <I, O> FormulaResult<O> execute(FormulaKey key, FormulaExecutionInput<I> input, FormulaContext context) {
        return formulaExecutor.execute(key, input, context);
    }
}
