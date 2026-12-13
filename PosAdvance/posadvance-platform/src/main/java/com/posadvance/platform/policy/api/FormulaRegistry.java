package com.posadvance.platform.policy.api;

import com.posadvance.platform.policy.api.spi.TypedFormula;

import java.util.List;
import java.util.Optional;

/**
 * Public Java API cho Formula Registry (PM-08).
 * Quản lý vòng đời đăng ký, tra cứu implementation và xác minh tính tương thích của công thức Java.
 */
public interface FormulaRegistry {

    /**
     * Lấy metadata định nghĩa của một Formula theo FormulaKey.
     */
    FormulaDefinition getDefinition(FormulaKey key);

    /**
     * Lấy TypedFormula implementation đã đăng ký. Ném BusinessException nếu không tồn tại.
     */
    TypedFormula<?, ?> require(FormulaKey key);

    /**
     * Tìm TypedFormula implementation theo FormulaKey.
     */
    Optional<TypedFormula<?, ?>> find(FormulaKey key);

    /**
     * Kiểm tra một FormulaKey đã được đăng ký trong hệ thống hay chưa.
     */
    boolean isRegistered(FormulaKey key);

    /**
     * Liệt kê tất cả FormulaDefinition đang có trong hệ thống.
     */
    List<FormulaDefinition> listDefinitions();

    /**
     * Tìm tất cả FormulaDefinition tương thích với một RuleTypeCode.
     */
    List<FormulaDefinition> findByRuleType(String ruleTypeCode);

    /**
     * Kiểm tra tính tương thích giữa FormulaKey, RuleTypeCode và ParameterSchemaVersion.
     */
    FormulaCompatibilityResult checkCompatibility(
            FormulaKey key,
            String ruleTypeCode,
            Integer parameterSchemaVersion
    );
}
