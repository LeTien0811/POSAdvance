package com.posadvance.platform.policy.internal.resolution;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.policy.api.FormulaKey;
import com.posadvance.platform.policy.api.FormulaRegistry;
import com.posadvance.platform.policy.api.PolicyResolutionReason;
import com.posadvance.platform.policy.api.dto.*;
import com.posadvance.platform.policy.api.enums.*;
import com.posadvance.platform.policy.internal.application.PolicyConflictChecker;
import com.posadvance.platform.policy.internal.application.PolicyPublishedVersionSelector;
import com.posadvance.platform.policy.internal.integrity.PolicyResolutionSealService;
import com.posadvance.platform.policy.internal.persistence.entity.*;
import com.posadvance.platform.policy.internal.persistence.repository.*;
import com.posadvance.platform.policy.internal.registry.PolicyRuleRegistry;
import com.posadvance.platform.policy.internal.runtime.PolicyParameterSetLoader;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import java.time.Instant;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/** PM-09 LIVE resolver. No persistence mutations, evaluators, providers, or caches. */
@Service
@RequiredArgsConstructor
public class PolicyContextResolutionService {
    private final PolicyResolutionContextGuard guard;
    private final PolicyDefinitionRepository definitions;
    private final PolicyAssignmentRepository assignments;
    private final PolicyVersionRepository versions;
    private final PolicyParameterSetLoader parameterSets;
    private final PolicyPublishedVersionSelector timeline;
    private final PolicyRuleRegistry registry;
    private final FormulaRegistry formulas;
    private final PolicyConflictChecker conflictChecker;
    private final PolicyResolutionSealService seals;

    /**
     * An independent read transaction gives both a fresh persistence context and one
     * repeatable database snapshot, even when the domain caller uses READ_COMMITTED.
     * Uncommitted policy administration in the caller is intentionally not visible.
     */
    @Transactional(readOnly = true, propagation = Propagation.REQUIRES_NEW, isolation = Isolation.REPEATABLE_READ)
    public PolicyResolutionResponse resolve(PolicyResolutionRequest request) {
        return resolveSnapshot(request);
    }

    /** Internal management orchestration only: share PM-10's fresh read snapshot.
     * LIVE resolve keeps its independent transaction and origin checks unchanged.
     */
    @Transactional(readOnly = true, propagation = Propagation.MANDATORY)
    public PolicyResolutionResponse resolveInManagementReadSnapshot(PolicyResolutionRequest request) {
        var isolation = org.springframework.transaction.support.TransactionSynchronizationManager.getCurrentTransactionIsolationLevel();
        if (!org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive()
                || !org.springframework.transaction.support.TransactionSynchronizationManager.isCurrentTransactionReadOnly()
                || isolation == null || isolation != java.sql.Connection.TRANSACTION_REPEATABLE_READ) {
            throw new IllegalStateException("MANAGEMENT_REPEATABLE_READ_SNAPSHOT_REQUIRED");
        }
        return resolveSnapshot(request);
    }

