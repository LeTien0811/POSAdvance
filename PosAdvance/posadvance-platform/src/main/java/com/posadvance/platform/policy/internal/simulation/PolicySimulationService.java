package com.posadvance.platform.policy.internal.simulation;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.policy.api.*;
import com.posadvance.platform.policy.api.dto.*;
import com.posadvance.platform.policy.api.enums.*;
import com.posadvance.platform.policy.internal.application.*;
import com.posadvance.platform.policy.internal.evaluation.PolicyRuleEvaluator;
import com.posadvance.platform.policy.internal.integrity.PolicyEvaluationCanonicalData;
import com.posadvance.platform.policy.internal.persistence.entity.*;
import com.posadvance.platform.policy.internal.persistence.repository.*;
import com.posadvance.platform.policy.internal.registry.PolicyRuleRegistry;
import com.posadvance.platform.policy.internal.resolution.PolicyContextResolutionService;
import com.posadvance.platform.policy.internal.trace.PolicyTraceAccess;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Management-only dry run. Candidate data is loaded here, never accepted as a client snapshot.
 * Reuses PM-09's algorithm in this read snapshot and PM-04's pure atomic calculation core.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true, propagation = Propagation.REQUIRES_NEW, isolation = Isolation.REPEATABLE_READ)
public class PolicySimulationService implements PolicySimulationApi {
    private final PolicyTraceAccess access;
    private final PolicyDefinitionRepository definitions;
    private final PolicyVersionRepository versions;
    private final PolicyVersionParameterRepository parameters;
    private final PolicyAssignmentRepository assignments;
    private final PolicyContextResolutionService resolver;
    private final PolicyRuleRegistry registry;
    private final FormulaRegistry formulas;
    private final PolicyRuleEvaluator evaluator;
    private final PolicySnapshotHasher hasher;
    private final PolicyConflictChecker conflicts;
    private final PolicyVersionScheduleValidator schedule;

    private record Target(UUID policyId, UUID versionId) { }
    private record Input(List<Target> targets, UUID merchantId, UUID storeId, Instant at, String operation,
            String currency, String unit, Integer scale, RoundingMode rounding, PolicyEvaluationFacts facts, PolicyEvaluationPurpose purpose) {
        Input { targets = List.copyOf(targets); }
    }
    private record Bundle(Input input, Map<UUID, PolicyDefinition> definitions, Map<UUID, PolicyVersion> versions,
            Map<UUID, List<PolicyVersionParameterEntity>> rows, PolicyResolutionResponse current) { }
    private record Run(PolicyEvaluationDecision decision, List<PolicyAtomicEvaluationResult> atoms,
            Map<String, BigDecimal> calculated, List<PolicyEvaluationViolation> violations) { }

    @Override
    public PolicySimulationResponse simulatePolicy(PolicySimulationRequest request) {
        if (request == null) throw invalid("INVALID_SIMULATION_CONTEXT");
        var input = new Input(List.of(target(request.getPolicyId(), request.getCandidateVersionId())), request.getMerchantId(),
                request.getStoreId(), request.getEffectiveAt(), request.getDomainOperation(), request.getCurrency(),
                request.getUnit(), request.getScale(), request.getRoundingMode(), request.getSampleRuntimeFacts(), request.getPurpose());
        var b = load(input);
        return simulation(b, b.input().targets().getFirst(), false);
    }

    @Override
    public PolicyComparisonResponse compareEvaluations(PolicyComparisonRequest request) {
        return comparison(load(input(request)));
    }

    private Input input(PolicyComparisonRequest request) {
        if (request == null) throw invalid("INVALID_SIMULATION_CONTEXT");
        return new Input(List.of(target(request.getPolicyId(), request.getCandidateVersionId())), request.getMerchantId(),
                request.getStoreId(), request.getEffectiveAt(), request.getDomainOperation(), request.getCurrency(),
                request.getUnit(), request.getScale(), request.getRoundingMode(), request.getSampleRuntimeFacts(), request.getPurpose());
    }

    private Target target(UUID policyId, UUID versionId) {
        if (policyId == null || versionId == null) throw invalid("POLICY_VERSION_NOT_FOUND");
        return new Target(policyId, versionId);
    }

    private Bundle load(Input requested) {
        return load(requested, PolicyPermission.POLICY_SIMULATION);
    }

