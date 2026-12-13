package com.posadvance.platform.policy.internal.formula;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.policy.api.*;
import com.posadvance.platform.policy.api.spi.TypedFormula;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.Collections;

/**
 * Triển khai điều phối thực thi công thức an toàn và thuần túy (PM-08 Formula Executor).
 * - Kiểm tra tính sẵn sàng (Availability) và tương thích (Compatibility).
 * - Áp dụng ngữ cảnh làm tròn (Scale, RoundingMode, Currency).
 * - Bắt các lỗi số học (chia cho 0, overflow).
 * - Đảm bảo deterministic: Cùng input + context luôn cho cùng một kết quả.
 * - Không gây side-effect, không đọc/ghi cơ sở dữ liệu.
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class DefaultFormulaExecutor implements FormulaExecutor {

    private final FormulaRegistry formulaRegistry;

    @Override
    public <I, O> FormulaResult<O> execute(
            FormulaKey key,
            FormulaExecutionInput<I> input,
            FormulaContext context) {
        return execute(key, null, null, input, context);
    }

    @Override
    @SuppressWarnings("unchecked")
    public <I, O> FormulaResult<O> execute(
            FormulaKey key,
            String ruleTypeCode,
            Integer parameterSchemaVersion,
            FormulaExecutionInput<I> input,
            FormulaContext context) {

        if (key == null) {
            return FormulaResult.failure(null, "INVALID_FORMULA_KEY", "FormulaKey không được null");
        }

        // 1. Kiểm tra tính tương thích nếu có truyền RuleTypeCode
        if (ruleTypeCode != null && !ruleTypeCode.isBlank()) {
            FormulaCompatibilityResult comp = formulaRegistry.checkCompatibility(key, ruleTypeCode, parameterSchemaVersion);
            if (!comp.isCompatible()) {
                String errorMsg = String.join("; ", comp.getViolations());
                log.warn("Thực thi công thức thất bại do không tương thích: {}", errorMsg);
                return FormulaResult.failure(key, "FORMULA_INCOMPATIBLE", errorMsg);
            }
        }

        // 2. Tra cứu implementation
        TypedFormula<?, ?> rawFormula;
        try {
            rawFormula = formulaRegistry.require(key);
        } catch (BusinessException ex) {
            return FormulaResult.failure(key, "FORMULA_NOT_REGISTERED", ex.getMessage());
        }

        TypedFormula<I, O> formula;
        try {
            formula = (TypedFormula<I, O>) rawFormula;
        } catch (ClassCastException ex) {
            log.error("Lỗi ép kiểu TypedFormula cho key {}: {}", key, ex.getMessage());
            return FormulaResult.failure(key, "INVALID_FORMULA_CONTRACT", "Kiểu dữ liệu Facts không khớp với khai báo của Formula");
        }

        // 3. Chuẩn hóa ngữ cảnh tính toán
        FormulaContext effectiveContext = (context != null) ? context : FormulaContext.defaultVnd();

        // 4. Thực thi tính toán thuần túy
        try {
            return formula.execute(input, effectiveContext);
        } catch (ArithmeticException ex) {
            log.error("Lỗi số học trong khi thực thi Formula {}: {}", key, ex.getMessage());
            return FormulaResult.failure(key, "DIVISION_BY_ZERO", "Lỗi chia cho 0 hoặc tràn số học: " + ex.getMessage());
        } catch (BusinessException ex) {
            log.warn("Lỗi nghiệp vụ khi thực thi Formula {}: {}", key, ex.getMessage());
            return FormulaResult.failure(key, "FORMULA_BUSINESS_ERROR", ex.getMessage());
        } catch (Exception ex) {
            log.error("Lỗi không mong muốn khi thực thi Formula {}: {}", key, ex.getMessage(), ex);
            return FormulaResult.failure(key, "FORMULA_EXECUTION_FAILED", "Lỗi thực thi công thức: " + ex.getMessage());
        }
    }
}
