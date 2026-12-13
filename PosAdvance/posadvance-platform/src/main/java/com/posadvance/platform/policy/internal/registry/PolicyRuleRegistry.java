package com.posadvance.platform.policy.internal.registry;

import com.posadvance.platform.policy.api.dto.ParameterDraftInput;
import com.posadvance.platform.policy.api.dto.ParameterSchemaResponse;
import com.posadvance.platform.policy.api.dto.ParameterSpecResponse;
import com.posadvance.platform.policy.api.dto.RuleTypeSummaryResponse;
import com.posadvance.platform.policy.api.dto.ValidationResult;
import com.posadvance.platform.policy.api.dto.ValidationViolation;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.*;
import java.util.stream.Collectors;

/**
 * PosAdvance RuleType metadata catalog V1 / PM-13 Registry.
 * - One PolicyDefinition = one atomic business rule.
 * - One PolicyVersion = 0..N typed parameter rows; required parameters enforced here.
 * - Rule metadata is registered in Java and cannot be invented by frontend input.
 * - Keeps policyKind and mergeStrategy managed on PolicyDefinition; Registry validates compatibility.
 * - Backwards-compatible with PM-01, PM-02, and PM-03 callers.
 */
@Component
public final class PolicyRuleRegistry {

    public enum ValueType {
        DECIMAL, BOOLEAN, TEXT
    }

    public enum Domain {
        PROMOTION, PRICING, INVENTORY, PAYMENT, SHIFT, ORDER
    }

    public enum OwnerScope {
        SYSTEM, MERCHANT, STORE
    }

    public enum ImplementationStatus {
        REFERENCE_EVALUATOR_ONLY, METADATA_ONLY
    }

    public record ParameterSpec(
            String key,
            String type,
            String unit,
            boolean required,
            BigDecimal minimum,
            BigDecimal maximum,
            Set<String> allowedValues,
            String description) {
        public ParameterSpec {
            Objects.requireNonNull(key, "Parameter key");
            Objects.requireNonNull(type, "Parameter type");
            Objects.requireNonNull(description, "Description");
            allowedValues = allowedValues == null ? Set.of() : Set.copyOf(allowedValues);
            ValueType.valueOf(type);
            if (!"DECIMAL".equals(type) && unit != null)
                throw new IllegalArgumentException("Only DECIMAL may have unit");
            if (!"TEXT".equals(type) && !allowedValues.isEmpty())
                throw new IllegalArgumentException("Only TEXT supports allowedValues");
        }
    }

    public record RuleDescriptor(
            String code,
            String policyKind,
            String mergeStrategy,
            int schemaVersion,
            Map<String, ParameterSpec> parameters,
            Domain domain,
            String description,
            Set<OwnerScope> allowedOwnerScopes,
            ImplementationStatus implementationStatus,
            String resolutionSemantics,
            Set<String> allowedPolicyKinds,
            Set<String> allowedMergeStrategies,
            boolean requiresFormula,
            Set<String> supportedFormulaCodes) {

        public RuleDescriptor(
                String code,
                String policyKind,
                String mergeStrategy,
                int schemaVersion,
                Map<String, ParameterSpec> parameters,
                Domain domain,
                String description,
                Set<OwnerScope> allowedOwnerScopes,
                ImplementationStatus implementationStatus,
                String resolutionSemantics) {
            this(code, policyKind, mergeStrategy, schemaVersion, parameters, domain, description,
                    allowedOwnerScopes, implementationStatus, resolutionSemantics,
                    Set.of(policyKind), Set.of(mergeStrategy), false, Set.of());
        }

        public RuleDescriptor {
            Objects.requireNonNull(code);
            Objects.requireNonNull(policyKind);
            Objects.requireNonNull(mergeStrategy);
            Objects.requireNonNull(parameters);
            Objects.requireNonNull(domain);
            Objects.requireNonNull(description);
            Objects.requireNonNull(implementationStatus);
            Objects.requireNonNull(resolutionSemantics);
            if (schemaVersion < 1 || parameters.isEmpty())
                throw new IllegalArgumentException("Invalid registered schema");
            parameters = Map.copyOf(parameters);
            allowedOwnerScopes = allowedOwnerScopes == null || allowedOwnerScopes.isEmpty()
                    ? EnumSet.allOf(OwnerScope.class) : Set.copyOf(allowedOwnerScopes);
            allowedPolicyKinds = allowedPolicyKinds == null || allowedPolicyKinds.isEmpty()
                    ? Set.of(policyKind) : Set.copyOf(allowedPolicyKinds);
            allowedMergeStrategies = allowedMergeStrategies == null || allowedMergeStrategies.isEmpty()
                    ? Set.of(mergeStrategy) : Set.copyOf(allowedMergeStrategies);
            supportedFormulaCodes = supportedFormulaCodes == null ? Set.of() : Set.copyOf(supportedFormulaCodes);
            for (Map.Entry<String, ParameterSpec> e : parameters.entrySet()) {
                if (!e.getKey().equals(e.getValue().key()))
                    throw new IllegalArgumentException("Parameter key mismatch: " + e.getKey());
            }
        }
    }