    private Bundle load(Input requested, String permission) {
        var actor = access.requireMerchant(permission);
        var merchant = UUID.fromString(actor.merchantId());
        if (requested.merchantId() != null && !merchant.equals(requested.merchantId()))
            throw new BusinessException("NOT_AUTHORIZED", HttpStatus.FORBIDDEN);
        access.requireStore(actor, requested.storeId());
        if (requested.at() == null || requested.targets().isEmpty() || requested.targets().size() > 25
                || requested.operation() == null || requested.operation().isBlank() || requested.operation().length() > 128
                || (requested.currency() != null && requested.currency().length() > 16)
                || (requested.unit() != null && requested.unit().length() > 32)
                || (requested.scale() != null && (requested.scale() < 0 || requested.scale() > 8))) throw invalid("INVALID_SIMULATION_CONTEXT");
        try { PolicyEvaluationCanonicalData.hash(Arrays.asList(requested.operation(), requested.currency(), requested.unit())); }
        catch (IllegalArgumentException ex) { throw invalid("INVALID_SIMULATION_CONTEXT"); }
        validateFacts(requested.facts());
        var in = new Input(requested.targets(), merchant, requested.storeId(), requested.at(), requested.operation(),
                requested.currency(), requested.unit(), requested.scale(), requested.rounding(), requested.facts(),
                requested.purpose() == null ? PolicyEvaluationPurpose.CONSTRAINTS_AND_FORMULAS : requested.purpose());
        Map<UUID, PolicyDefinition> ds = definitions.findAllById(in.targets().stream().map(Target::policyId).toList()).stream()
                .collect(Collectors.toMap(PolicyDefinition::getId, Function.identity()));
        Map<UUID, PolicyVersion> vs = versions.findAllById(in.targets().stream().map(Target::versionId).toList()).stream()
                .collect(Collectors.toMap(PolicyVersion::getId, Function.identity()));
        for (var t : in.targets()) {
            var d = ds.get(t.policyId()); var v = vs.get(t.versionId());
            if (d == null || d.getOwnerScope() != PolicyOwnerScope.MERCHANT || !merchant.equals(d.getOwnerId())
                    || v == null || !d.getId().equals(v.getPolicyId()))
                throw new BusinessException("POLICY_NOT_FOUND", HttpStatus.NOT_FOUND);
        }
        var codes = ds.values().stream().map(PolicyDefinition::getRuleTypeCode).collect(Collectors.toSet());
        // Missing current assignments are optional for candidate-only simulation, never a LIVE execution policy.
        var context = new PolicyResolutionRequest(codes, null, null, "POLICY_SIMULATION:" + in.operation(), merchant,
                in.storeId(), null, in.at(), in.currency(), in.unit(), PolicyResolutionMode.LIVE, Set.of(), Set.of());
        var current = resolver.resolveInManagementReadSnapshot(context);
        var currentPolicies = current.resolvedPolicies().stream().map(ResolvedPolicySnapshot::policyId).distinct().toList();
        var currentVersions = current.resolvedPolicies().stream().map(ResolvedPolicySnapshot::versionId).distinct().toList();
        if (!currentPolicies.isEmpty()) definitions.findAllById(currentPolicies).forEach(d -> ds.put(d.getId(), d));
        if (!currentVersions.isEmpty()) versions.findAllById(currentVersions).forEach(v -> vs.put(v.getId(), v));
        var rows = parameters.findByVersionIds(vs.keySet()).stream().collect(Collectors.groupingBy(PolicyVersionParameterEntity::getVersionId));
        return new Bundle(in, ds, vs, rows, current);
    }

    private void validateFacts(PolicyEvaluationFacts facts) {
        if (facts == null) return; // Ruleset structural validation has no runtime sample.
        if (facts.decimals().size() + facts.booleans().size() + facts.texts().size() > 64) throw invalid("INVALID_SAMPLE_FACTS");
        Set<String> keys = new HashSet<>();
        for (var values : List.of(facts.decimals(), facts.booleans(), facts.texts())) {
            for (var key : values.keySet()) if (key.isBlank() || key.length() > 128 || !keys.add(key)) throw invalid("INVALID_SAMPLE_FACTS");
        }
        try {
            facts.decimals().values().forEach(PolicyEvaluationCanonicalData::checkDecimal);
            PolicyEvaluationCanonicalData.hash(facts); // Bounds canonical size/Unicode as well as numeric values.
        }
        catch (IllegalArgumentException ex) { throw invalid("INVALID_SAMPLE_FACTS"); }
        if (facts.texts().values().stream().anyMatch(v -> v.length() > 2000)) throw invalid("INVALID_SAMPLE_FACTS");
    }

    private List<PolicyVersionParameterEntity> rows(Bundle b, UUID version) { return b.rows().getOrDefault(version, List.of()); }
    private List<ParameterDraftInput> drafts(List<PolicyVersionParameterEntity> rows) {
        return rows.stream().map(p -> ParameterDraftInput.builder().parameterKey(p.getParameterKey()).valueDecimal(p.getValueDecimal())
                .valueBoolean(p.getValueBoolean()).valueText(p.getValueText()).valueUnit(p.getValueUnit()).build()).toList();
    }

