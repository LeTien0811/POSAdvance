package com.posadvance.platform.policy.internal.evaluation;

import com.posadvance.platform.policy.api.*;
import com.posadvance.platform.policy.api.dto.*;
import com.posadvance.platform.policy.api.enums.*;
import com.posadvance.platform.policy.internal.formula.dto.*;
import com.posadvance.platform.policy.internal.integrity.PolicyEvaluationCanonicalData;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;

/** Explicit typed adapters for verified RuleTypes, not an expression/Formula engine. */
@Component
@RequiredArgsConstructor
public class PolicyRuleEvaluator {
    private final FormulaRegistry formulas;
    private final FormulaExecutor executor;

    public PolicyAtomicEvaluationResult constraint(ResolvedPolicySnapshot snapshot, PolicyEvaluationFacts facts) {
        try {
            Map<String, Object> params = staticParameters(snapshot);
            String code = snapshot.ruleTypeCode();
            boolean allowed;
            String field;
            String expected;
            String actual;
            switch (code) {
                case "PROMOTION_MAX_DISCOUNT_PERCENT" -> {
                    allowedFacts(facts, Set.of("requestedDiscountPercent", "originalPrice"), Set.of());
                    percentUnit(snapshot);
                    BigDecimal value = decimal(facts, "requestedDiscountPercent");
                    if (value.signum() < 0) throw failure("INVALID_NUMERIC_INPUT");
                    BigDecimal cap = (BigDecimal) params.get("maxPercent");
                    allowed = value.compareTo(cap) <= 0;
                    field = "requestedDiscountPercent";
                    expected = "<= " + cap.stripTrailingZeros().toPlainString();
                    actual = value.stripTrailingZeros().toPlainString();
                }
                case "PROMOTION_ALLOW_STACKING" -> {
                    allowedFacts(facts, Set.of(), Set.of("stackingRequested"));
                    Boolean requested = facts.booleans().get("stackingRequested");
                    if (requested == null) throw failure("MISSING_RUNTIME_FACT");
                    Boolean permits = (Boolean) params.get("allowed");
                    allowed = !requested || Boolean.TRUE.equals(permits);
                    field = "stackingRequested";
                    expected = "stackingRequested=false OR policy.allowed=true";
                    actual = requested.toString();
                }
                case "PRICING_MIN_GROSS_MARGIN_PERCENT" -> {
                    allowedFacts(facts, Set.of("targetGrossMarginPercent", "costPrice"), Set.of());
                    percentUnit(snapshot);
                    BigDecimal value = decimal(facts, "targetGrossMarginPercent");
                    if (value.compareTo(new BigDecimal("100")) >= 0) throw failure("INVALID_NUMERIC_INPUT");
                    BigDecimal floor = (BigDecimal) params.get("minMarginPercent");
                    allowed = value.compareTo(floor) >= 0;
                    field = "targetGrossMarginPercent";
                    expected = ">= " + floor.stripTrailingZeros().toPlainString();
                    actual = value.stripTrailingZeros().toPlainString();
                }
                default -> throw failure("UNSUPPORTED_RULE_TYPE");
            }
            return outcome(snapshot, allowed ? PolicyEvaluationDecision.ALLOW : PolicyEvaluationDecision.DENY,
                    Map.of(), allowed ? List.of() : List.of(new PolicyEvaluationViolation(code, field,
                            "Runtime fact violates the policy constraint", expected, actual)));
        } catch (EvaluationFailure ex) {
            return unresolved(snapshot, ex.getMessage());
        }
    }

