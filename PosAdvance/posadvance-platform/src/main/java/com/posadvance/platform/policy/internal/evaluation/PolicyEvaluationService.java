package com.posadvance.platform.policy.internal.evaluation;

import com.posadvance.platform.policy.api.*;
import com.posadvance.platform.policy.api.dto.*;
import com.posadvance.platform.policy.api.enums.*;
import com.posadvance.platform.policy.internal.registry.PolicyRuleRegistry;
import com.posadvance.platform.policy.internal.integrity.PolicyEvaluationCanonicalData;
import com.posadvance.platform.policy.internal.integrity.PolicyResolutionSealService;
import com.posadvance.platform.policy.internal.integrity.PolicyEvaluationEvidenceHasher;
import com.posadvance.platform.policy.internal.resolution.PolicyResolutionContextGuard;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import java.util.*;
import java.util.stream.Collectors;

/** Evaluate the sealed resolution set as-is. No resolver, policy repository or writes. */
@Service
@RequiredArgsConstructor
public class PolicyEvaluationService implements PolicyEvaluationApi {
    private final PolicyResolutionContextGuard contextGuard;
    private final PolicyResolutionSealService seals;
    private final PolicyRuleRegistry registry;
    private final FormulaRegistry formulas;
    private final PolicyRuleEvaluator evaluator;
    private final PolicyEvaluationEvidenceHasher evidenceHasher;

    @Override
    public PolicyEvaluationResponse evaluate(PolicyEvaluationRequest request) {
        if (request == null || request.resolutionRequest() == null || request.resolution() == null
                || request.evaluationMode() == null || request.purpose() == null || request.composition() == null
                || request.context() == null || request.context().evaluationTimestamp() == null) {
            return failure(request, "INVALID_EVALUATION_CONTEXT", false);
        }
        contextGuard.verify(request.resolutionRequest()); // fresh tenant/access check; never re-resolve Policy
        if (request.evaluationMode() == PolicyEvaluationMode.REPLAY) {
            return failure(request, "HISTORICAL_SNAPSHOT_AUTHORITY_UNAVAILABLE", false);
        }
        if (!request.context().evaluationTimestamp().equals(request.resolutionRequest().effectiveAt())) {
            return failure(request, "STALE_POLICY_SNAPSHOT", false);
        }
        try {
            if (!seals.verify(request.resolutionRequest(), request.resolution())) {
                return failure(request, "INVALID_POLICY_SNAPSHOT", false);
            }
            validateFacts(request);
        } catch (IllegalArgumentException | ClassCastException ex) {
            return failure(request, "INVALID_EVALUATION_INPUT", false);
        }
        if (request.resolution().resolutionStatus() == PolicyResolutionStatus.UNRESOLVED) {
            var problems = request.resolution().diagnostics().stream().filter(d -> "ERROR".equals(d.severity()))
                    .map(d -> violation(d.code())).collect(Collectors.toCollection(ArrayList::new));
            problems.add(violation("POLICY_RESOLUTION_UNRESOLVED"));
            return response(request, PolicyEvaluationDecision.UNRESOLVED, List.of(), problems, true);
        }
        var source = request.resolutionRequest();
        var snapshots = request.resolution().resolvedPolicies().stream()
                .collect(Collectors.groupingBy(ResolvedPolicySnapshot::ruleTypeCode));
        List<PolicyRuleEvaluationResult> results = new ArrayList<>();
        for (String code : new TreeSet<>(source.ruleTypeCodes())) {
            List<ResolvedPolicySnapshot> group = snapshots.getOrDefault(code, List.of());
            if (group.isEmpty()) {
                boolean required = source.requiredRuleTypeCodes().contains(code) || source.requiredSystemRuleTypeCodes().contains(code);
                results.add(new PolicyRuleEvaluationResult(code, required ? PolicyEvaluationDecision.UNRESOLVED
                        : PolicyEvaluationDecision.NOT_APPLICABLE, List.of(), required ? List.of(violation("MISSING_REQUIRED_POLICY")) : List.of()));
                continue;
            }
            results.add(evaluateRule(request, code, group));
        }
        List<PolicyEvaluationViolation> violations = results.stream().flatMap(r -> r.violations().stream())
                .collect(Collectors.toCollection(ArrayList::new));
        PolicyEvaluationDecision decision;
        if (request.composition() == PolicyEvaluationComposition.PER_RULE_ONLY && results.size() > 1) {
            decision = PolicyEvaluationDecision.UNRESOLVED;
            violations.add(violation("AGGREGATE_COMPOSITION_NOT_DEFINED"));
        } else {
            decision = combine(results.stream().map(PolicyRuleEvaluationResult::decision).toList());
        }
        return response(request, decision, results, violations, true);
    }

