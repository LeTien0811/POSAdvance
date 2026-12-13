package com.posadvance.platform.policy.internal.application;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;
import com.posadvance.platform.policy.api.PolicyResolutionApi;
import com.posadvance.platform.policy.api.dto.*;
import com.posadvance.platform.policy.api.enums.*;
import com.posadvance.platform.policy.internal.persistence.entity.*;
import com.posadvance.platform.policy.internal.persistence.repository.*;
import com.posadvance.platform.policy.internal.registry.PolicyRuleRegistry;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import java.time.Instant;
import java.util.*;

/** Assignment preflight only. Version selection is delegated exclusively to PM-07. */
@Component
@RequiredArgsConstructor
public class PolicyAssignmentValidator {
    private final MerchantQueryApi merchants;
    private final PolicyResolutionApi schedules;
    private final PolicyVersionRepository versions;
    private final PolicyVersionParameterRepository parameters;
    private final PolicyAssignmentRepository assignments;
    private final PolicyRuleRegistry registry;
    private final PolicyConflictChecker conflicts;

    public void ownership(PolicyDefinition definition, UUID merchantId) {
        if (definition.getOwnerScope() != PolicyOwnerScope.MERCHANT
                || !merchantId.equals(definition.getOwnerId())) {
            // No sharing/adoption contract. System mandatory policies are not merchant-managed assignments.
            throw new BusinessException("POLICY_NOT_DISTRIBUTABLE", HttpStatus.FORBIDDEN);
        }
    }

    public List<UUID> targets(UUID merchantId, PolicyTargetScope scope, List<UUID> stores) {
        if (scope == null) invalid("INVALID_TARGET_SCOPE");
        if (scope == PolicyTargetScope.MERCHANT) {
            if (stores != null && !stores.isEmpty()) invalid("INVALID_TARGET_STORE");
            return Collections.singletonList(null);
        }
        if (stores == null || stores.isEmpty() || stores.size() > 200 || stores.stream().anyMatch(Objects::isNull)
                || new HashSet<>(stores).size() != stores.size()) invalid("INVALID_TARGET_STORE");
        var found = merchants.findStoresByIds(stores.stream().map(UUID::toString).toList());
        if (found == null) invalid("INVALID_TARGET_STORE");
        for (UUID id : stores) {
            var store = found.get(id.toString());
            if (store == null || !id.toString().equals(store.storeId())
                    || !merchantId.toString().equals(store.merchantId()) || !"ACTIVE".equals(store.status())) {
                invalid("INVALID_TARGET_STORE");
            }
        }
        return stores.stream().sorted().toList();
    }

    public void reason(String reason) {
        if (reason == null || reason.isBlank() || reason.length() > 2000) invalid("INVALID_ASSIGNMENT_REASON");
    }

    public void window(Instant from, Instant to) {
        // Explicit lower bound avoids treating a future-published version as covering all history.
        if (from == null || (to != null && !to.isAfter(from))) invalid("INVALID_EFFECTIVE_PERIOD");
    }

    public void noOverlap(UUID policyId, UUID merchantId, PolicyTargetScope scope, List<UUID> stores,
                          Instant from, Instant to, UUID excludingId) {
        for (PolicyAssignment other : assignments.findByPolicyIdAndMerchantIdAndRevokedAtIsNull(policyId, merchantId)) {
            if (!Objects.equals(other.getId(), excludingId) && other.getTargetScope() == scope
                    && stores.contains(other.getTargetStoreId())
                    && overlaps(from, to, other.getEffectiveFrom(), other.getEffectiveTo())) {
                // DISABLED retains its allocation until explicitly unassigned. No silent duplicate on retry.
                throw new BusinessException("ASSIGNMENT_CONFLICT", HttpStatus.CONFLICT);
            }
        }
    }