    private List<String> validate(Bundle b, Target t) {
        var d = b.definitions().get(t.policyId()); var v = b.versions().get(t.versionId());
        List<String> errors = new ArrayList<>();
        if (v.getStatus() != PolicyLifecycleStatus.DRAFT && v.getStatus() != PolicyLifecycleStatus.APPROVED)
            errors.add("CANDIDATE_POLICY_INVALID");
        if (!registry.isRegistered(d.getRuleTypeCode())) return List.of("UNSUPPORTED_RULE_TYPE");
        try { registry.requireOwnerScope(d.getRuleTypeCode(), d.getOwnerScope().name()); }
        catch (IllegalArgumentException ex) { errors.add("RULE_TYPE_SCOPE_FORBIDDEN"); }
        if (v.getEffectiveFrom() == null || (v.getEffectiveTo() != null && !v.getEffectiveTo().isAfter(v.getEffectiveFrom())))
            errors.add("INVALID_EFFECTIVE_PERIOD");
        if (v.getEffectiveFrom() != null && (b.input().at().isBefore(v.getEffectiveFrom())
                || (v.getEffectiveTo() != null && !b.input().at().isBefore(v.getEffectiveTo())))) errors.add("INSUFFICIENT_CONTEXT");
        var validation = registry.validateDetailed(d.getRuleTypeCode(), v.getParameterSchemaVersion(), d.getPolicyKind().name(),
                d.getMergeStrategy().name(), drafts(rows(b, v.getId())), v.getFormulaCode(), v.getFormulaVersion());
        if (!validation.isValid()) errors.add("INVALID_PARAMETER_SCHEMA");
        if ((v.getFormulaCode() == null) != (v.getFormulaVersion() == null)) errors.add("FORMULA_SCHEMA_INCOMPATIBLE");
        else if (v.getFormulaCode() != null) {
            if (v.getFormulaVersion() < 1) errors.add("FORMULA_NOT_REGISTERED");
            else {
                var key = new FormulaKey(v.getFormulaCode(), v.getFormulaVersion());
                if (!formulas.isRegistered(key)) errors.add("FORMULA_NOT_REGISTERED");
                else if (!formulas.checkCompatibility(key, d.getRuleTypeCode(), v.getParameterSchemaVersion()).isCompatible())
                    errors.add("FORMULA_SCHEMA_INCOMPATIBLE");
            }
        }
        var computed = hasher.sha256(d, v, rows(b, v.getId()));
        if (v.getContentHash() != null && !v.getContentHash().equals(computed)) errors.add("CONTENT_HASH_MISMATCH");
        if (v.getStatus() == PolicyLifecycleStatus.APPROVED && v.getContentHash() == null) errors.add("CONTENT_HASH_MISMATCH");
        if (b.current().resolutionStatus() == PolicyResolutionStatus.UNRESOLVED) errors.add("CURRENT_POLICY_UNRESOLVED");
        if (errors.isEmpty()) {
            for (var parent : b.current().resolvedPolicies()) {
                if (!parent.ruleTypeCode().equals(d.getRuleTypeCode())) continue;
                PolicyConflictResponse result = null;
                if (parent.ownerScope() == PolicyOwnerScope.SYSTEM && parent.mandatory())
                    result = conflicts.checkResolvedHierarchy(d, drafts(rows(b, v.getId())), b.definitions().get(parent.policyId()),
                            b.versions().get(parent.versionId()), rows(b, parent.versionId()));
                boolean storeReplacement = b.current().resolvedPolicies().stream().anyMatch(s -> s.policyId().equals(d.getId())
                        && "STORE".equals(s.assignmentLineage().scope()));
                if (storeReplacement && !parent.policyId().equals(d.getId()) && "MERCHANT".equals(parent.assignmentLineage().scope())
                        && parent.mergeStrategy() == PolicyMergeStrategy.STRICTER_ONLY)
                    result = conflicts.checkResolvedMerchantNarrowing(d, drafts(rows(b, v.getId())), b.definitions().get(parent.policyId()),
                            b.versions().get(parent.versionId()), rows(b, parent.versionId()));
                if (result != null && result.isHasConflict()) errors.add("RULE_SET_CONFLICT");
            }
        }
        return errors.stream().distinct().sorted().toList();
    }