    private final Map<String, RuleDescriptor> types;

    public PolicyRuleRegistry() {
        LinkedHashMap<String, RuleDescriptor> catalog = new LinkedHashMap<>();

        // 1. PROMOTION_MAX_DISCOUNT_PERCENT
        register(catalog, ruleWithFormulas("PROMOTION_MAX_DISCOUNT_PERCENT", Domain.PROMOTION,
                "CONSTRAINT", "MIN_CAP", "Mức giảm tối đa theo phần trăm",
                ImplementationStatus.REFERENCE_EVALUATOR_ONLY,
                Set.of("PERCENTAGE_DISCOUNT"),
                dec("maxPercent", "PERCENT", "0", "100", true, "Giới hạn phần trăm giảm tối đa")));

        // 2. PROMOTION_MAX_DISCOUNT_AMOUNT
        register(catalog, rule("PROMOTION_MAX_DISCOUNT_AMOUNT", Domain.PROMOTION,
                "CONSTRAINT", "MIN_CAP", "Mức giảm tối đa theo số tiền",
                ImplementationStatus.METADATA_ONLY,
                dec("maxAmount", "VND", "0", "9999999999999999", true, "Giới hạn số tiền giảm tối đa")));

        // 3. PROMOTION_DISCOUNT_PERCENT_RANGE
        register(catalog, rule("PROMOTION_DISCOUNT_PERCENT_RANGE", Domain.PROMOTION,
                "CONSTRAINT", "INTERSECT", "Khoảng tỷ lệ giảm được phép",
                ImplementationStatus.METADATA_ONLY,
                dec("minPercent", "PERCENT", "0", "100", true, "Tỷ lệ giảm tối thiểu"),
                dec("maxPercent", "PERCENT", "0", "100", true, "Tỷ lệ giảm tối đa")));

        // 4. PROMOTION_ALLOW_STACKING
        register(catalog, rule("PROMOTION_ALLOW_STACKING", Domain.PROMOTION,
                "CONSTRAINT", "FALSE_WINS", "Có cho phép áp dụng đồng thời nhiều khuyến mãi",
                ImplementationStatus.METADATA_ONLY,
                bool("allowed", "Cho phép cộng dồn khuyến mãi")));

        // 5. PROMOTION_MANAGER_APPROVAL_THRESHOLD_PERCENT
        register(catalog, rule("PROMOTION_MANAGER_APPROVAL_THRESHOLD_PERCENT", Domain.PROMOTION,
                "APPROVAL", "MIN_CAP", "Giảm giá vượt ngưỡng phải được quản lý phê duyệt",
                ImplementationStatus.METADATA_ONLY,
                dec("thresholdPercent", "PERCENT", "0", "100", true, "Ngưỡng phần trăm kích hoạt phê duyệt")));

        // 6. PRICING_MAX_MANUAL_OVERRIDE_PERCENT
        register(catalog, rule("PRICING_MAX_MANUAL_OVERRIDE_PERCENT", Domain.PRICING,
                "CONSTRAINT", "MIN_CAP", "Giới hạn tỷ lệ chỉnh sửa giá thủ công",
                ImplementationStatus.METADATA_ONLY,
                dec("maxPercent", "PERCENT", "0", "100", true, "Phần trăm điều chỉnh giá tối đa")));

        // 7. PRICING_MIN_GROSS_MARGIN_PERCENT
        register(catalog, ruleWithFormulas("PRICING_MIN_GROSS_MARGIN_PERCENT", Domain.PRICING,
                "CONSTRAINT", "MAX_FLOOR", "Biên lợi nhuận gộp tối thiểu",
                ImplementationStatus.METADATA_ONLY,
                Set.of("GROSS_MARGIN_PRICING"),
                dec("minMarginPercent", "PERCENT", "0", "100", true, "Biên lợi nhuận tối thiểu cần đạt")));

        // 8. PRICING_ALLOW_BELOW_COST
        register(catalog, rule("PRICING_ALLOW_BELOW_COST", Domain.PRICING,
                "CONSTRAINT", "FALSE_WINS", "Cho phép bán dưới giá vốn",
                ImplementationStatus.METADATA_ONLY,
                bool("allowed", "Cho phép định giá thấp hơn giá vốn")));

        // 9. INVENTORY_MAX_MANUAL_ADJUSTMENT_QUANTITY
        register(catalog, rule("INVENTORY_MAX_MANUAL_ADJUSTMENT_QUANTITY", Domain.INVENTORY,
                "CONSTRAINT", "MIN_CAP", "Giới hạn số lượng điều chỉnh kho thủ công",
                ImplementationStatus.METADATA_ONLY,
                dec("maxQuantity", "BASE_UNIT", "0", "9999999999999999", true,
                        "Số lượng theo đơn vị cơ sở của sản phẩm")));

        // 10. INVENTORY_ADJUSTMENT_APPROVAL_POLICY
        register(catalog, rule("INVENTORY_ADJUSTMENT_APPROVAL_POLICY", Domain.INVENTORY,
                "APPROVAL", "DOMAIN_DEFINED", "Quy tắc phê duyệt điều chỉnh kho",
                ImplementationStatus.METADATA_ONLY,
                txt("mode", true, "Cách yêu cầu phê duyệt", "ALWAYS", "ABOVE_THRESHOLD"),
                dec("thresholdQuantity", "BASE_UNIT", "0", "9999999999999999", false,
                        "Bắt buộc khi mode=ABOVE_THRESHOLD")));

        // 11. PAYMENT_REFUND_APPROVAL_THRESHOLD_AMOUNT
        register(catalog, rule("PAYMENT_REFUND_APPROVAL_THRESHOLD_AMOUNT", Domain.PAYMENT,
                "APPROVAL", "MIN_CAP", "Hoàn tiền vượt ngưỡng phải được phê duyệt",
                ImplementationStatus.METADATA_ONLY,
                dec("thresholdAmount", "VND", "0", "9999999999999999", true, "Ngưỡng tiền hoàn cần phê duyệt")));

        // 12. PAYMENT_MAX_CASH_REFUND_AMOUNT
        register(catalog, rule("PAYMENT_MAX_CASH_REFUND_AMOUNT", Domain.PAYMENT,
                "CONSTRAINT", "MIN_CAP", "Giới hạn hoàn tiền bằng tiền mặt",
                ImplementationStatus.METADATA_ONLY,
                dec("maxAmount", "VND", "0", "9999999999999999", true, "Số tiền hoàn tối đa bằng tiền mặt")));

        // 13. SHIFT_CASH_VARIANCE_TOLERANCE_AMOUNT
        register(catalog, rule("SHIFT_CASH_VARIANCE_TOLERANCE_AMOUNT", Domain.SHIFT,
                "CONSTRAINT", "MIN_CAP", "Sai lệch tiền mặt được phép khi đối soát ca",
                ImplementationStatus.METADATA_ONLY,
                dec("toleranceAmount", "VND", "0", "9999999999999999", true,
                        "Sai lệch tuyệt đối giữa tiền thực tế và tiền dự kiến")));

        // 14. ORDER_VOID_APPROVAL_THRESHOLD_AMOUNT
        register(catalog, rule("ORDER_VOID_APPROVAL_THRESHOLD_AMOUNT", Domain.ORDER,
                "APPROVAL", "MIN_CAP", "Hủy đơn vượt ngưỡng tiền phải được phê duyệt",
                ImplementationStatus.METADATA_ONLY,
                dec("thresholdAmount", "VND", "0", "9999999999999999", true,
                        "Ngưỡng giá trị đơn yêu cầu phê duyệt hủy")));

        this.types = Collections.unmodifiableMap(catalog);
    }

