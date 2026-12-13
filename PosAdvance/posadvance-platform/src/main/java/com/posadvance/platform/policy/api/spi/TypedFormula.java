package com.posadvance.platform.policy.api.spi;

import com.posadvance.platform.policy.api.*;

import java.util.Map;

/**
 * Service Provider Interface (SPI) cho các Formula Java nghiệp vụ trong PosAdvance (PM-08).
 * Duy trì tương thích ngược 100% với contract code(), version(), calculate(I input).
 */
public interface TypedFormula<I, O> {

    /**
     * Mã định danh của công thức (ví dụ: "PERCENTAGE_DISCOUNT", "GROSS_MARGIN_PRICING").
     */
    String code();

    /**
     * Phiên bản công thức (ví dụ: 1, 2). Bắt đầu từ 1.
     */
    int version();

    /**
     * Phương thức tính toán gốc thuần túy trên facts đầu vào.
     */
    O calculate(I input);

    /**
     * FormulaKey định danh bất biến (cặp code + version).
     */
    default FormulaKey key() {
        return new FormulaKey(code(), version());
    }

    /**
     * Metadata chi tiết của công thức.
     */
    FormulaDefinition definition();

    /**
     * Thực thi tính toán hoàn chỉnh với dữ liệu facts, tham số tĩnh và ngữ cảnh làm tròn.
     */
    default FormulaResult<O> execute(FormulaExecutionInput<I> input, FormulaContext context) {
        I facts = (input != null) ? input.getFacts() : null;
        O result = calculate(facts);
        return FormulaResult.success(key(), result, Map.of());
    }
}
