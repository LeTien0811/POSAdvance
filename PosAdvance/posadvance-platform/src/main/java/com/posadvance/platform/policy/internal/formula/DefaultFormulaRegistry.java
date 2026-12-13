package com.posadvance.platform.policy.internal.formula;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.policy.api.*;
import com.posadvance.platform.policy.api.spi.TypedFormula;
import com.posadvance.platform.policy.internal.registry.PolicyRuleRegistry;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.util.*;

/**
 * Triển khai quản lý Formula Registry trung tâm (PM-08).
 * - Thu thập toàn bộ các implementation TypedFormula được quản lý bởi Spring container.
 * - Kiểm tra trùng lặp (Fail-Fast) khi khởi tạo nếu có hai formula cùng (formulaCode + formulaVersion).
 * - Tra cứu và xác minh tính tương thích độc lập với cơ sở dữ liệu.
 */
@Component
@Slf4j
public class DefaultFormulaRegistry implements FormulaRegistry {

    private final PolicyRuleRegistry ruleRegistry;
    private final List<TypedFormula<?, ?>> springFormulas;

    private Map<FormulaKey, TypedFormula<?, ?>> formulaMap = Collections.emptyMap();
    private Map<FormulaKey, FormulaDefinition> definitionMap = Collections.emptyMap();

    @Autowired
    public DefaultFormulaRegistry(
            PolicyRuleRegistry ruleRegistry,
            @Autowired(required = false) List<TypedFormula<?, ?>> springFormulas) {
        this.ruleRegistry = ruleRegistry;
        this.springFormulas = springFormulas != null ? springFormulas : Collections.emptyList();
    }

    @PostConstruct
    public synchronized void initializeRegistry() {
        log.info("Khởi tạo FormulaRegistry (PM-08)... Đang quét {} implementation được đăng ký qua Spring", springFormulas.size());

        Map<FormulaKey, TypedFormula<?, ?>> formulas = new LinkedHashMap<>();
        Map<FormulaKey, FormulaDefinition> definitions = new LinkedHashMap<>();

        for (TypedFormula<?, ?> formula : springFormulas) {
            if (formula == null) {
                continue;
            }

            FormulaKey key = formula.key();
            if (key == null) {
                throw new BusinessException("Formula bean " + formula.getClass().getName() + " có FormulaKey bị null", HttpStatus.INTERNAL_SERVER_ERROR);
            }

            // Fail-fast phát hiện trùng lặp FormulaKey
            if (formulas.containsKey(key)) {
                TypedFormula<?, ?> existing = formulas.get(key);
                String errorMsg = String.format("DUPLICATE_FORMULA_REGISTRATION: Trùng lặp FormulaKey '%s' giữa bean %s và %s",
                        key, existing.getClass().getName(), formula.getClass().getName());
                log.error(errorMsg);
                throw new BusinessException(errorMsg, HttpStatus.INTERNAL_SERVER_ERROR);
            }

            FormulaDefinition def = formula.definition();
            if (def == null) {
                def = FormulaDefinition.builder()
                        .key(key)
                        .name(key.getFormulaCode())
                        .description("Formula implementation: " + formula.getClass().getSimpleName())
                        .build();
            }

            formulas.put(key, formula);
            definitions.put(key, def);
            log.info("-> Đã đăng ký Formula: {} [{}]", key, formula.getClass().getSimpleName());
        }

        this.formulaMap = Collections.unmodifiableMap(formulas);
        this.definitionMap = Collections.unmodifiableMap(definitions);
        log.info("Hoàn tất khởi tạo FormulaRegistry. Tổng số công thức khả dụng: {}", this.formulaMap.size());
    }

    @Override
    public FormulaDefinition getDefinition(FormulaKey key) {
        if (key == null) {
            throw new BusinessException("FormulaKey không được null", HttpStatus.BAD_REQUEST);
        }
        FormulaDefinition def = definitionMap.get(key);
        if (def == null) {
            throw new BusinessException("FORMULA_NOT_REGISTERED: Không tìm thấy công thức với key " + key, HttpStatus.NOT_FOUND);
        }
        return def;
    }

    @Override
    public TypedFormula<?, ?> require(FormulaKey key) {
        if (key == null) {
            throw new BusinessException("FormulaKey không được null", HttpStatus.BAD_REQUEST);
        }
        TypedFormula<?, ?> formula = formulaMap.get(key);
        if (formula == null) {
            throw new BusinessException("FORMULA_NOT_REGISTERED: Công thức " + key + " chưa được đăng ký trong hệ thống", HttpStatus.NOT_FOUND);
        }
        return formula;
    }