    public Collection<RuleDescriptor> catalog() {
        return List.copyOf(types.values());
    }

    public RuleDescriptor require(String ruleTypeCode) {
        if (ruleTypeCode == null || ruleTypeCode.isBlank()) {
            throw invalid("RULE_TYPE_REQUIRED", ruleTypeCode);
        }
        RuleDescriptor rule = types.get(ruleTypeCode);
        if (rule == null) {
            throw invalid("UNKNOWN_RULE_TYPE", ruleTypeCode);
        }
        return rule;
    }

    public boolean isRegistered(String ruleTypeCode) {
        return ruleTypeCode != null && types.containsKey(ruleTypeCode);
    }

    /**
     * Call from PM-01 and PM-02 after Authorization has verified the owner scope.
     */
    public void requireOwnerScope(String ruleTypeCode, String authorizedScope) {
        RuleDescriptor rule = require(ruleTypeCode);
        OwnerScope scope;
        try {
            scope = OwnerScope.valueOf(authorizedScope);
        } catch (RuntimeException ex) {
            throw invalid("INVALID_OWNER_SCOPE", authorizedScope);
        }
        if (!rule.allowedOwnerScopes().contains(scope))
            throw invalid("RULE_TYPE_SCOPE_FORBIDDEN", ruleTypeCode + " @ " + scope);
    }