    private PolicyResolutionResponse resolveSnapshot(PolicyResolutionRequest request) {
        guard.verify(request);
        List<PolicyResolutionDiagnostic> diagnostics = new ArrayList<>();
        List<PolicyResolutionLineage> lineage = new ArrayList<>();
        List<ResolvedPolicySnapshot> snapshots = new ArrayList<>();
        if (request.resolutionMode() != PolicyResolutionMode.LIVE) {
            error(diagnostics, "REPLAY_REQUIRES_HISTORICAL_EVIDENCE", null,
                    "Use authenticated historical version evidence, never today's assignments");
            return result(request, snapshots, diagnostics, lineage);
        }
        if (nonBlank(request.policyFamily()) || nonBlank(request.resourceClassification())) {
            error(diagnostics, "UNSUPPORTED_CONTEXT_FILTER", null,
                    "No authoritative family/classification matching contract exists in the current registry");
            return result(request, snapshots, diagnostics, lineage);
        }
        for (String code : new TreeSet<>(request.ruleTypeCodes())) {
            if (!registry.isRegistered(code)) error(diagnostics, "UNKNOWN_RULE_TYPE", code, "RuleType is not registered");
        }
        if (!diagnostics.isEmpty()) return result(request, snapshots, diagnostics, lineage);

        var available = definitions.findResolutionDefinitions(request.ruleTypeCodes(), request.merchantId());
        var byId = available.stream().collect(Collectors.toMap(PolicyDefinition::getId, Function.identity()));
        var distributed = assignments.findResolutionAssignments(request.merchantId(), request.storeId(),
                request.effectiveAt(), request.ruleTypeCodes());
        List<Candidate> candidates = new ArrayList<>();
        for (PolicyDefinition definition : available) {
            if (definition.getOwnerScope() == PolicyOwnerScope.SYSTEM) {
                candidates.add(new Candidate(definition, null, "SYSTEM"));
            }
        }
        for (PolicyAssignment assignment : distributed) {
            PolicyDefinition definition = byId.get(assignment.getPolicyId());
            if (definition == null || definition.getOwnerScope() != PolicyOwnerScope.MERCHANT
                    || !request.merchantId().equals(definition.getOwnerId())) {
                // The assignment belongs to the selected tenant, but its policy ownership is corrupt/foreign.
                // No foreign policy/version IDs or content are returned.
                error(diagnostics, "FORBIDDEN_CROSS_TENANT", null, "Assignment references an unauthorized policy");
                continue;
            }
            candidates.add(new Candidate(definition, assignment, assignment.getTargetScope().name()));
        }

        List<Candidate> selected = new ArrayList<>();
        Set<Candidate> formulaSources = new HashSet<>();
        for (String code : new TreeSet<>(request.ruleTypeCodes())) {
            selectScope(code, candidates.stream().filter(c -> code.equals(c.definition().getRuleTypeCode())).toList(),
                    request, selected, formulaSources, lineage, diagnostics);
        }
        if (selected.isEmpty()) return result(request, snapshots, diagnostics, lineage);

        Set<UUID> policyIds = selected.stream().map(c -> c.definition().getId()).collect(Collectors.toSet());
        Map<UUID, List<PolicyVersion>> published = versions.findByPolicyIdInAndStatus(policyIds, PolicyLifecycleStatus.PUBLISHED)
                .stream().collect(Collectors.groupingBy(PolicyVersion::getPolicyId));
        Map<Candidate, PolicyVersion> chosen = new LinkedHashMap<>();
        for (Candidate candidate : selected) {
            try {
                chosen.put(candidate, selectVersion(candidate, request, published.getOrDefault(candidate.definition().getId(), List.of())));
            } catch (ResolutionFailure ex) {
                error(diagnostics, ex.code, candidate.definition().getRuleTypeCode(), ex.getMessage());
                reject(lineage, candidate, ex.code);
            } catch (BusinessException ex) {
                error(diagnostics, ex.getStatus() == HttpStatus.NOT_FOUND
                                ? "EFFECTIVE_VERSION_NOT_FOUND" : "AMBIGUOUS_EFFECTIVE_VERSION",
                        candidate.definition().getRuleTypeCode(), ex.getMessage());
                reject(lineage, candidate, "PM07_VERSION_SELECTION_FAILED");
            }
        }
        var loaded = parameterSets.load(request.merchantId(), chosen.entrySet().stream()
                .map(e -> new PolicyParameterSetLoader.Source(e.getKey().definition(), e.getValue())).toList());
        var rows = loaded.rows();
        for (var entry : chosen.entrySet()) {
            Candidate candidate = entry.getKey();
            PolicyVersion version = entry.getValue();
            String parameterError = loaded.errors().get(version.getId());
            if (parameterError != null) {
                error(diagnostics, parameterError, candidate.definition().getRuleTypeCode(), "Policy parameter snapshot validation failed");
                reject(lineage, candidate, parameterError);
                continue;
            }
            try {
                snapshots.add(snapshot(candidate, version, loaded.parameterSets().get(version.getId()), request,
                        formulaSources.contains(candidate)));
            } catch (ResolutionFailure ex) {
                error(diagnostics, ex.code, candidate.definition().getRuleTypeCode(), ex.getMessage());
                reject(lineage, candidate, ex.code);
            } catch (BusinessException ex) {
                error(diagnostics, "UNRESOLVED_POLICY", candidate.definition().getRuleTypeCode(), ex.getMessage());
                reject(lineage, candidate, "SNAPSHOT_VALIDATION_FAILED");
            }
        }
        validateMandatoryHierarchy(chosen, rows, snapshots, diagnostics);
        return result(request, snapshots, diagnostics, lineage);
    }