    private ResolvedPolicySnapshot candidate(Bundle b, Target t, ResolvedPolicySnapshot replaced) {
        var d = b.definitions().get(t.policyId()); var v = b.versions().get(t.versionId()); var in = b.input();
        var typed = rows(b, v.getId()).stream().map(p -> new ResolvedPolicyParameter(p.getParameterKey(), p.getValueDecimal(),
                p.getValueBoolean(), p.getValueText(), p.getValueUnit())).toList();
        var lineage = new PolicyResolutionLineage(d.getRuleTypeCode(), d.getId(),
                replaced == null ? null : replaced.assignmentLineage().assignmentId(),
                replaced == null ? null : replaced.assignmentLineage().assignmentRevision(),
                replaced == null ? "UNASSIGNED_CANDIDATE" : replaced.assignmentLineage().scope(),
                replaced == null ? null : replaced.assignmentLineage().bindingMode(), true, "SIMULATED_ONLY_NOT_APPLIED");
        List<String> reasons = new ArrayList<>(List.of("SIMULATION_ONLY"));
        if (replaced == null || replaced.resolutionReasons().contains(PolicyResolutionReason.PRIMARY_FORMULA_SOURCE))
            reasons.add(PolicyResolutionReason.PRIMARY_FORMULA_SOURCE);
        return new ResolvedPolicySnapshot(d.getId(), d.getPolicyCode(), d.getRuleTypeCode(), v.getId(), v.getVersionNo(),
                v.getRevision(), v.getParameterSchemaVersion(), v.getFormulaCode(), v.getFormulaVersion(), d.getPolicyKind(),
                d.getMergeStrategy(), d.getOwnerScope(), d.isMandatory(), true, registry.require(d.getRuleTypeCode()).resolutionSemantics(),
                hasher.sha256(d, v, rows(b, v.getId())), in.merchantId(), in.storeId(), "POLICY_SIMULATION:" + in.operation(),
                in.currency(), in.unit(), in.at(), v.getEffectiveFrom(), v.getEffectiveTo(), typed, lineage, reasons);
    }

    private Run run(List<ResolvedPolicySnapshot> group, Input in) {
        if (in.facts() == null) return failedRun("INSUFFICIENT_CONTEXT");
        List<PolicyAtomicEvaluationResult> atoms = new ArrayList<>();
        for (var s : group) {
            try { atoms.add(evaluator.constraint(s, in.facts())); }
            catch (IllegalArgumentException | ClassCastException ex) { atoms.add(evaluator.unresolved(s, "INVALID_SAMPLE_FACTS")); }
        }
        var decision = combine(atoms);
        if (decision == PolicyEvaluationDecision.ALLOW && in.purpose() == PolicyEvaluationPurpose.CONSTRAINTS_AND_FORMULAS
                && group.stream().anyMatch(s -> s.formulaCode() != null)) {
            var primary = group.stream().filter(s -> s.formulaCode() != null
                    && s.resolutionReasons().contains(PolicyResolutionReason.PRIMARY_FORMULA_SOURCE)).toList();
            if (primary.size() != 1) return failedRun("PRIMARY_FORMULA_SOURCE_UNVERIFIED");
            int index = group.indexOf(primary.getFirst());
            atoms.set(index, evaluator.calculate(primary.getFirst(), in.facts(), new PolicyEvaluationContext(in.at(), in.scale(), in.rounding())));
        }
        var values = atoms.stream().filter(a -> !a.calculatedValues().isEmpty()).findFirst()
                .map(PolicyAtomicEvaluationResult::calculatedValues).orElse(Map.of());
        return new Run(combine(atoms), List.copyOf(atoms), values, atoms.stream().flatMap(a -> a.violations().stream()).toList());
    }

    private PolicyEvaluationDecision combine(List<PolicyAtomicEvaluationResult> atoms) {
        if (atoms.isEmpty() || atoms.stream().anyMatch(a -> a.decision() == PolicyEvaluationDecision.UNRESOLVED)) return PolicyEvaluationDecision.UNRESOLVED;
        if (atoms.stream().anyMatch(a -> a.decision() == PolicyEvaluationDecision.DENY)) return PolicyEvaluationDecision.DENY;
        return atoms.stream().anyMatch(a -> a.decision() == PolicyEvaluationDecision.ALLOW)
                ? PolicyEvaluationDecision.ALLOW : PolicyEvaluationDecision.NOT_APPLICABLE;
    }
    private Run failedRun(String code) { return new Run(PolicyEvaluationDecision.UNRESOLVED, List.of(), Map.of(), List.of(violation(code))); }
    private PolicyEvaluationViolation violation(String code) { return new PolicyEvaluationViolation(code, null, "Simulation contract not satisfied", null, null); }
    private BusinessException invalid(String code) { return new BusinessException(code, HttpStatus.BAD_REQUEST); }