    /**
     * Validate the exact typed parameter set against the Java-registered schema.
     * Throws IllegalArgumentException on failure (Compatible with PM-01/PM-02).
     */
    public List<PolicyParameterInput> validate(String ruleTypeCode, int schemaVersion,
            List<PolicyParameterInput> input) {
        RuleDescriptor rule = require(ruleTypeCode);
        if (schemaVersion != rule.schemaVersion())
            throw invalid("UNSUPPORTED_PARAMETER_SCHEMA_VERSION", ruleTypeCode + " v" + schemaVersion);
        if (input == null)
            throw invalid("PARAMETERS_REQUIRED", ruleTypeCode);
        Map<String, PolicyParameterInput> seen = new LinkedHashMap<>();
        for (PolicyParameterInput p : input) {
            if (p == null || p.key() == null || !p.key().matches("[a-z][a-zA-Z0-9]{0,127}"))
                throw invalid("INVALID_PARAMETER_KEY", String.valueOf(p));
            if (seen.putIfAbsent(p.key(), p) != null)
                throw invalid("DUPLICATE_PARAMETER_KEY", p.key());
            ParameterSpec spec = rule.parameters().get(p.key());
            if (spec == null)
                throw invalid("UNKNOWN_PARAMETER_KEY", p.key());
            int count = (p.decimalValue() != null ? 1 : 0)
                    + (p.booleanValue() != null ? 1 : 0)
                    + (p.textValue() != null ? 1 : 0);
            if (count != 1)
                throw invalid("INVALID_PARAMETER_VALUE_COUNT", p.key());
            switch (spec.type()) {
                case "DECIMAL" -> validateDecimal(p, spec);
                case "BOOLEAN" -> {
                    if (p.booleanValue() == null || p.unit() != null)
                        throw invalid("INVALID_BOOLEAN", p.key());
                }
                case "TEXT" -> {
                    if (p.textValue() == null || p.textValue().isBlank()
                            || p.textValue().length() > 2048 || p.unit() != null)
                        throw invalid("INVALID_TEXT", p.key());
                    if (!spec.allowedValues().isEmpty() && !spec.allowedValues().contains(p.textValue()))
                        throw invalid("TEXT_NOT_ALLOWED", p.key() + "=" + p.textValue());
                }
                default -> throw new IllegalStateException("Unregistered value type");
            }
        }
        for (ParameterSpec spec : rule.parameters().values()) {
            if (spec.required() && !seen.containsKey(spec.key()))
                throw invalid("MISSING_REQUIRED_PARAMETER", spec.key());
        }
        validateCrossFields(ruleTypeCode, seen);
        return List.copyOf(input);
    }

