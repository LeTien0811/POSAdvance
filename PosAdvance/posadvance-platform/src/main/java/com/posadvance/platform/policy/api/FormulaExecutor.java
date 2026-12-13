package com.posadvance.platform.policy.api;

/**
 * Public Java API cho việc điều phối thực thi công thức (Formula Executor - PM-08).
 * Thực hiện tính toán thuần túy (pure calculation), áp dụng context làm tròn và đảm bảo deterministic.
 */
public interface FormulaExecutor {

    /**
     * Thực thi tính toán công thức theo FormulaKey.
     */
    <I, O> FormulaResult<O> execute(
            FormulaKey key,
            FormulaExecutionInput<I> input,
            FormulaContext context
    );

    /**
     * Thực thi tính toán có kiểm tra tương thích trước với RuleTypeCode và ParameterSchemaVersion.
     */
    <I, O> FormulaResult<O> execute(
            FormulaKey key,
            String ruleTypeCode,
            Integer parameterSchemaVersion,
            FormulaExecutionInput<I> input,
            FormulaContext context
    );
}
