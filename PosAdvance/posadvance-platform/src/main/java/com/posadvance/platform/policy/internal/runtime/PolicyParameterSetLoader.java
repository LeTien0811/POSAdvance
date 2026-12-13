package com.posadvance.platform.policy.internal.runtime;

import com.posadvance.platform.policy.api.dto.*;
import com.posadvance.platform.policy.api.enums.*;
import com.posadvance.platform.policy.internal.application.PolicySnapshotHasher;
import com.posadvance.platform.policy.internal.integrity.PolicyEvaluationCanonicalData;
import com.posadvance.platform.policy.internal.persistence.entity.*;
import com.posadvance.platform.policy.internal.persistence.repository.PolicyVersionParameterRepository;
import com.posadvance.platform.policy.internal.registry.PolicyRuleRegistry;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.*;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import java.util.*;

/** Internal selected-Version loader, no public arbitrary-version fetch endpoint and no shared cache. */
@Component
@RequiredArgsConstructor
public class PolicyParameterSetLoader {
    private static final int BATCH_SIZE = 128;
    private final PolicyVersionParameterRepository parameters;
    private final PolicyRuleRegistry registry;
    private final PolicySnapshotHasher hasher;

    public record Source(PolicyDefinition definition, PolicyVersion version) { }
    /** Mutable JPA rows never leave the Policy transaction; only parameterSets enter public snapshots. */
    public record Loaded(Map<UUID, PolicyParameterSet> parameterSets,
            Map<UUID, List<PolicyVersionParameterEntity>> rows, Map<UUID, String> errors) { }

    @Transactional(readOnly = true, propagation = Propagation.MANDATORY)
    public Loaded load(UUID authorizedMerchantId, Collection<Source> sources) {
        if (!TransactionSynchronizationManager.isActualTransactionActive()
                || !TransactionSynchronizationManager.isCurrentTransactionReadOnly()
                || !Objects.equals(TransactionSynchronizationManager.getCurrentTransactionIsolationLevel(),
                        org.springframework.transaction.TransactionDefinition.ISOLATION_REPEATABLE_READ)) {
            throw new IllegalStateException("POLICY_PARAMETER_READ_SNAPSHOT_REQUIRED");
        }
        Objects.requireNonNull(authorizedMerchantId);
        Map<UUID, Source> unique = new LinkedHashMap<>();
        for (var source : sources) {
            var d = Objects.requireNonNull(source.definition()); var v = Objects.requireNonNull(source.version());
            if (!d.getId().equals(v.getPolicyId()) || v.getStatus() != PolicyLifecycleStatus.PUBLISHED
                    || !((d.getOwnerScope() == PolicyOwnerScope.SYSTEM && d.getOwnerId() == null)
                    || (d.getOwnerScope() == PolicyOwnerScope.MERCHANT && authorizedMerchantId.equals(d.getOwnerId())))) {
                throw new IllegalArgumentException("INVALID_POLICY_PARAMETER_SOURCE");
            }
            unique.putIfAbsent(v.getId(), source);
        }
        var ids = List.copyOf(unique.keySet());
        Map<UUID, List<PolicyVersionParameterEntity>> grouped = new HashMap<>();
        for (int start = 0; start < ids.size(); start += BATCH_SIZE) {
            for (var row : parameters.findByVersionIds(ids.subList(start, Math.min(start + BATCH_SIZE, ids.size())))) {
                if (!unique.containsKey(row.getVersionId())) throw new IllegalStateException("UNEXPECTED_POLICY_PARAMETER_VERSION");
                grouped.computeIfAbsent(row.getVersionId(), ignored -> new ArrayList<>()).add(row);
            }
        }
        Map<UUID, PolicyParameterSet> sets = new LinkedHashMap<>(); Map<UUID, String> errors = new LinkedHashMap<>();
        for (var source : unique.values()) {
            var d = source.definition(); var v = source.version();
            var rows = grouped.getOrDefault(v.getId(), List.of());
            if (d.getPolicyKind() == null || d.getMergeStrategy() == null) { errors.put(v.getId(), "INVALID_POLICY_METADATA"); continue; }
            try {
                registry.requireOwnerScope(d.getRuleTypeCode(), d.getOwnerScope().name());
                var input = rows.stream().map(p -> ParameterDraftInput.builder().parameterKey(p.getParameterKey())
                        .valueDecimal(p.getValueDecimal()).valueBoolean(p.getValueBoolean()).valueText(p.getValueText()).valueUnit(p.getValueUnit()).build()).toList();
                var validation = registry.validateDetailed(d.getRuleTypeCode(), v.getParameterSchemaVersion(), d.getPolicyKind().name(),
                        d.getMergeStrategy().name(), input, v.getFormulaCode(), v.getFormulaVersion());
                if (!validation.isValid()) { errors.put(v.getId(), "INVALID_PARAMETER_SCHEMA"); continue; }
                if (!Objects.equals(v.getContentHash(), hasher.sha256(d, v, rows))) { errors.put(v.getId(), "CONTENT_HASH_MISMATCH"); continue; }
                var immutable = rows.stream().map(p -> new ResolvedPolicyParameter(p.getParameterKey(), p.getValueDecimal(),
                        p.getValueBoolean(), p.getValueText(), p.getValueUnit())).toList();
                sets.put(v.getId(), new PolicyParameterSet(d.getId(), v.getId(), d.getRuleTypeCode(), v.getParameterSchemaVersion(),
                        v.getContentHash(), registryRevision(d.getRuleTypeCode()), immutable));
            } catch (IllegalArgumentException ex) { errors.put(v.getId(), "INVALID_PARAMETER_SCHEMA"); }
        }
        Map<UUID, List<PolicyVersionParameterEntity>> frozenRows = new HashMap<>();
        grouped.forEach((id, rows) -> frozenRows.put(id, List.copyOf(rows)));
        return new Loaded(Map.copyOf(sets), Map.copyOf(frozenRows), Map.copyOf(errors));
    }

    /** Fingerprint of actual Java PM-13 compatibility metadata, NOT a replacement contentHash. */
    private String registryRevision(String code) {
        var rule = registry.require(code);
        var schema = rule.parameters().values().stream().sorted(Comparator.comparing(PolicyRuleRegistry.ParameterSpec::key))
                .map(p -> Arrays.asList(p.key(), p.type(), p.unit(), p.required(), p.minimum(), p.maximum(), p.allowedValues())).toList();
        return PolicyEvaluationCanonicalData.hash(Arrays.asList("PM13_COMPATIBILITY_V1", rule.code(), rule.schemaVersion(), schema,
                rule.allowedOwnerScopes(), rule.allowedPolicyKinds(), rule.allowedMergeStrategies(), rule.requiresFormula(),
                rule.supportedFormulaCodes(), rule.resolutionSemantics(), rule.implementationStatus()));
    }
}