    /**
     * Tiền kiểm tra chi tiết (PM-13) trả về danh sách các vi phạm nếu có.
     */
    public ValidationResult validateDetailed(
            String ruleTypeCode,
            Integer schemaVersion,
            String policyKind,
            String mergeStrategy,
            List<ParameterDraftInput> parameters,
            String formulaCode,
            Integer formulaVersion) {

        List<ValidationViolation> violations = new ArrayList<>();

        if (ruleTypeCode == null || ruleTypeCode.isBlank()) {
            violations.add(ValidationViolation.builder()
                    .field("ruleTypeCode")
                    .code("RULE_TYPE_REQUIRED")
                    .message("Mã loại quy tắc (ruleTypeCode) không được để trống")
                    .build());
            return ValidationResult.invalid(violations);
        }

        RuleDescriptor rule = types.get(ruleTypeCode);
        if (rule == null) {
            violations.add(ValidationViolation.builder()
                    .field("ruleTypeCode")
                    .code("UNKNOWN_RULE_TYPE")
                    .message("Không tìm thấy RuleType trong Registry: " + ruleTypeCode)
                    .build());
            return ValidationResult.invalid(violations);
        }

        // 1. Kiểm tra schemaVersion
        int ver = (schemaVersion != null) ? schemaVersion : 1;
        if (ver != rule.schemaVersion()) {
            violations.add(ValidationViolation.builder()
                    .field("schemaVersion")
                    .code("UNSUPPORTED_PARAMETER_SCHEMA_VERSION")
                    .message("Phiên bản schema " + ver + " không được hỗ trợ cho " + ruleTypeCode
                            + " (yêu cầu v" + rule.schemaVersion() + ")")
                    .build());
        }

        // 2. Kiểm tra tính tương thích của PolicyKind (nếu có truyền)
        if (policyKind != null && !policyKind.isBlank()) {
            if (!rule.allowedPolicyKinds().contains(policyKind)) {
                violations.add(ValidationViolation.builder()
                        .field("policyKind")
                        .code("INCOMPATIBLE_POLICY_KIND")
                        .message("PolicyKind '" + policyKind + "' không tương thích với RuleType " + ruleTypeCode
                                + ". Các loại được phép: " + rule.allowedPolicyKinds())
                        .build());
            }
        }

        // 3. Kiểm tra tính tương thích của MergeStrategy (nếu có truyền)
        if (mergeStrategy != null && !mergeStrategy.isBlank()) {
            if (!rule.allowedMergeStrategies().contains(mergeStrategy)) {
                violations.add(ValidationViolation.builder()
                        .field("mergeStrategy")
                        .code("INCOMPATIBLE_MERGE_STRATEGY")
                        .message("MergeStrategy '" + mergeStrategy + "' không tương thích với RuleType " + ruleTypeCode
                                + ". Các chiến lược được phép: " + rule.allowedMergeStrategies())
                        .build());
            }
        }

        // 4. Kiểm tra ràng buộc Formula
        if (rule.requiresFormula()) {
            if (formulaCode == null || formulaCode.isBlank()) {
                violations.add(ValidationViolation.builder()
                        .field("formulaCode")
                        .code("FORMULA_REQUIRED")
                        .message("RuleType " + ruleTypeCode + " yêu cầu chỉ định formulaCode")
                        .build());
            } else if (!rule.supportedFormulaCodes().contains(formulaCode)) {
                violations.add(ValidationViolation.builder()
                        .field("formulaCode")
                        .code("UNSUPPORTED_FORMULA_CODE")
                        .message("Công thức '" + formulaCode + "' không được hỗ trợ cho RuleType " + ruleTypeCode)
                        .build());
            }
        } else {
            if (formulaCode != null && !formulaCode.isBlank()) {
                violations.add(ValidationViolation.builder()
                        .field("formulaCode")
                        .code("FORMULA_NOT_SUPPORTED")
                        .message("RuleType " + ruleTypeCode + " là quy tắc atomic không hỗ trợ công thức tính toán")
                        .build());
            }
        }

        if ((formulaCode != null && formulaVersion == null) || (formulaCode == null && formulaVersion != null)) {
            violations.add(ValidationViolation.builder()
                    .field("formulaVersion")
                    .code("INVALID_FORMULA_PAIR")
                    .message("formulaCode và formulaVersion phải cùng có giá trị hoặc cùng null")
                    .build());
        }

        // 5. Kiểm tra danh sách Parameters
        List<ParameterDraftInput> inputList = parameters != null ? parameters : List.of();
        Map<String, ParameterDraftInput> seen = new LinkedHashMap<>();

        for (int i = 0; i < inputList.size(); i++) {
            ParameterDraftInput p = inputList.get(i);
            String path = "parameters[" + i + "]";
            if (p == null) {
                violations.add(ValidationViolation.builder()
                        .field(path)
                        .code("NULL_PARAMETER")
                        .message("Tham số không được mang giá trị null")
                        .build());
                continue;
            }

            String key = p.getParameterKey();
            if (key == null || !key.matches("[a-z][a-zA-Z0-9]{0,127}")) {
                violations.add(ValidationViolation.builder()
                        .field(path + ".parameterKey")
                        .parameterKey(key)
                        .code("INVALID_PARAMETER_KEY")
                        .message("parameterKey '" + key + "' không hợp lệ theo quy ước camelCase ([a-z][a-zA-Z0-9]{0,127})")
                        .build());
                continue;
            }

            if (seen.putIfAbsent(key, p) != null) {
                violations.add(ValidationViolation.builder()
                        .field(path + ".parameterKey")
                        .parameterKey(key)
                        .code("DUPLICATE_PARAMETER_KEY")
                        .message("Trùng lặp tham số: '" + key + "'")
                        .build());
                continue;
            }

            ParameterSpec spec = rule.parameters().get(key);
            if (spec == null) {
                violations.add(ValidationViolation.builder()
                        .field(path + ".parameterKey")
                        .parameterKey(key)
                        .code("UNKNOWN_PARAMETER_KEY")
                        .message("Tham số '" + key + "' không thuộc schema của RuleType " + ruleTypeCode)
                        .build());
                continue;
            }

            int count = (p.getValueDecimal() != null ? 1 : 0)
                    + (p.getValueBoolean() != null ? 1 : 0)
                    + (p.getValueText() != null ? 1 : 0);

            if (count != 1) {
                violations.add(ValidationViolation.builder()
                        .field(path)
                        .parameterKey(key)
                        .code("INVALID_PARAMETER_VALUE_COUNT")
                        .message("Tham số '" + key + "' phải có đúng một trong các giá trị valueDecimal, valueBoolean, hoặc valueText (thực tế có " + count + ")")
                        .build());
                continue;
            }

            switch (spec.type()) {
                case "DECIMAL" -> {
                    BigDecimal val = p.getValueDecimal();
                    if (val == null) {
                        violations.add(ValidationViolation.builder()
                                .field(path + ".valueDecimal")
                                .parameterKey(key)
                                .code("INVALID_DECIMAL")
                                .message("Tham số '" + key + "' yêu cầu giá trị kiểu DECIMAL")
                                .build());
                        break;
                    }
                    if (!Objects.equals(spec.unit(), p.getValueUnit())) {
                        violations.add(ValidationViolation.builder()
                                .field(path + ".valueUnit")
                                .parameterKey(key)
                                .code("INVALID_UNIT")
                                .message("Đơn vị của '" + key + "' không đúng: mong đợi '" + spec.unit() + "', nhận được '" + p.getValueUnit() + "'")
                                .build());
                    }
                    int integerDigits = Math.max(0, val.precision() - val.scale());
                    if (val.scale() > 8 || integerDigits > 16) {
                        violations.add(ValidationViolation.builder()
                                .field(path + ".valueDecimal")
                                .parameterKey(key)
                                .code("INVALID_DECIMAL_PRECISION")
                                .message("Độ chính xác của '" + key + "' vượt quá giới hạn NUMERIC(24,8)")
                                .build());
                    }
                    if (spec.minimum() != null && val.compareTo(spec.minimum()) < 0) {
                        violations.add(ValidationViolation.builder()
                                .field(path + ".valueDecimal")
                                .parameterKey(key)
                                .code("VALUE_OUT_OF_RANGE")
                                .message("Giá trị '" + key + "' (" + val + ") nhỏ hơn mức tối thiểu cho phép (" + spec.minimum() + ")")
                                .build());
                    }
                    if (spec.maximum() != null && val.compareTo(spec.maximum()) > 0) {
                        violations.add(ValidationViolation.builder()
                                .field(path + ".valueDecimal")
                                .parameterKey(key)
                                .code("VALUE_OUT_OF_RANGE")
                                .message("Giá trị '" + key + "' (" + val + ") vượt quá mức tối đa cho phép (" + spec.maximum() + ")")
                                .build());
                    }
                }
                case "BOOLEAN" -> {
                    if (p.getValueBoolean() == null || p.getValueUnit() != null) {
                        violations.add(ValidationViolation.builder()
                                .field(path + ".valueBoolean")
                                .parameterKey(key)
                                .code("INVALID_BOOLEAN")
                                .message("Tham số '" + key + "' yêu cầu kiểu BOOLEAN và không được có đơn vị (unit)")
                                .build());
                    }
                }
                case "TEXT" -> {
                    String txt = p.getValueText();
                    if (txt == null || txt.isBlank() || txt.length() > 2048 || p.getValueUnit() != null) {
                        violations.add(ValidationViolation.builder()
                                .field(path + ".valueText")
                                .parameterKey(key)
                                .code("INVALID_TEXT")
                                .message("Tham số '" + key + "' yêu cầu chuỗi không rỗng (tối đa 2048 ký tự) và không có đơn vị")
                                .build());
                    } else if (!spec.allowedValues().isEmpty() && !spec.allowedValues().contains(txt)) {
                        violations.add(ValidationViolation.builder()
                                .field(path + ".valueText")
                                .parameterKey(key)
                                .code("TEXT_NOT_ALLOWED")
                                .message("Giá trị '" + txt + "' của '" + key + "' không nằm trong danh sách cho phép: " + spec.allowedValues())
                                .build());
                    }
                }
            }
        }

        // 6. Kiểm tra các tham số bắt buộc (required)
        for (ParameterSpec spec : rule.parameters().values()) {
            if (spec.required() && !seen.containsKey(spec.key())) {
                violations.add(ValidationViolation.builder()
                        .field("parameters")
                        .parameterKey(spec.key())
                        .code("MISSING_REQUIRED_PARAMETER")
                        .message("Thiếu tham số bắt buộc: '" + spec.key() + "' (" + spec.description() + ")")
                        .build());
            }
        }

        // 7. Cross-field invariants
        validateCrossFieldsDetailed(ruleTypeCode, seen, violations);

        if (violations.isEmpty()) {
            return ValidationResult.valid(inputList);
        } else {
            return ValidationResult.invalid(violations);
        }
    }

