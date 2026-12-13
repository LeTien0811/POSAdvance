package com.posadvance.platform.policy.internal.webs;

import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.security.RequirePermission;
import com.posadvance.platform.policy.api.PolicyPermission;
import com.posadvance.platform.policy.api.PolicyValidationApi;
import com.posadvance.platform.policy.api.dto.*;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * Controller phục vụ danh mục RuleType, Parameter Schema và tiền kiểm tra xung đột / validation (PM-13).
 */
@RestController
@RequestMapping("/api/v1/policies")
@Slf4j
@RequiredArgsConstructor
public class PolicySimulationController {

    private final CurrentActorContextProvider currentActorContextProvider;
    private final PolicyValidationApi validationApi;
    private final com.posadvance.platform.policy.api.FormulaRegistry formulaRegistry;

    /**
     * Tra cứu danh mục tất cả RuleType được hệ thống hỗ trợ.
     * GET /api/v1/policies/rule-types
     */
    @GetMapping("/rule-types")
    @RequirePermission(action = PolicyPermission.POLICY_CATALOG, resourceType = "POLICY")
    public ResponseEntity<List<RuleTypeSummaryResponse>> getSupportedRuleTypes() {
        validateActorContext();
        List<RuleTypeSummaryResponse> response = validationApi.getSupportedRuleTypes();
        return ResponseEntity.ok(response);
    }

    /**
     * Tra cứu thông tin chi tiết của một RuleType cụ thể.
     * GET /api/v1/policies/rule-types/{code}
     */
    @GetMapping("/rule-types/{code}")
    @RequirePermission(action = PolicyPermission.POLICY_CATALOG, resourceType = "POLICY")
    public ResponseEntity<RuleTypeSummaryResponse> getRuleTypeSummary(@PathVariable("code") String code) {
        validateActorContext();
        RuleTypeSummaryResponse response = validationApi.getRuleTypeSummary(code);
        return ResponseEntity.ok(response);
    }

    /**
     * Tra cứu Parameter Schema của một RuleType theo schemaVersion.
     * GET /api/v1/policies/rule-types/{code}/schema?schemaVersion=1
     */
    @GetMapping("/rule-types/{code}/schema")
    @RequirePermission(action = PolicyPermission.POLICY_CATALOG, resourceType = "POLICY")
    public ResponseEntity<ParameterSchemaResponse> getParameterSchema(
            @PathVariable("code") String code,
            @RequestParam(value = "schemaVersion", required = false, defaultValue = "1") int schemaVersion) {
        validateActorContext();
        ParameterSchemaResponse response = validationApi.getParameterSchema(code, schemaVersion);
        return ResponseEntity.ok(response);
    }

    /**
     * Tiền kiểm tra (preflight validation) tính hợp lệ của cấu hình quy tắc và toàn bộ tham số.
     * POST /api/v1/policies/validation/preflight
     */
    @PostMapping("/validation/preflight")
    @RequirePermission(action = PolicyPermission.POLICY_SIMULATION, resourceType = "POLICY")
    public ResponseEntity<ValidationResult> preflightValidate(
            @RequestBody @Valid RuleConfigurationValidationRequest request) {
        validateActorContext();
        ValidationResult response = validationApi.validateConfiguration(request);
        return ResponseEntity.ok(response);
    }

    /**
     * Kiểm tra xung đột chính sách (Merchant làm suy yếu System, vi phạm min/max, trùng lặp hiệu lực).
     * POST /api/v1/policies/validation/conflicts
     */
    @PostMapping("/validation/conflicts")
    @RequirePermission(action = PolicyPermission.POLICY_SIMULATION, resourceType = "POLICY")
    public ResponseEntity<PolicyConflictResponse> checkConflicts(
            @RequestBody @Valid PolicyConflictCheckRequest request) {
        validateActorContext();
        PolicyConflictResponse response = validationApi.checkConflicts(request);
        return ResponseEntity.ok(response);
    }

    /**
     * Tra cứu danh sách tất cả FormulaDefinition đã được đăng ký trong hệ thống (PM-08).
     * GET /api/v1/policies/formulas
     */
    @GetMapping("/formulas")
    @RequirePermission(action = PolicyPermission.POLICY_CATALOG, resourceType = "POLICY")
    public ResponseEntity<List<com.posadvance.platform.policy.api.FormulaDefinition>> listFormulas() {
        validateActorContext();
        List<com.posadvance.platform.policy.api.FormulaDefinition> response = formulaRegistry.listDefinitions();
        return ResponseEntity.ok(response);
    }

    /**
     * Tra cứu chi tiết một FormulaDefinition theo formulaCode và formulaVersion (PM-08).
     * GET /api/v1/policies/formulas/{code}/{version}
     */
    @GetMapping("/formulas/{code}/{version}")
    @RequirePermission(action = PolicyPermission.POLICY_CATALOG, resourceType = "POLICY")
    public ResponseEntity<com.posadvance.platform.policy.api.FormulaDefinition> getFormulaDefinition(
            @PathVariable("code") String code,
            @PathVariable("version") int version) {
        validateActorContext();
        com.posadvance.platform.policy.api.FormulaDefinition response = formulaRegistry.getDefinition(
                new com.posadvance.platform.policy.api.FormulaKey(code, version));
        return ResponseEntity.ok(response);
    }

    /**
     * Tra cứu danh sách FormulaDefinition hỗ trợ cho một RuleTypeCode cụ thể (PM-08).
     * GET /api/v1/policies/formulas/by-rule-type/{ruleTypeCode}
     */
    @GetMapping("/formulas/by-rule-type/{ruleTypeCode}")
    @RequirePermission(action = PolicyPermission.POLICY_CATALOG, resourceType = "POLICY")
    public ResponseEntity<List<com.posadvance.platform.policy.api.FormulaDefinition>> getFormulasByRuleType(
            @PathVariable("ruleTypeCode") String ruleTypeCode) {
        validateActorContext();
        List<com.posadvance.platform.policy.api.FormulaDefinition> response = formulaRegistry.findByRuleType(ruleTypeCode);
        return ResponseEntity.ok(response);
    }

    /**
     * Kiểm tra tính tương thích của FormulaKey với RuleTypeCode và ParameterSchemaVersion (PM-08 / PM-13).
     * GET /api/v1/policies/formulas/{code}/{version}/compatibility?ruleTypeCode=...&schemaVersion=1
     */
    @GetMapping("/formulas/{code}/{version}/compatibility")
    @RequirePermission(action = PolicyPermission.POLICY_CATALOG, resourceType = "POLICY")
    public ResponseEntity<com.posadvance.platform.policy.api.FormulaCompatibilityResult> checkFormulaCompatibility(
            @PathVariable("code") String code,
            @PathVariable("version") int version,
            @RequestParam("ruleTypeCode") String ruleTypeCode,
            @RequestParam(value = "schemaVersion", required = false, defaultValue = "1") int schemaVersion) {
        validateActorContext();
        com.posadvance.platform.policy.api.FormulaCompatibilityResult response = formulaRegistry.checkCompatibility(
                new com.posadvance.platform.policy.api.FormulaKey(code, version),
                ruleTypeCode,
                schemaVersion
        );
        return ResponseEntity.ok(response);
    }

    private CurrentActorContext validateActorContext() {
        CurrentActorContext actor = currentActorContextProvider.current();
        if (actor == null || actor.keycloakUserId() == null) {
            throw new BusinessException("Không tìm thấy thông tin xác thực của Actor", HttpStatus.UNAUTHORIZED);
        }
        return actor;
    }
}