    public PolicyAtomicEvaluationResult calculate(ResolvedPolicySnapshot snapshot, PolicyEvaluationFacts facts,
            PolicyEvaluationContext context) {
        if (snapshot.formulaCode() == null) return outcome(snapshot, PolicyEvaluationDecision.ALLOW, Map.of(), List.of());
        try {
            if (context.scale() == null || context.scale() < 0 || context.scale() > 8 || context.roundingMode() == null) {
                throw failure("INVALID_ROUNDING_CONTEXT");
            }
            FormulaKey key = new FormulaKey(snapshot.formulaCode(), snapshot.formulaVersion());
            var definition = formulas.getDefinition(key);
            Set<String> factKeys = new HashSet<>(facts.decimals().keySet());
            factKeys.addAll(facts.booleans().keySet());
            factKeys.addAll(facts.texts().keySet());
            if (!factKeys.containsAll(definition.getRequiredRuntimeFacts())) throw failure("MISSING_RUNTIME_FACT");
            if (snapshot.currency() == null || !definition.getSupportedCurrencies().contains(snapshot.currency())) throw failure("UNSUPPORTED_CURRENCY");
            if (snapshot.unit() == null || !definition.getSupportedUnits().contains(snapshot.unit())) throw failure("UNSUPPORTED_UOM");
            var rounding = FormulaContext.builder().currency(snapshot.currency()).unit(snapshot.unit()).scale(context.scale())
                    .roundingMode(context.roundingMode()).effectiveAt(snapshot.effectiveAt()).build();
            Map<String, Object> params = staticParameters(snapshot);
            Map<String, BigDecimal> output;
            if ("PERCENTAGE_DISCOUNT".equals(key.getFormulaCode()) && (key.getFormulaVersion() == 1 || key.getFormulaVersion() == 2)) {
                if (key.getFormulaVersion() == 2 && "VND".equals(snapshot.currency())
                        && (context.scale() != 0 || context.roundingMode() != RoundingMode.HALF_UP)) {
                    throw failure("UNSUPPORTED_ROUNDING_CONTRACT");
                }
                BigDecimal price = decimal(facts, "originalPrice");
                if (price.signum() < 0) throw failure("INVALID_NUMERIC_INPUT");
                var input = PercentageDiscountInput.builder().originalPrice(price)
                        .requestedDiscountPercent(decimal(facts, "requestedDiscountPercent")).build();
                FormulaResult<PercentageDiscountOutput> result = executor.execute(key, snapshot.ruleTypeCode(),
                        snapshot.parameterSchemaVersion(), FormulaExecutionInput.of(input, params), rounding);
                checkResult(result, key);
                var value = result.getValue();
                requiredOutput(value.getOriginalPrice(), value.getEffectiveDiscountPercent(), value.getDiscountAmount(), value.getFinalPrice());
                output = Map.of("originalPrice", value.getOriginalPrice(), "effectiveDiscountPercent", value.getEffectiveDiscountPercent(),
                        "discountAmount", value.getDiscountAmount(), "finalPrice", value.getFinalPrice());
            } else if ("GROSS_MARGIN_PRICING".equals(key.getFormulaCode()) && key.getFormulaVersion() == 1) {
                BigDecimal cost = decimal(facts, "costPrice");
                if (cost.signum() < 0) throw failure("INVALID_NUMERIC_INPUT");
                var input = GrossMarginPricingInput.builder().costPrice(cost)
                        .targetGrossMarginPercent(decimal(facts, "targetGrossMarginPercent")).build();
                FormulaResult<GrossMarginPricingOutput> result = executor.execute(key, snapshot.ruleTypeCode(),
                        snapshot.parameterSchemaVersion(), FormulaExecutionInput.of(input, params), rounding);
                checkResult(result, key);
                var value = result.getValue();
                requiredOutput(value.getCostPrice(), value.getEffectiveGrossMarginPercent(), value.getRecommendedSellingPrice(), value.getGrossProfit());
                output = Map.of("costPrice", value.getCostPrice(), "effectiveGrossMarginPercent", value.getEffectiveGrossMarginPercent(),
                        "recommendedSellingPrice", value.getRecommendedSellingPrice(), "grossProfit", value.getGrossProfit());
            } else {
                throw failure("UNSUPPORTED_FORMULA");
            }
            output.values().forEach(PolicyEvaluationCanonicalData::checkDecimal);
            return outcome(snapshot, PolicyEvaluationDecision.ALLOW, output, List.of());
        } catch (EvaluationFailure ex) {
            return unresolved(snapshot, ex.getMessage());
        } catch (ClassCastException ex) {
            return unresolved(snapshot, "INVALID_FORMULA_CONTRACT");
        } catch (ArithmeticException | IllegalArgumentException ex) {
            return unresolved(snapshot, "INVALID_NUMERIC_INPUT");
        }
    }