    private static void validateCrossFieldsDetailed(
            String ruleTypeCode,
            Map<String, ParameterDraftInput> seen,
            List<ValidationViolation> violations) {

        if ("PROMOTION_DISCOUNT_PERCENT_RANGE".equals(ruleTypeCode)) {
            ParameterDraftInput minP = seen.get("minPercent");
            ParameterDraftInput maxP = seen.get("maxPercent");
            if (minP != null && maxP != null && minP.getValueDecimal() != null && maxP.getValueDecimal() != null) {
                if (minP.getValueDecimal().compareTo(maxP.getValueDecimal()) > 0) {
                    violations.add(ValidationViolation.builder()
                            .field("parameters[minPercent]")
                            .parameterKey("minPercent")
                            .code("INVALID_PARAMETER_RELATION")
                            .message("Tỷ lệ giảm tối thiểu (minPercent: " + minP.getValueDecimal()
                                    + "%) không được lớn hơn tỷ lệ giảm tối đa (maxPercent: " + maxP.getValueDecimal() + "%)")
                            .build());
                }
            }
        }

        if ("INVENTORY_ADJUSTMENT_APPROVAL_POLICY".equals(ruleTypeCode)) {
            ParameterDraftInput modeP = seen.get("mode");
            boolean hasThreshold = seen.containsKey("thresholdQuantity")
                    && seen.get("thresholdQuantity").getValueDecimal() != null;
            if (modeP != null && modeP.getValueText() != null) {
                String mode = modeP.getValueText();
                if ("ABOVE_THRESHOLD".equals(mode) && !hasThreshold) {
                    violations.add(ValidationViolation.builder()
                            .field("parameters[thresholdQuantity]")
                            .parameterKey("thresholdQuantity")
                            .code("INVALID_PARAMETER_RELATION")
                            .message("mode=ABOVE_THRESHOLD bắt buộc phải khai báo tham số thresholdQuantity")
                            .build());
                } else if (!"ABOVE_THRESHOLD".equals(mode) && hasThreshold) {
                    violations.add(ValidationViolation.builder()
                            .field("parameters[thresholdQuantity]")
                            .parameterKey("thresholdQuantity")
                            .code("INVALID_PARAMETER_RELATION")
                            .message("thresholdQuantity chỉ được phép khai báo khi mode=ABOVE_THRESHOLD")
                            .build());
                }
            }
        }
    }

