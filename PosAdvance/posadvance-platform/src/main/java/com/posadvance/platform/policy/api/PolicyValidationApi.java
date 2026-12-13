package com.posadvance.platform.policy.api;

import com.posadvance.platform.policy.api.dto.*;

import java.util.List;

/**
 * Public Java API cho Registry và Validation tập trung của Policy Manager (PM-13).
 * Cung cấp tra cứu RuleType, Parameter Schema, kiểm tra tương thích, kiểm tra xung đột
 * và tiền kiểm tra cấu hình tham số cho PM-01, PM-02, PM-03, PM-08 và các Use Case sau này.
 */
public interface PolicyValidationApi {

    /**
     * Lấy toàn bộ danh mục RuleType được hệ thống hỗ trợ.
     */
    List<RuleTypeSummaryResponse> getSupportedRuleTypes();

    /**
     * Lấy thông tin chi tiết và metadata của một RuleType cụ thể.
     */
    RuleTypeSummaryResponse getRuleTypeSummary(String ruleTypeCode);

    /**
     * Lấy Parameter Schema của một RuleType theo schemaVersion.
     */
    ParameterSchemaResponse getParameterSchema(String ruleTypeCode, int schemaVersion);

    /**
     * Tiền kiểm tra (preflight validation) tính hợp lệ của cấu hình quy tắc và toàn bộ tham số.
     */
    ValidationResult validateConfiguration(RuleConfigurationValidationRequest request);

    /**
     * Kiểm tra các xung đột tiềm ẩn (phạm vi Merchant làm suy yếu System, min > max, trùng lặp thời gian hiệu lực).
     */
    PolicyConflictResponse checkConflicts(PolicyConflictCheckRequest request);

    /**
     * Kiểm tra tính tương thích của Formula đối với RuleType.
     */
    boolean isFormulaCompatible(String ruleTypeCode, String formulaCode, Integer formulaVersion);
}