    private PolicySimulationResponse simulation(Bundle b, Target t, boolean replaceContext) {
        var d = b.definitions().get(t.policyId()); var v = b.versions().get(t.versionId());
        var errors = new ArrayList<>(validate(b, t));
        List<String> warnings = new ArrayList<>(List.of("SIMULATED_NOT_BUSINESS_AUTHORITY", "SYSTEM_MANIFEST_COMPLETENESS_NOT_ASSERTED"));
        if (b.input().purpose() == PolicyEvaluationPurpose.CONSTRAINTS_ONLY) warnings.add("CONSTRAINTS_ONLY_FORMULA_NOT_EXECUTED");
        if (v.getStatus() == PolicyLifecycleStatus.DRAFT) warnings.add("DRAFT_IS_NOT_APPROVAL_EVIDENCE");
        var group = b.current().resolvedPolicies().stream().filter(s -> s.ruleTypeCode().equals(d.getRuleTypeCode())).toList();
        var matches = group.stream().filter(s -> s.policyId().equals(d.getId())).toList();
        if (matches.size() > 1) errors.add("AMBIGUOUS_CANDIDATE_ASSIGNMENT");
        if (replaceContext && matches.size() != 1) errors.add("CANDIDATE_REQUIRES_ASSIGNMENT_OR_PRECEDENCE_REVIEW");
        if (replaceContext) warnings.add("COUNTERFACTUAL_REPLACEMENT_NOT_POST_PUBLISH_RESOLUTION");
        if (matches.size() == 1 && matches.getFirst().assignmentLineage().bindingMode() == PolicyBindingMode.PINNED_VERSION)
            warnings.add("PINNED_COUNTERFACTUAL_ONLY_ASSIGNMENT_UNCHANGED");
        if (!replaceContext) warnings.add("CANDIDATE_ONLY_NOT_FULL_EFFECTIVE_CONTEXT");
        Run result;
        if (!errors.isEmpty()) {
            result = new Run(PolicyEvaluationDecision.UNRESOLVED, List.of(), Map.of(), errors.stream().distinct().sorted().map(this::violation).toList());
        } else {
            var selected = candidate(b, t, matches.isEmpty() ? null : matches.getFirst());
            List<ResolvedPolicySnapshot> sample = new ArrayList<>();
            if (replaceContext) {
                for (var s : group) sample.add(s.policyId().equals(d.getId()) ? selected : s);
            } else {
                // Atomic candidate experiment plus independent mandatory constraints. Not a distribution preview.
                sample.add(selected);
                group.stream().filter(s -> s.ownerScope() == PolicyOwnerScope.SYSTEM && s.mandatory()).forEach(sample::add);
            }
            result = run(sample, b.input());
        }
        String status = errors.isEmpty() ? result.decision() == PolicyEvaluationDecision.UNRESOLVED
                ? "SIMULATION_UNRESOLVED" : "SIMULATION_SUCCESS" : "VALIDATION_FAILED";
        return PolicySimulationResponse.builder().simulationStatus(status).policyId(d.getId()).candidateVersionId(v.getId())
                .versionNo(v.getVersionNo()).simulatedDecision(result.decision()).calculatedValues(result.calculated())
                .violations(result.violations()).constraintResults(result.atoms()).warnings(List.copyOf(warnings))
                .formulaCode(v.getFormulaCode()).formulaVersion(v.getFormulaVersion()).dryRun(true)
                .snapshotEvidence(evidence(b, d, v, result)).build();
    }

    private PolicySimulationEvidence evidence(Bundle b, PolicyDefinition d, PolicyVersion v, Run run) {
        String computed = hasher.sha256(d, v, rows(b, v.getId()));
        String factsHash = PolicyEvaluationCanonicalData.hash(Arrays.asList("SIMULATION_SAMPLE_V1", b.input().facts()));
        var in = b.input();
        String evidence = PolicyEvaluationCanonicalData.hash(Arrays.asList("POLICY_SIMULATION_V1", d.getId(), v.getId(),
                v.getRevision(), v.getStatus(), v.getContentHash(), computed, in.merchantId(), in.storeId(), in.at(),
                in.operation(), in.currency(), in.unit(), in.scale(), in.rounding(), in.purpose(), factsHash,
                run.decision(), run.atoms(), run.calculated(), run.violations()));
        return new PolicySimulationEvidence(d.getId(), v.getId(), v.getRevision(), v.getStatus().name(), v.getContentHash(),
                computed, v.getParameterSchemaVersion(), v.getFormulaCode(), v.getFormulaVersion(), in.at(), in.purpose(), factsHash, evidence);
    }