    public boolean isFormulaCompatible(String ruleTypeCode, String formulaCode, Integer formulaVersion) {
        RuleDescriptor rule = types.get(ruleTypeCode);
        if (rule == null) {
            return false;
        }
        if (!rule.requiresFormula()) {
            if (formulaCode == null || formulaCode.isBlank()) {
                return true;
            }
            return rule.supportedFormulaCodes().isEmpty() || rule.supportedFormulaCodes().contains(formulaCode);
        }
        return formulaCode != null && rule.supportedFormulaCodes().contains(formulaCode);
    }

    public RuleTypeSummaryResponse toSummary(RuleDescriptor rule) {
        return RuleTypeSummaryResponse.builder()
                .ruleTypeCode(rule.code())
                .domain(rule.domain().name())
                .description(rule.description())
                .defaultPolicyKind(rule.policyKind())
                .allowedPolicyKinds(rule.allowedPolicyKinds())
                .defaultMergeStrategy(rule.mergeStrategy())
                .allowedMergeStrategies(rule.allowedMergeStrategies())
                .allowedOwnerScopes(rule.allowedOwnerScopes().stream().map(Enum::name).collect(Collectors.toSet()))
                .schemaVersion(rule.schemaVersion())
                .implementationStatus(rule.implementationStatus().name())
                .resolutionSemantics(rule.resolutionSemantics())
                .requiresFormula(rule.requiresFormula())
                .supportedFormulaCodes(rule.supportedFormulaCodes())
                .build();
    }

    public ParameterSchemaResponse toSchema(RuleDescriptor rule) {
        List<ParameterSpecResponse> specs = rule.parameters().values().stream()
                .map(p -> ParameterSpecResponse.builder()
                        .parameterKey(p.key())
                        .type(p.type())
                        .unit(p.unit())
                        .required(p.required())
                        .minimum(p.minimum())
                        .maximum(p.maximum())
                        .allowedValues(p.allowedValues())
                        .description(p.description())
                        .build())
                .toList();

        return ParameterSchemaResponse.builder()
                .ruleTypeCode(rule.code())
                .schemaVersion(rule.schemaVersion())
                .parameters(specs)
                .build();
    }