    private void selectScope(String code, List<Candidate> candidates, PolicyResolutionRequest request,
            List<Candidate> selected, Set<Candidate> formulaSources,
            List<PolicyResolutionLineage> lineage, List<PolicyResolutionDiagnostic> diagnostics) {
        var rule = registry.require(code);
        List<Candidate> mandatory = candidates.stream().filter(this::systemMandatory).toList();
        if (request.requiredSystemRuleTypeCodes().contains(code) && mandatory.isEmpty()) {
            error(diagnostics, "MISSING_REQUIRED_SYSTEM_POLICY", code, "Expected System mandatory policy is missing");
        }
        selected.addAll(mandatory);
        for (Candidate c : mandatory) lineage.add(trace(c, true, "SYSTEM_MANDATORY_INDEPENDENT_OF_ASSIGNMENT"));
        List<Candidate> remaining = candidates.stream().filter(c -> !systemMandatory(c)).toList();
        List<Candidate> stores = atScope(remaining, "STORE");
        List<Candidate> merchants = atScope(remaining, "MERCHANT");
        List<Candidate> defaults = atScope(remaining, "SYSTEM");
        List<Candidate> picked;
        if (Set.of("MIN_CAP", "MAX_FLOOR", "FALSE_WINS").contains(rule.resolutionSemantics())) {
            picked = !stores.isEmpty() || !merchants.isEmpty()
                    ? remaining.stream().filter(c -> !"SYSTEM".equals(c.scope())).toList() : defaults;
            if (stores.size() > 1 || merchants.size() > 1 || (stores.isEmpty() && merchants.isEmpty() && defaults.size() > 1)) {
                error(diagnostics, "AMBIGUOUS_POLICY", code, "Multiple candidates at the same scope; no tie-break contract");
                picked = List.of();
            }
        } else if ("REPLACE_ALLOWED".equals(rule.resolutionSemantics())) {
            picked = !stores.isEmpty() ? stores : !merchants.isEmpty() ? merchants : defaults;
            if (picked.size() > 1) {
                error(diagnostics, "AMBIGUOUS_POLICY", code, "Multiple assignments/definitions at the selected scope; no tie-break contract");
                picked = List.of();
            }
        } else if ("INTERSECT".equals(rule.resolutionSemantics())) {
            // Preserve separate atomic constraints. PM-04 evaluates their conjunction.
            picked = !stores.isEmpty() || !merchants.isEmpty()
                    ? remaining.stream().filter(c -> !"SYSTEM".equals(c.scope())).toList() : defaults;
            if (hasDuplicatePolicyAtScope(picked)) {
                error(diagnostics, "ASSIGNMENT_CONFLICT", code, "Multiple active assignments for the same policy and target");
                picked = List.of();
            }
        } else {
            // DOMAIN_DEFINED has no universal closest-scope or min/max behavior.
            picked = remaining;
            if (picked.size() + mandatory.size() > 1) {
                error(diagnostics, "UNSUPPORTED_COMPOSITION", code, "Domain-specific precedence/composition needs an authoritative contract");
                picked = List.of();
            }
        }
        selected.addAll(picked);
        var primary = !stores.isEmpty() ? stores : !merchants.isEmpty() ? merchants : !defaults.isEmpty() ? defaults : mandatory;
        boolean scalarPrimary = Set.of("MIN_CAP", "MAX_FLOOR", "FALSE_WINS", "REPLACE_ALLOWED")
                .contains(rule.resolutionSemantics()) || picked.size() + mandatory.size() == 1;
        if (scalarPrimary && primary.size() == 1 && (picked.contains(primary.get(0))
                || (remaining.isEmpty() && mandatory.size() == 1))) {
            formulaSources.add(primary.get(0));
        }
        if (nonBlank(request.policyCode()) && !primary.isEmpty()
                && primary.stream().noneMatch(c -> request.policyCode().equals(c.definition().getPolicyCode()))) {
            error(diagnostics, "POLICY_CODE_SCOPE_MISMATCH", code,
                    "Explicit policyCode must match the applicable scope; it cannot hide ancestor/mandatory constraints");
        }
        for (Candidate c : remaining) {
            boolean included = picked.contains(c);
            String reason = "NOT_SELECTED_OR_AMBIGUOUS_AT_SCOPE";
            if (included) reason = "SELECTED_BY_" + rule.resolutionSemantics()
                    + ("MERCHANT".equals(c.scope()) && !stores.isEmpty() ? ":ANCESTOR_CONSTRAINT_RETAINED" : "")
                    + ("MERCHANT".equals(c.scope()) && stores.isEmpty() ? ":NO_STORE_ASSIGNMENT" : "")
                    + ("SYSTEM".equals(c.scope()) && stores.isEmpty() && merchants.isEmpty() ? ":NO_LOWER_SCOPE_ASSIGNMENT" : "");
            lineage.add(trace(c, included, reason));
        }
        if (picked.isEmpty() && mandatory.isEmpty()) {
            if (!remaining.isEmpty() || request.requiredRuleTypeCodes().contains(code)) {
                error(diagnostics, "MISSING_REQUIRED_POLICY", code, "No safe selection; invalid/ambiguous candidates do not permit fallback");
            } else {
                diagnostics.add(new PolicyResolutionDiagnostic("OPTIONAL_POLICY_NOT_FOUND", code, "INFO",
                        "No applicable assignment/default; optionality is an authoritative domain requirement"));
            }
        }
    }