    private PolicyComparisonResponse comparison(Bundle b) {
        var t = b.input().targets().getFirst(); var d = b.definitions().get(t.policyId()); var v = b.versions().get(t.versionId());
        var candidateResult = simulation(b, t, true);
        var group = b.current().resolvedPolicies().stream().filter(s -> s.ruleTypeCode().equals(d.getRuleTypeCode())).toList();
        var matched = group.stream().filter(s -> s.policyId().equals(d.getId())).toList();
        var current = b.current().resolutionStatus() == PolicyResolutionStatus.UNRESOLVED || matched.size() != 1
                ? failedRun("CURRENT_POLICY_UNRESOLVED") : run(group, b.input());
        PolicyVersion cv = matched.size() == 1 ? b.versions().get(matched.getFirst().versionId()) : null;
        boolean compatible = cv != null && cv.getParameterSchemaVersion() == v.getParameterSchemaVersion();
        var warnings = new ArrayList<>(candidateResult.getWarnings());
        if (!compatible) warnings.add("INCOMPATIBLE_POLICY_VERSIONS_NO_BUSINESS_PARAMETER_DIFF");
        if (matched.size() != 1) warnings.add("CANDIDATE_REQUIRES_ASSIGNMENT_OR_PRECEDENCE_REVIEW");
        boolean complete = compatible && current.decision() != PolicyEvaluationDecision.UNRESOLVED
                && "SIMULATION_SUCCESS".equals(candidateResult.getSimulationStatus());
        return PolicyComparisonResponse.builder().policyId(d.getId()).currentVersionId(cv == null ? null : cv.getId())
                .currentVersionNo(cv == null ? null : cv.getVersionNo()).candidateVersionId(v.getId()).candidateVersionNo(v.getVersionNo())
                .comparisonStatus(complete ? "SIMULATED_COMPARISON" : "SIMULATION_UNRESOLVED")
                .currentDecision(current.decision()).candidateDecision(candidateResult.getSimulatedDecision())
                .currentCalculatedValues(current.calculated()).candidateCalculatedValues(candidateResult.getCalculatedValues())
                .currentViolations(current.violations()).candidateViolations(candidateResult.getViolations())
                .currentResults(current.atoms()).candidateResults(candidateResult.getConstraintResults())
                .currentEvidence(cv == null ? null : evidence(b, d, cv, current)).candidateEvidence(candidateResult.getSnapshotEvidence())
                .parameterDifferences(diff(cv == null ? List.of() : rows(b, cv.getId()), rows(b, v.getId()), compatible))
                .warnings(List.copyOf(warnings)).dryRun(true).build();
    }

    private List<ParameterDifference> diff(List<PolicyVersionParameterEntity> before, List<PolicyVersionParameterEntity> after, boolean compatible) {
        var left = before.stream().collect(Collectors.toMap(PolicyVersionParameterEntity::getParameterKey, Function.identity()));
        var right = after.stream().collect(Collectors.toMap(PolicyVersionParameterEntity::getParameterKey, Function.identity()));
        Set<String> keys = new TreeSet<>(left.keySet()); keys.addAll(right.keySet());
        List<ParameterDifference> out = new ArrayList<>();
        for (var key : keys) {
            var a = left.get(key); var z = right.get(key);
            String at = type(a), zt = type(z);
            Object av = value(a), zv = value(z);
            boolean sameValue = av instanceof BigDecimal ad && zv instanceof BigDecimal zd ? ad.compareTo(zd) == 0 : Objects.equals(av, zv);
            boolean same = Objects.equals(at, zt) && sameValue && Objects.equals(a == null ? null : a.getValueUnit(), z == null ? null : z.getValueUnit());
            out.add(ParameterDifference.builder().parameterKey(key).valueType(Objects.equals(at, zt) ? at : null)
                    .currentValueType(at).candidateValueType(zt).currentPresent(a != null).candidatePresent(z != null)
                    .currentValue(av).candidateValue(zv).currentUnit(a == null ? null : a.getValueUnit())
                    .candidateUnit(z == null ? null : z.getValueUnit()).schemaCompatible(compatible)
                    .diffStatus(a == null ? "ADDED" : z == null ? "REMOVED" : same ? "UNCHANGED" : "CHANGED").build());
        }
        return List.copyOf(out);
    }
    private Object value(PolicyVersionParameterEntity p) {
        return p == null ? null : p.getValueDecimal() != null ? p.getValueDecimal() : p.getValueBoolean() != null ? p.getValueBoolean() : p.getValueText();
    }
    private String type(PolicyVersionParameterEntity p) {
        return p == null ? null : p.getValueDecimal() != null ? "DECIMAL" : p.getValueBoolean() != null ? "BOOLEAN" : "TEXT";
    }