    private static void validateDecimal(PolicyParameterInput p, ParameterSpec spec) {
        BigDecimal value = p.decimalValue();
        if (value == null)
            throw invalid("INVALID_DECIMAL", p.key());
        if (!Objects.equals(spec.unit(), p.unit()))
            throw invalid("INVALID_UNIT", p.key() + ": expected " + spec.unit());
        int integerDigits = Math.max(0, value.precision() - value.scale());
        if (value.scale() > 8 || integerDigits > 16)
            throw invalid("INVALID_DECIMAL_PRECISION", p.key());
        if ((spec.minimum() != null && value.compareTo(spec.minimum()) < 0)
                || (spec.maximum() != null && value.compareTo(spec.maximum()) > 0))
            throw invalid("VALUE_OUT_OF_RANGE", p.key());
    }

    private static void validateCrossFields(String ruleTypeCode,
            Map<String, PolicyParameterInput> values) {
        if ("PROMOTION_DISCOUNT_PERCENT_RANGE".equals(ruleTypeCode)) {
            BigDecimal min = values.get("minPercent").decimalValue();
            BigDecimal max = values.get("maxPercent").decimalValue();
            if (min.compareTo(max) > 0)
                throw invalid("INVALID_PARAMETER_RELATION", "minPercent > maxPercent");
        }
        if ("INVENTORY_ADJUSTMENT_APPROVAL_POLICY".equals(ruleTypeCode)) {
            String mode = values.get("mode").textValue();
            boolean hasThreshold = values.containsKey("thresholdQuantity");
            if ("ABOVE_THRESHOLD".equals(mode) != hasThreshold)
                throw invalid("INVALID_PARAMETER_RELATION", "thresholdQuantity must match mode");
        }
    }

    private static RuleDescriptor ruleWithFormulas(String code, Domain domain, String kind,
            String merge, String description, ImplementationStatus status,
            Set<String> supportedFormulaCodes,
            ParameterSpec... specs) {
        RuleDescriptor base = rule(code, domain, kind, merge, description, status, specs);
        return new RuleDescriptor(
                base.code(), base.policyKind(), base.mergeStrategy(), base.schemaVersion(),
                base.parameters(), base.domain(), base.description(), base.allowedOwnerScopes(),
                base.implementationStatus(), base.resolutionSemantics(),
                base.allowedPolicyKinds(), base.allowedMergeStrategies(),
                false, supportedFormulaCodes);
    }

    private static RuleDescriptor rule(String code, Domain domain, String kind,
            String merge, String description, ImplementationStatus status,
            ParameterSpec... specs) {
        LinkedHashMap<String, ParameterSpec> params = new LinkedHashMap<>();
        for (ParameterSpec spec : specs)
            if (params.putIfAbsent(spec.key(), spec) != null)
                throw new IllegalArgumentException("Duplicate registered key: " + spec.key());

        String persistedKind = switch (kind) {
            case "CONSTRAINT" -> "CONSTRAINT";
            case "APPROVAL" -> "VALIDATION";
            case "CALCULATION" -> "CALCULATION";
            default -> throw new IllegalArgumentException("Unknown rule kind: " + kind);
        };
        String persistedMerge = switch (merge) {
            case "MIN_CAP", "MAX_FLOOR", "FALSE_WINS" -> "STRICTER_ONLY";
            case "INTERSECT" -> "INTERSECTION";
            case "DOMAIN_DEFINED" -> "NON_OVERRIDABLE";
            case "REPLACE_ALLOWED" -> "REPLACE_ALLOWED";
            default -> throw new IllegalArgumentException("Unknown merge semantic: " + merge);
        };
        return new RuleDescriptor(code, persistedKind, persistedMerge, 1, params, domain, description,
                EnumSet.allOf(OwnerScope.class), status, merge);
    }

    private static void register(Map<String, RuleDescriptor> registry, RuleDescriptor descriptor) {
        if (registry.putIfAbsent(descriptor.code(), descriptor) != null)
            throw new IllegalArgumentException("Duplicate rule code: " + descriptor.code());
    }

    private static ParameterSpec dec(String key, String unit, String min, String max,
            boolean required, String description) {
        return new ParameterSpec(key, "DECIMAL", unit, required,
                new BigDecimal(min), new BigDecimal(max), Set.of(), description);
    }

    private static ParameterSpec bool(String key, String description) {
        return new ParameterSpec(key, "BOOLEAN", null, true, null, null, Set.of(), description);
    }

    private static ParameterSpec txt(String key, boolean required, String description, String... values) {
        return new ParameterSpec(key, "TEXT", null, required, null, null,
                Set.of(values), description);
    }

    private static IllegalArgumentException invalid(String code, Object value) {
        return new IllegalArgumentException(code + ": " + value);
    }
}