    private PolicyVersion selectVersion(Candidate c, PolicyResolutionRequest request, List<PolicyVersion> published) {
        if (c.assignment() == null) return timeline.select(c.definition().getId(), request.effectiveAt(), published);
        var a = c.assignment();
        if (!request.merchantId().equals(a.getMerchantId()) || !c.definition().getId().equals(a.getPolicyId())
                || a.getStatus() != PolicyAssignmentStatus.ENABLED || a.getRevokedAt() != null
                || (a.getEffectiveFrom() != null && request.effectiveAt().isBefore(a.getEffectiveFrom()))
                || (a.getEffectiveTo() != null && !request.effectiveAt().isBefore(a.getEffectiveTo()))
                || (a.getEffectiveFrom() != null && a.getEffectiveTo() != null && !a.getEffectiveTo().isAfter(a.getEffectiveFrom()))
                || (a.getTargetScope() == PolicyTargetScope.MERCHANT && a.getTargetStoreId() != null)
                || (a.getTargetScope() == PolicyTargetScope.STORE && !Objects.equals(request.storeId(), a.getTargetStoreId()))) {
            throw invalid("INVALID_ASSIGNMENT");
        }
        if (a.getBindingMode() == PolicyBindingMode.FOLLOW_PUBLISHED && a.getPinnedVersionId() == null) {
            return timeline.select(c.definition().getId(), request.effectiveAt(), published);
        }
        if (a.getBindingMode() != PolicyBindingMode.PINNED_VERSION || a.getPinnedVersionId() == null) {
            throw invalid("INVALID_BINDING_MODE");
        }
        return published.stream().filter(v -> a.getPinnedVersionId().equals(v.getId())
                && c.definition().getId().equals(v.getPolicyId()) && v.getEffectiveFrom() != null
                && !request.effectiveAt().isBefore(v.getEffectiveFrom())
                && (v.getEffectiveTo() == null || request.effectiveAt().isBefore(v.getEffectiveTo())))
                .findFirst().orElseThrow(() -> invalid("PINNED_VERSION_NOT_ELIGIBLE", "Rebind through PM-06; no fallback"));
    }