    @Override
    public RuleSetValidationResult validateRuleSet(RuleSetValidationRequest request) {
        if (request == null || request.getCandidateRules() == null || request.getCandidateRules().isEmpty()
                || request.getCandidateRules().size() > 25 || request.getCandidateRules().stream().anyMatch(Objects::isNull))
            throw invalid("INVALID_SIMULATION_CONTEXT");
        var candidates = List.copyOf(request.getCandidateRules());
        var targets = candidates.stream().map(c -> target(c.getPolicyId(), c.getCandidateVersionId())).toList();
        var b = load(new Input(targets, request.getMerchantId(), request.getStoreId(), request.getEffectiveAt(),
                "RULE_SET_VALIDATION", request.getCurrency(), request.getUnit(), null, null, null, PolicyEvaluationPurpose.CONSTRAINTS_ONLY));
        List<RuleValidationDetail> details = new ArrayList<>(); List<String> composition = new ArrayList<>();
        Set<UUID> policyIds = new HashSet<>(); Set<String> ruleCodes = new HashSet<>();
        for (int index = 0; index < targets.size(); index++) {
            var t = targets.get(index); var expected = candidates.get(index);
            var d = b.definitions().get(t.policyId()); var v = b.versions().get(t.versionId());
            var errors = new ArrayList<>(validate(b, t));
            // Legacy DTO metadata is only an assertion, never the source of ownership or semantics.
            if ((expected.getRuleTypeCode() != null && !expected.getRuleTypeCode().equals(d.getRuleTypeCode()))
                    || (expected.getPolicyKind() != null && expected.getPolicyKind() != d.getPolicyKind())
                    || (expected.getMergeStrategy() != null && expected.getMergeStrategy() != d.getMergeStrategy())
                    || expected.getSchemaVersion() != v.getParameterSchemaVersion()
                    || (expected.getFormulaCode() != null && !expected.getFormulaCode().equals(v.getFormulaCode()))
                    || (expected.getFormulaVersion() != null && !expected.getFormulaVersion().equals(v.getFormulaVersion()))
                    || (expected.getParameters() != null && !expected.getParameters().isEmpty())) errors.add("UNVERIFIED_CANDIDATE_OVERRIDE");
            if (!policyIds.add(d.getId()) || !ruleCodes.add(d.getRuleTypeCode())) composition.add("RULE_SET_CONFLICT_AMBIGUOUS_CANDIDATE_SCOPE");
            details.add(RuleValidationDetail.builder().policyId(d.getId()).ruleTypeCode(d.getRuleTypeCode()).valid(errors.isEmpty())
                    .violations(errors.stream().distinct().sorted().map(code -> ValidationViolation.builder().code(code)
                            .message("Candidate validation contract not satisfied").build()).toList()).warnings(List.of("STRUCTURAL_VALIDATION_ONLY")).build());
        }
        if (targets.size() > 1 && request.getComposition() != PolicyEvaluationComposition.ALL_REQUIRED)
            composition.add("AGGREGATE_COMPOSITION_NOT_DEFINED");
        boolean valid = composition.isEmpty() && details.stream().allMatch(RuleValidationDetail::isValid);
        return RuleSetValidationResult.builder().valid(valid).validationStatus(valid ? "STRUCTURALLY_VALIDATED" : "VALIDATION_UNRESOLVED")
                .ruleValidations(List.copyOf(details)).compositionConflicts(composition.stream().distinct().sorted().toList())
                .warnings(List.of("NO_RUNTIME_FACTS_EVALUATED", "NO_CROSS_DOMAIN_RELATIONSHIP_INFERRED", "SYSTEM_MANIFEST_COMPLETENESS_NOT_ASSERTED"))
                .dryRun(true).build();
    }

    @Override
    public PolicyPublishImpactResponse previewPublishImpact(PolicyPublishImpactRequest request) {
        return previewSnapshot(request);
    }

    /** Same-module governance orchestration shares PM-12's read snapshot; not a new simulator. */
    @Transactional(readOnly = true, propagation = Propagation.MANDATORY)
    public PolicyPublishImpactResponse previewInManagementReadSnapshot(PolicyPublishImpactRequest request) {
        if (!org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive()
                || !org.springframework.transaction.support.TransactionSynchronizationManager.isCurrentTransactionReadOnly()
                || !java.util.Objects.equals(org.springframework.transaction.support.TransactionSynchronizationManager.getCurrentTransactionIsolationLevel(),
                        org.springframework.transaction.TransactionDefinition.ISOLATION_REPEATABLE_READ)) {
            throw new IllegalStateException("MANAGEMENT_REPEATABLE_READ_SNAPSHOT_REQUIRED");
        }
        return previewSnapshot(request);
    }