    private PolicyRuleEvaluationResult evaluateRule(PolicyEvaluationRequest request, String code,
            List<ResolvedPolicySnapshot> snapshots) {
        PolicyEvaluationFacts facts = request.factsByRuleType().get(code);
        List<PolicyAtomicEvaluationResult> atoms = new ArrayList<>();
        for (var snapshot : snapshots) {
            String problem = validateSnapshot(snapshot, request);
            if (problem != null) {
                atoms.add(evaluator.unresolved(snapshot, problem));
            } else if (facts == null) {
                atoms.add(evaluator.unresolved(snapshot, "MISSING_RUNTIME_FACTS"));
            } else {
                try {
                    atoms.add(evaluator.constraint(snapshot, facts));
                } catch (IllegalArgumentException | ClassCastException ex) {
                    atoms.add(evaluator.unresolved(snapshot, "INVALID_NUMERIC_INPUT"));
                }
            }
        }
        PolicyEvaluationDecision decision = combine(atoms.stream().map(PolicyAtomicEvaluationResult::decision).toList());
        if (decision == PolicyEvaluationDecision.ALLOW && request.purpose() == PolicyEvaluationPurpose.CONSTRAINTS_AND_FORMULAS) {
            // All independent constraints must pass BEFORE any formula can clamp an invalid request.
            var sources = snapshots.stream().filter(s -> s.formulaCode() != null
                    && s.resolutionReasons().contains(PolicyResolutionReason.PRIMARY_FORMULA_SOURCE)).toList();
            boolean needsFormula = snapshots.stream().anyMatch(s -> s.formulaCode() != null);
            if (needsFormula && sources.size() != 1) {
                return new PolicyRuleEvaluationResult(code, PolicyEvaluationDecision.UNRESOLVED, atoms,
                        List.of(violation("PRIMARY_FORMULA_SOURCE_UNVERIFIED")));
            }
            if (needsFormula) {
                int index = snapshots.indexOf(sources.get(0));
                atoms.set(index, evaluator.calculate(sources.get(0), facts, request.context()));
            }
            decision = combine(atoms.stream().map(PolicyAtomicEvaluationResult::decision).toList());
        }
        List<PolicyEvaluationViolation> violations = atoms.stream().flatMap(a -> a.violations().stream())
                .collect(Collectors.toCollection(ArrayList::new));
        return new PolicyRuleEvaluationResult(code, decision, atoms, violations);
    }

    private String validateSnapshot(ResolvedPolicySnapshot snapshot, PolicyEvaluationRequest request) {
        var source = request.resolutionRequest();
        if (!Objects.equals(snapshot.merchantId(), source.merchantId()) || !Objects.equals(snapshot.storeId(), source.storeId())
                || !Objects.equals(snapshot.domainOperation(), source.domainOperation())
                || !Objects.equals(snapshot.currency(), source.currency()) || !Objects.equals(snapshot.unit(), source.unit())
                || !Objects.equals(snapshot.effectiveAt(), source.effectiveAt()) || snapshot.versionEffectiveFrom() == null
                || snapshot.effectiveAt().isBefore(snapshot.versionEffectiveFrom())
                || (snapshot.versionEffectiveTo() != null && !snapshot.effectiveAt().isBefore(snapshot.versionEffectiveTo()))) {
            return "INVALID_POLICY_SNAPSHOT";
        }
        var input = snapshot.parameters().stream().map(p -> ParameterDraftInput.builder().parameterKey(p.parameterKey())
                .valueDecimal(p.valueDecimal()).valueBoolean(p.valueBoolean()).valueText(p.valueText()).valueUnit(p.valueUnit()).build()).toList();
        if (!registry.isRegistered(snapshot.ruleTypeCode())) return "UNSUPPORTED_RULE_TYPE";
        var validation = registry.validateDetailed(snapshot.ruleTypeCode(), snapshot.parameterSchemaVersion(),
                snapshot.policyKind().name(), snapshot.mergeStrategy().name(), input, snapshot.formulaCode(), snapshot.formulaVersion());
        if (!validation.isValid()) return "INVALID_PARAMETER_SCHEMA";
        if (snapshot.formulaCode() != null || snapshot.formulaVersion() != null) {
            if (snapshot.formulaCode() == null || snapshot.formulaVersion() == null || snapshot.formulaVersion() < 1) return "UNSUPPORTED_FORMULA";
            var key = new FormulaKey(snapshot.formulaCode(), snapshot.formulaVersion());
            if (!formulas.isRegistered(key)) return "FORMULA_NOT_REGISTERED";
            if (!formulas.checkCompatibility(key, snapshot.ruleTypeCode(), snapshot.parameterSchemaVersion()).isCompatible()) {
                return "FORMULA_SCHEMA_INCOMPATIBLE";
            }
        }
        return null;
    }

