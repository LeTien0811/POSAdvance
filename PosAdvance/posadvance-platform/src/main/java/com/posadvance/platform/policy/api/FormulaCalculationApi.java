package com.posadvance.platform.policy.api;

import com.posadvance.platform.policy.api.spi.TypedFormula;

import java.util.Optional;
import java.util.Set;

/**
 * Public SPI/API cho việc đăng ký, quản lý và thực thi công thức chính sách (PM-08 / PM-13).
 * Cung cấp cầu nối thuận tiện giữa FormulaRegistry và FormulaExecutor.
 */
public interface FormulaCalculationApi {

    /**
     * Tra cứu một TypedFormula theo mã công thức và phiên bản.
     */
    Optional<TypedFormula<?, ?>> findFormula(String formulaCode, int formulaVersion);

    /**
     * Lấy danh sách các mã công thức được hỗ trợ cho một RuleType.
     */
    Set<String> getSupportedFormulaCodes(String ruleTypeCode);

    /**
     * Kiểm tra tính tương thích giữa RuleType và Formula.
     */
    boolean isFormulaCompatible(String ruleTypeCode, String formulaCode, int formulaVersion);

    /**
     * Thực thi tính toán thuần túy của Formula.
     */
    <I, O> FormulaResult<O> execute(FormulaKey key, FormulaExecutionInput<I> input, FormulaContext context);
}