    private PolicyPublishImpactResponse previewSnapshot(PolicyPublishImpactRequest request) {
        if (request == null || request.page() < 0 || request.size() < 1 || request.size() > 200
                || (long) request.page() * request.size() > 100000) throw invalid("INVALID_SIMULATION_CONTEXT");
        var b = load(input(request.comparison()), PolicyPermission.POLICY_IMPACT_ANALYSIS); var t = b.input().targets().getFirst();
        var actor = access.requireMerchant(PolicyPermission.POLICY_IMPACT_ANALYSIS);
        if (!b.input().merchantId().toString().equals(actor.merchantId())) throw new BusinessException("NOT_AUTHORIZED", HttpStatus.FORBIDDEN);
        var v = b.versions().get(t.versionId());
        var scheduleResult = schedule.validate(t.policyId(), t.versionId(), v.getEffectiveFrom(), v.getEffectiveTo());
        var comparison = comparison(b);
        boolean candidateEligible = scheduleResult.isValid() && validate(b, t).isEmpty();
        Specification<PolicyAssignment> scope = (root, query, cb) -> cb.and(cb.equal(root.get("policyId"), t.policyId()),
                cb.equal(root.get("merchantId"), b.input().merchantId()), cb.isNull(root.get("revokedAt")),
                b.input().storeId() == null ? cb.equal(root.get("targetScope"), PolicyTargetScope.MERCHANT)
                        : cb.or(cb.equal(root.get("targetScope"), PolicyTargetScope.MERCHANT), cb.and(
                                cb.equal(root.get("targetScope"), PolicyTargetScope.STORE), cb.equal(root.get("targetStoreId"), b.input().storeId()))));
        var page = assignments.findAll(scope, PageRequest.of(request.page(), request.size(), Sort.by("id")));
        var impacts = page.stream().map(a -> new PolicyPublishImpactResponse.AssignmentImpact(a.getId(), a.getRevision(),
                a.getTargetScope(), a.getTargetStoreId(), a.getBindingMode(), a.getPinnedVersionId(), a.getStatus(),
                a.getEffectiveFrom(), a.getEffectiveTo(), projectedEffect(a, b, v, candidateEligible))).toList();
        return new PolicyPublishImpactResponse(scheduleResult.isValid() && "SIMULATED_COMPARISON".equals(comparison.getComparisonStatus())
                ? "SIMULATED_PREVIEW" : "PREVIEW_UNRESOLVED", true, comparison, scheduleResult, impacts, page.getTotalElements(),
                request.page(), request.size(), List.of("STRUCTURAL_IMPACT_FOR_SELECTED_CONTEXT_ONLY", "NO_FUTURE_TRANSACTION_COUNT_ASSERTED",
                        "PINNED_VERSION_NEVER_AUTO_SWITCHES", "MANDATORY_HIERARCHY_CHECKED_AT_SAMPLE_TIME_ONLY",
                        "FULL_CANDIDATE_WINDOW_NOT_PROVEN", "PUBLISH_MUST_REVALIDATE_IN_ITS_OWN_TRANSACTION", "NO_ACTUAL_PRODUCTION_IMPACT_ASSERTED"));
    }

    private String projectedEffect(PolicyAssignment a, Bundle b, PolicyVersion candidate, boolean scheduleValid) {
        if (a.getBindingMode() == PolicyBindingMode.PINNED_VERSION) return "PINNED_VERSION_UNCHANGED";
        var at = b.input().at();
        if (a.getStatus() != PolicyAssignmentStatus.ENABLED || (a.getEffectiveFrom() != null && at.isBefore(a.getEffectiveFrom()))
                || (a.getEffectiveTo() != null && !at.isBefore(a.getEffectiveTo()))) return "ASSIGNMENT_NOT_ACTIVE_AT_REQUESTED_TIME";
        if (!scheduleValid || candidate.getEffectiveFrom() == null || at.isBefore(candidate.getEffectiveFrom())
                || (candidate.getEffectiveTo() != null && !at.isBefore(candidate.getEffectiveTo()))) return "CANDIDATE_NOT_ELIGIBLE_AT_REQUESTED_TIME";
        boolean selected = b.current().resolvedPolicies().stream().anyMatch(s -> a.getId().equals(s.assignmentLineage().assignmentId()));
        boolean activeTemporary = b.current().resolvedPolicies().stream().anyMatch(s -> candidate.getPolicyId().equals(s.policyId())
                && s.versionEffectiveTo() != null);
        if (selected && candidate.getEffectiveTo() == null && activeTemporary) return "BASELINE_SHADOWED_BY_TEMPORARY_AT_REQUESTED_TIME";
        return selected ? "FOLLOW_MAY_SELECT_CANDIDATE_AT_REQUESTED_TIME" : "SHADOWED_OR_REQUIRES_PRECEDENCE_REVIEW";
    }
}