    private ResolvedPolicySnapshot snapshot(Candidate c, PolicyVersion version,
            PolicyParameterSet parameterSet, PolicyResolutionRequest request, boolean primaryFormulaSource) {
        var definition = c.definition();
        if (parameterSet == null || !version.getId().equals(parameterSet.versionId())
                || !definition.getId().equals(parameterSet.policyId())) throw invalid("INVALID_POLICY_SNAPSHOT");
        if (version.getFormulaCode() != null || version.getFormulaVersion() != null) {
            if (version.getFormulaCode() == null || version.getFormulaVersion() == null || version.getFormulaVersion() < 1) {
                throw invalid("FORMULA_SCHEMA_INCOMPATIBLE");
            }
            var key = new FormulaKey(version.getFormulaCode(), version.getFormulaVersion());
            if (!formulas.isRegistered(key)) throw invalid("FORMULA_NOT_REGISTERED");
            if (!formulas.checkCompatibility(key, definition.getRuleTypeCode(), version.getParameterSchemaVersion()).isCompatible()) {
                throw invalid("FORMULA_SCHEMA_INCOMPATIBLE");
            }
        }
        for (var row : parameterSet.parameters()) {
            if ("VND".equals(row.valueUnit()) && !"VND".equals(request.currency())) throw invalid("INVALID_POLICY_CONTEXT", "VND currency required");
            if ("BASE_UNIT".equals(row.valueUnit()) && !"BASE_UNIT".equals(request.unit())) throw invalid("INVALID_POLICY_CONTEXT", "Verified BASE_UNIT required");
        }
        List<ResolvedPolicyParameter> immutable = parameterSet.parameters();
        List<String> reasons = new ArrayList<>(List.of("PM07_VERSION_SELECTION", "PM13_SCHEMA_VALID",
                "CANONICAL_HASH_VALID", "EVALUATION_NOT_EXECUTED"));
        if (primaryFormulaSource) reasons.add(PolicyResolutionReason.PRIMARY_FORMULA_SOURCE);
        return new ResolvedPolicySnapshot(definition.getId(), definition.getPolicyCode(), definition.getRuleTypeCode(),
                version.getId(), version.getVersionNo(), version.getRevision(), version.getParameterSchemaVersion(),
                version.getFormulaCode(), version.getFormulaVersion(), definition.getPolicyKind(), definition.getMergeStrategy(),
                definition.getOwnerScope(), definition.isMandatory(), definition.isMandatory()
                        || request.requiredRuleTypeCodes().contains(definition.getRuleTypeCode())
                        || request.requiredSystemRuleTypeCodes().contains(definition.getRuleTypeCode()),
                registry.require(definition.getRuleTypeCode()).resolutionSemantics(),
                version.getContentHash(), request.merchantId(), request.storeId(), request.domainOperation(), request.currency(), request.unit(),
                request.effectiveAt(), version.getEffectiveFrom(), version.getEffectiveTo(),
                immutable, trace(c, true, systemMandatory(c) ? "MANDATORY_CONSTRAINT" : "SCOPE_SELECTION"),
                reasons);
    }

    private void validateMandatoryHierarchy(Map<Candidate, PolicyVersion> chosen,
            Map<UUID, List<PolicyVersionParameterEntity>> rows, List<ResolvedPolicySnapshot> valid,
            List<PolicyResolutionDiagnostic> diagnostics) {
        Set<UUID> validVersions = valid.stream().map(ResolvedPolicySnapshot::versionId).collect(Collectors.toSet());
        for (var child : chosen.entrySet()) {
            if (child.getKey().definition().getOwnerScope() != PolicyOwnerScope.MERCHANT
                    || !validVersions.contains(child.getValue().getId())) continue;
            var childParameters = rows.getOrDefault(child.getValue().getId(), List.of()).stream()
                    .map(r -> ParameterDraftInput.builder().parameterKey(r.getParameterKey()).valueDecimal(r.getValueDecimal())
                            .valueBoolean(r.getValueBoolean()).valueText(r.getValueText()).valueUnit(r.getValueUnit()).build()).toList();
            for (var system : chosen.entrySet()) {
                if (!systemMandatory(system.getKey()) || !validVersions.contains(system.getValue().getId())
                        || !child.getKey().definition().getRuleTypeCode().equals(system.getKey().definition().getRuleTypeCode())) continue;
                var conflict = conflictChecker.checkResolvedHierarchy(child.getKey().definition(), childParameters,
                        system.getKey().definition(), system.getValue(), rows.getOrDefault(system.getValue().getId(), List.of()));
                if (conflict.isHasConflict()) error(diagnostics, "MANDATORY_POLICY_CONFLICT",
                        child.getKey().definition().getRuleTypeCode(), "Selected policy weakens an effective System mandatory constraint");
            }
            if (!"STORE".equals(child.getKey().scope())) continue;
            for (var parent : chosen.entrySet()) {
                if (!"MERCHANT".equals(parent.getKey().scope()) || !validVersions.contains(parent.getValue().getId())
                        || parent.getKey().definition().getMergeStrategy() != PolicyMergeStrategy.STRICTER_ONLY
                        || !child.getKey().definition().getRuleTypeCode().equals(parent.getKey().definition().getRuleTypeCode())) continue;
                var conflict = conflictChecker.checkResolvedMerchantNarrowing(child.getKey().definition(), childParameters,
                        parent.getKey().definition(), parent.getValue(), rows.getOrDefault(parent.getValue().getId(), List.of()));
                if (conflict.isHasConflict()) error(diagnostics, "SCOPE_POLICY_CONFLICT",
                        child.getKey().definition().getRuleTypeCode(), "Store policy weakens a Merchant STRICTER_ONLY constraint");
            }
        }
    }