    public List<UUID> binding(PolicyDefinition definition, PolicyBindingMode mode, UUID pinned,
                              Instant from, Instant to, List<String> warnings) {
        window(from, to);
        if (mode == null || (mode == PolicyBindingMode.FOLLOW_PUBLISHED && pinned != null)
                || (mode == PolicyBindingMode.PINNED_VERSION && pinned == null)) invalid("INVALID_BINDING_MODE");
        List<PolicyVersion> published = versions.findByPolicyIdAndStatus(definition.getId(), PolicyLifecycleStatus.PUBLISHED);
        if (mode == PolicyBindingMode.PINNED_VERSION) {
            PolicyVersion version = published.stream().filter(v -> pinned.equals(v.getId())).findFirst()
                    .orElseThrow(() -> new BusinessException("INVALID_PINNED_VERSION", HttpStatus.UNPROCESSABLE_ENTITY));
            if (version.getEffectiveFrom() == null || version.getEffectiveFrom().isAfter(from)
                    || (version.getEffectiveTo() != null
                    && (to == null || to.isAfter(version.getEffectiveTo())))) invalid("POLICY_VERSION_NOT_ELIGIBLE");
            validateVersion(definition, version, from, to, warnings);
            return List.of(version.getId());
        }
        // Check every segment boundary in the requested window, using the existing PM-07 selector.
        // This validates coverage but never stores a selected version or implements scope resolution.
        SortedSet<Instant> points = new TreeSet<>();
        points.add(from);
        for (PolicyVersion version : published) {
            addBoundary(points, version.getEffectiveFrom(), from, to);
            addBoundary(points, version.getEffectiveTo(), from, to);
        }
        List<Instant> boundaries = new ArrayList<>(points);
        Set<UUID> selected = new LinkedHashSet<>();
        for (int i = 0; i < boundaries.size(); i++) {
            Instant start = boundaries.get(i);
            Instant end = i + 1 < boundaries.size() ? boundaries.get(i + 1) : to;
            UUID selectedId = schedules.findEffectivePublishedVersion(definition.getId(), start).getVersionId();
            PolicyVersion version = published.stream().filter(v -> selectedId.equals(v.getId())).findFirst()
                    .orElseThrow(() -> new BusinessException("POLICY_VERSION_NOT_ELIGIBLE", HttpStatus.CONFLICT));
            validateVersion(definition, version, start, end, warnings);
            selected.add(selectedId);
        }
        return List.copyOf(selected);
    }

    private void validateVersion(PolicyDefinition definition, PolicyVersion version,
                                 Instant from, Instant to, List<String> warnings) {
        var rows = parameters.findByVersionIdOrderByParameterKeyAsc(version.getId());
        List<ParameterDraftInput> inputs = rows.stream().map(r -> ParameterDraftInput.builder()
                .parameterKey(r.getParameterKey()).valueDecimal(r.getValueDecimal())
                .valueBoolean(r.getValueBoolean()).valueText(r.getValueText()).valueUnit(r.getValueUnit()).build()).toList();
        try {
            registry.requireOwnerScope(definition.getRuleTypeCode(), definition.getOwnerScope().name());
            var result = registry.validateDetailed(definition.getRuleTypeCode(), version.getParameterSchemaVersion(),
                    definition.getPolicyKind().name(), definition.getMergeStrategy().name(), inputs,
                    version.getFormulaCode(), version.getFormulaVersion());
            if (!result.isValid()) invalid("POLICY_NOT_DISTRIBUTABLE: registry/schema compatibility");
        } catch (IllegalArgumentException ex) {
            invalid("POLICY_NOT_DISTRIBUTABLE: registry/schema compatibility");
        }
        var result = conflicts.check(PolicyConflictCheckRequest.builder().policyId(definition.getId())
                .versionId(version.getId()).ruleTypeCode(definition.getRuleTypeCode())
                .policyKind(definition.getPolicyKind()).mergeStrategy(definition.getMergeStrategy())
                .ownerScope(definition.getOwnerScope()).ownerId(definition.getOwnerId())
                .effectiveFrom(from).effectiveTo(to).parameters(inputs).build());
        if (result == null || result.isHasConflict()) {
            // Do not expose IDs/parameters of System policies through a distribution error.
            throw new BusinessException("ASSIGNMENT_CONFLICT: PM13 hierarchy/parameter constraints", HttpStatus.CONFLICT);
        }
        warnings.addAll(result.getWarnings());
    }

    private void addBoundary(Set<Instant> points, Instant at, Instant from, Instant to) {
        if (at != null && at.isAfter(from) && (to == null || at.isBefore(to))) points.add(at);
    }

    private boolean overlaps(Instant a, Instant b, Instant c, Instant d) {
        return (b == null || c == null || c.isBefore(b)) && (d == null || a == null || a.isBefore(d));
    }

    private void invalid(String code) {
        throw new BusinessException(code, HttpStatus.UNPROCESSABLE_ENTITY);
    }
}