    @Override
    public Optional<TypedFormula<?, ?>> find(FormulaKey key) {
        if (key == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(formulaMap.get(key));
    }

    @Override
    public boolean isRegistered(FormulaKey key) {
        return key != null && formulaMap.containsKey(key);
    }

    @Override
    public List<FormulaDefinition> listDefinitions() {
        return definitionMap.values().stream()
                .sorted(Comparator.comparing(FormulaDefinition::getKey))
                .toList();
    }

    @Override
    public List<FormulaDefinition> findByRuleType(String ruleTypeCode) {
        if (ruleTypeCode == null || ruleTypeCode.isBlank()) {
            return Collections.emptyList();
        }
        return definitionMap.values().stream()
                .filter(d -> d.getSupportedRuleTypes() != null && d.getSupportedRuleTypes().contains(ruleTypeCode))
                .sorted(Comparator.comparing(FormulaDefinition::getKey))
                .toList();
    }

    @Override
    public FormulaCompatibilityResult checkCompatibility(
            FormulaKey key,
            String ruleTypeCode,
            Integer parameterSchemaVersion) {

        List<String> violations = new ArrayList<>();
        List<String> warnings = new ArrayList<>();

        if (key == null) {
            violations.add("FormulaKey không được để trống");
            return FormulaCompatibilityResult.incompatible(violations);
        }

        // 1. Kiểm tra FormulaKey đã đăng ký
        if (!isRegistered(key)) {
            violations.add("FORMULA_NOT_REGISTERED: Formula " + key + " chưa được triển khai hoặc đăng ký trong hệ thống");
            return FormulaCompatibilityResult.incompatible(violations);
        }

        FormulaDefinition def = definitionMap.get(key);

        // 2. Kiểm tra RuleType tồn tại
        if (ruleTypeCode != null && !ruleTypeCode.isBlank()) {
            if (!ruleRegistry.isRegistered(ruleTypeCode)) {
                violations.add("UNKNOWN_RULE_TYPE: Loại quy tắc '" + ruleTypeCode + "' không tồn tại trong Registry");
            } else {
                PolicyRuleRegistry.RuleDescriptor ruleDesc = ruleRegistry.require(ruleTypeCode);

                // Kiểm tra Formula có hỗ trợ RuleType này không
                if (def.getSupportedRuleTypes() != null && !def.getSupportedRuleTypes().isEmpty()) {
                    if (!def.getSupportedRuleTypes().contains(ruleTypeCode)) {
                        violations.add("FORMULA_RULE_TYPE_INCOMPATIBLE: Formula " + key
                                + " không hỗ trợ RuleType '" + ruleTypeCode + "'. Các RuleType được hỗ trợ: " + def.getSupportedRuleTypes());
                    }
                }

                // Kiểm tra RuleType có cho phép Formula này không (nếu RuleType có danh sách ràng buộc)
                if (ruleDesc.supportedFormulaCodes() != null && !ruleDesc.supportedFormulaCodes().isEmpty()) {
                    if (!ruleDesc.supportedFormulaCodes().contains(key.getFormulaCode())) {
                        violations.add("RULE_TYPE_FORMULA_INCOMPATIBLE: RuleType '" + ruleTypeCode
                                + "' không chấp nhận FormulaCode '" + key.getFormulaCode() + "'. Các mã cho phép: " + ruleDesc.supportedFormulaCodes());
                    }
                }
            }
        }

        // 3. Kiểm tra SchemaVersion tương thích
        if (parameterSchemaVersion != null && def.getCompatibleParameterSchemaVersions() != null
                && !def.getCompatibleParameterSchemaVersions().isEmpty()) {
            if (!def.getCompatibleParameterSchemaVersions().contains(parameterSchemaVersion)) {
                violations.add("FORMULA_SCHEMA_INCOMPATIBLE: Formula " + key
                        + " không tương thích với ParameterSchemaVersion v" + parameterSchemaVersion
                        + ". Các phiên bản hỗ trợ: " + def.getCompatibleParameterSchemaVersions());
            }
        }

        return FormulaCompatibilityResult.of(violations, warnings);
    }
}