    public PolicyAtomicEvaluationResult unresolved(ResolvedPolicySnapshot snapshot, String code) {
        return outcome(snapshot, PolicyEvaluationDecision.UNRESOLVED, Map.of(),
                List.of(new PolicyEvaluationViolation(code, null, "Policy cannot be evaluated safely", null, null)));
    }

    private Map<String, Object> staticParameters(ResolvedPolicySnapshot snapshot) {
        Map<String, Object> values = new LinkedHashMap<>();
        for (var p : snapshot.parameters()) values.put(p.parameterKey(), p.valueDecimal() != null ? p.valueDecimal()
                : p.valueBoolean() != null ? p.valueBoolean() : p.valueText());
        return Collections.unmodifiableMap(values);
    }

    private void allowedFacts(PolicyEvaluationFacts facts, Set<String> decimals, Set<String> booleans) {
        if (facts == null || !decimals.containsAll(facts.decimals().keySet())
                || !booleans.containsAll(facts.booleans().keySet()) || !facts.texts().isEmpty()) throw failure("INVALID_RUNTIME_FACTS");
        for (String field : List.of("originalPrice", "costPrice")) {
            if (facts.decimals().containsKey(field) && facts.decimals().get(field).signum() < 0) throw failure("INVALID_NUMERIC_INPUT");
        }
    }

    private void checkResult(FormulaResult<?> result, FormulaKey key) {
        if (result == null) throw failure("INVALID_FORMULA_CONTRACT");
        if (!result.isSuccess()) throw failure(result.getErrorCode() == null ? "FORMULA_EXECUTION_FAILED" : result.getErrorCode());
        if (result.getValue() == null || !key.equals(result.getFormulaKey())) throw failure("INVALID_FORMULA_CONTRACT");
    }

    private void requiredOutput(BigDecimal... values) {
        for (BigDecimal value : values) {
            if (value == null) throw failure("INVALID_FORMULA_CONTRACT");
            PolicyEvaluationCanonicalData.checkDecimal(value);
        }
    }

    private BigDecimal decimal(PolicyEvaluationFacts facts, String key) {
        BigDecimal value = facts.decimals().get(key);
        if (value == null) throw failure("MISSING_RUNTIME_FACT");
        PolicyEvaluationCanonicalData.checkDecimal(value);
        return value;
    }

    private void percentUnit(ResolvedPolicySnapshot snapshot) {
        if (!"PERCENT".equals(snapshot.unit())) throw failure("UNSUPPORTED_UOM");
    }

    private PolicyAtomicEvaluationResult outcome(ResolvedPolicySnapshot s, PolicyEvaluationDecision decision,
            Map<String, BigDecimal> calculated, List<PolicyEvaluationViolation> violations) {
        return new PolicyAtomicEvaluationResult(s.policyId(), s.versionId(), s.ruleTypeCode(), s.parameterSchemaVersion(),
                s.formulaCode(), s.formulaVersion(), s.contentHash(), s.mandatory(), s.required(),
                decision, calculated, violations, s.assignmentLineage());
    }

    private EvaluationFailure failure(String code) { return new EvaluationFailure(code); }
    private static final class EvaluationFailure extends RuntimeException {
        private EvaluationFailure(String code) { super(code); }
    }
}