    private void validateFacts(PolicyEvaluationRequest request) {
        if (!request.resolutionRequest().ruleTypeCodes().containsAll(request.factsByRuleType().keySet())) {
            throw new IllegalArgumentException("Unexpected runtime rule facts");
        }
        for (var facts : request.factsByRuleType().values()) {
            Set<String> keys = new HashSet<>();
            int size = facts.decimals().size() + facts.booleans().size() + facts.texts().size();
            if (size > 64) throw new IllegalArgumentException("Too many facts");
            for (var map : List.of(facts.decimals(), facts.booleans(), facts.texts())) {
                for (String key : map.keySet()) {
                    if (key.isBlank() || key.length() > 128 || !keys.add(key)) throw new IllegalArgumentException("Duplicate/invalid typed fact key");
                }
            }
            facts.decimals().values().forEach(PolicyEvaluationCanonicalData::checkDecimal);
            if (facts.texts().values().stream().anyMatch(v -> v.length() > 2000)) throw new IllegalArgumentException("Text fact too long");
        }
    }

    private PolicyEvaluationResponse failure(PolicyEvaluationRequest request, String code, boolean trusted) {
        return response(request, PolicyEvaluationDecision.UNRESOLVED, List.of(), List.of(violation(code)), trusted);
    }

    private PolicyEvaluationResponse response(PolicyEvaluationRequest request, PolicyEvaluationDecision decision,
            List<PolicyRuleEvaluationResult> results, List<PolicyEvaluationViolation> violations, boolean trusted) {
        String evidence = null;
        String verifiedFacts = null;
        List<PolicyResolutionLineage> lineage = trusted ? request.resolution().lineage() : List.of();
        if (trusted) {
            // No originProof, resolvedAt, random key, uncontrolled now(), or mutable FormulaResult enters evidence.
            try {
                evidence = evidenceHasher.evidenceHash(request, seals.actorEvidence(), decision, results, violations);
                verifiedFacts = evidenceHasher.factsHash(request);
            } catch (IllegalArgumentException ex) {
                evidence = null;
                verifiedFacts = null;
                decision = PolicyEvaluationDecision.UNRESOLVED;
                var amended = new ArrayList<>(violations);
                amended.add(violation("EVIDENCE_NOT_CANONICAL"));
                violations = amended;
            }
        }
        return new PolicyEvaluationResponse(decision, results, violations, evidence,
                request == null || request.context() == null ? null : request.context().evaluationTimestamp(), lineage, verifiedFacts);
    }

    private PolicyEvaluationDecision combine(List<PolicyEvaluationDecision> decisions) {
        if (decisions.contains(PolicyEvaluationDecision.UNRESOLVED)) return PolicyEvaluationDecision.UNRESOLVED;
        if (decisions.contains(PolicyEvaluationDecision.DENY)) return PolicyEvaluationDecision.DENY;
        if (decisions.contains(PolicyEvaluationDecision.ALLOW)) return PolicyEvaluationDecision.ALLOW;
        return PolicyEvaluationDecision.NOT_APPLICABLE;
    }

    private PolicyEvaluationViolation violation(String code) {
        return new PolicyEvaluationViolation(code, null, "Evaluation requires a verified, supported contract", null, null);
    }
}