    private PolicyResolutionResponse result(PolicyResolutionRequest request, List<ResolvedPolicySnapshot> snapshots,
            List<PolicyResolutionDiagnostic> diagnostics, List<PolicyResolutionLineage> lineage) {
        boolean unresolved = diagnostics.stream().anyMatch(d -> "ERROR".equals(d.severity()));
        // Canonical presentation order only; never a precedence/tie-breaking rule.
        snapshots.sort(Comparator.comparing(ResolvedPolicySnapshot::ruleTypeCode)
                .thenComparing(s -> s.policyId().toString()).thenComparing(s -> s.assignmentLineage().scope()));
        lineage.sort(Comparator.comparing(PolicyResolutionLineage::ruleTypeCode)
                .thenComparing(PolicyResolutionLineage::scope).thenComparing(l -> l.policyId().toString())
                .thenComparing(l -> Objects.toString(l.assignmentId(), "")));
        return seals.seal(request, new PolicyResolutionResponse(unresolved ? PolicyResolutionStatus.UNRESOLVED
                : snapshots.isEmpty() ? PolicyResolutionStatus.NOT_APPLICABLE : PolicyResolutionStatus.RESOLVED,
                unresolved ? List.of() : snapshots, diagnostics, lineage, Instant.now()));
    }

    private boolean systemMandatory(Candidate c) {
        return c.definition().getOwnerScope() == PolicyOwnerScope.SYSTEM && c.definition().isMandatory();
    }

    private List<Candidate> atScope(List<Candidate> candidates, String scope) {
        return candidates.stream().filter(c -> scope.equals(c.scope())).toList();
    }

    private boolean hasDuplicatePolicyAtScope(List<Candidate> candidates) {
        Set<String> seen = new HashSet<>();
        return candidates.stream().anyMatch(c -> !seen.add(c.scope() + ":" + c.definition().getId()));
    }

    private PolicyResolutionLineage trace(Candidate c, boolean selected, String reason) {
        var a = c.assignment();
        return new PolicyResolutionLineage(c.definition().getRuleTypeCode(), c.definition().getId(), a == null ? null : a.getId(),
                a == null ? null : a.getRevision(), c.scope(), a == null ? PolicyBindingMode.FOLLOW_PUBLISHED : a.getBindingMode(), selected, reason);
    }

    private void reject(List<PolicyResolutionLineage> lineage, Candidate candidate, String reason) {
        UUID assignmentId = candidate.assignment() == null ? null : candidate.assignment().getId();
        for (int i = 0; i < lineage.size(); i++) {
            var entry = lineage.get(i);
            if (entry.policyId().equals(candidate.definition().getId()) && Objects.equals(entry.assignmentId(), assignmentId)) {
                lineage.set(i, trace(candidate, false, reason));
            }
        }
    }

    private boolean nonBlank(String value) { return value != null && !value.isBlank(); }
    private ResolutionFailure invalid(String code) { return new ResolutionFailure(code, code); }
    private ResolutionFailure invalid(String code, String detail) { return new ResolutionFailure(code, detail); }
    private void error(List<PolicyResolutionDiagnostic> diagnostics, String code, String rule, String message) {
        diagnostics.add(new PolicyResolutionDiagnostic(code, rule, "ERROR", message));
    }
    private record Candidate(PolicyDefinition definition, PolicyAssignment assignment, String scope) { }
    private static final class ResolutionFailure extends BusinessException {
        private final String code;
        private ResolutionFailure(String code, String detail) {
            super(detail, HttpStatus.CONFLICT);
            this.code = code;
        }
    }
}
