package com.posadvance.platform.policy.internal.query;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.policy.api.*;
import com.posadvance.platform.policy.api.dto.*;
import com.posadvance.platform.policy.api.dto.PolicyCatalogModels.*;
import com.posadvance.platform.policy.api.enums.*;
import com.posadvance.platform.policy.internal.application.PolicyPublishedVersionSelector;
import com.posadvance.platform.policy.internal.persistence.entity.*;
import com.posadvance.platform.policy.internal.persistence.repository.*;
import com.posadvance.platform.policy.internal.registry.PolicyRuleRegistry;
import com.posadvance.platform.policy.internal.trace.PolicyTraceAccess;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.*;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

/** Management reads only. No command service, formula executor, cache, or audit writer. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true, propagation = Propagation.REQUIRES_NEW, isolation = Isolation.REPEATABLE_READ)
public class PolicyQueryService implements PolicyQueryApi {
    private final PolicyTraceAccess access;
    private final PolicyDefinitionRepository definitions;
    private final PolicyVersionRepository versions;
    private final PolicyVersionParameterRepository parameters;
    private final PolicyCatalogQueries queries;
    private final PolicyPublishedVersionSelector publishedSelector;
    private final PolicyRuleRegistry registry;
    private final PolicyResolutionApi resolution;
    private final PolicyTraceabilityApi traceability;

    @Override
    public Page<Definition> searchPolicyDefinitions(Search q) {
        var actor = access.requireMerchant(PolicyPermission.POLICY_CATALOG);
        if (q == null) throw invalid();
        for (var filter : Arrays.asList(q.policyCode(), q.ruleTypeCode(), q.domainTag(), q.formulaCode())) {
            if (filter != null && (filter.isBlank() || filter.length() > 128)) throw invalid();
        }
        var merchant = UUID.fromString(actor.merchantId());
        if (q.ownerId() != null && !merchant.equals(q.ownerId())) throw forbidden();
        if (q.ownerScope() == PolicyOwnerScope.SYSTEM)
            throw new BusinessException("SYSTEM_POLICY_AUDIT_AUTHORIZATION_UNAVAILABLE", HttpStatus.FORBIDDEN);
        if (q.ownerScope() == PolicyOwnerScope.STORE || q.policyFamily() != null
                || (q.overrideType() != null && !"STORE_SPECIFIC_ASSIGNMENT".equals(q.overrideType()))) throw invalid();
        if (Boolean.TRUE.equals(q.onlyOverrides()) && q.assignmentTargetScope() == PolicyTargetScope.MERCHANT) throw invalid();
        if (q.overrideType() != null && q.assignmentTargetScope() == PolicyTargetScope.MERCHANT) throw invalid();
        access.requireStore(actor, q.storeId());
        // Listing every Store's assignment requires explicit Store context, not Merchant management alone.
        if ((q.assignmentTargetScope() == PolicyTargetScope.STORE || Boolean.TRUE.equals(q.onlyOverrides())
                || q.overrideType() != null) && q.storeId() == null) throw invalid();
        Set<String> domainCodes = null;
        if (q.domainTag() != null) {
            try {
                var domain = PolicyRuleRegistry.Domain.valueOf(q.domainTag());
                domainCodes = registry.catalog().stream().filter(r -> r.domain() == domain)
                        .map(PolicyRuleRegistry.RuleDescriptor::code).collect(Collectors.toSet());
            } catch (IllegalArgumentException ex) { throw invalid(); }
        }
        String sort = q.sort() == null ? "createdAt" : q.sort();
        if (!Set.of("policyCode", "ruleTypeCode", "createdAt").contains(sort)) throw invalid();
        String direction = q.direction() == null ? "DESC" : q.direction();
        if (!Set.of("ASC", "DESC").contains(direction)) throw invalid();
        var page = paging(q.page(), q.size(), Sort.by(Sort.Direction.valueOf(direction), sort).and(Sort.by("id")));
        var result = queries.search(merchant, q, domainCodes, page);
        var at = q.effectiveAt();
        var active = at == null || result.isEmpty() ? List.<PolicyVersion>of()
                : queries.activeVersions(result.stream().map(PolicyDefinition::getId).toList(), at);
        return result.map(d -> definition(d, at, at == null ? null : selection(d.getId(), at, active)));
    }

    @Override
    public Detail getPolicyDetail(UUID policyId, UUID versionId, Instant at) {
        var d = owned(policyId);
        if (versionId == null) throw invalid();
        var v = versions.findById(versionId).filter(row -> policyId.equals(row.getPolicyId()))
                .orElseThrow(this::notFound);
        var time = at == null ? Instant.now() : at;
        var active = queries.activeVersions(List.of(policyId), time);
        return new Detail(definition(d, time, selection(policyId, time, active)),
                version(d, v, parameters.findByVersionIdOrderByParameterKeyAsc(versionId), time));
    }

    @Override
    public Page<Version> getPolicyHistory(UUID policyId, int page, int size, Instant at) {
        var d = owned(policyId);
        var result = queries.history(policyId, paging(page, size, Sort.by(Sort.Direction.DESC, "versionNo", "id")));
        var time = at == null ? Instant.now() : at;
        var rows = result.isEmpty() ? List.<PolicyVersionParameterEntity>of()
                : parameters.findByVersionIds(result.stream().map(PolicyVersion::getId).toList());
        var byVersion = rows.stream().collect(Collectors.groupingBy(PolicyVersionParameterEntity::getVersionId));
        return result.map(v -> version(d, v, byVersion.getOrDefault(v.getId(), List.of()), time));
    }

    @Override
    public PolicyResolutionResponse getEffectivePolicies(EffectiveQuery q) {
        var actor = access.requireMerchant(PolicyPermission.POLICY_CATALOG);
        if (q == null || q.effectiveAt() == null || q.ruleTypeCodes().isEmpty() || q.ruleTypeCodes().size() > 50
                || q.ruleTypeCodes().stream().anyMatch(s -> s == null || s.isBlank() || s.length() > 128)) throw invalid();
        if ((q.currency() != null && !"VND".equals(q.currency())) || (q.unit() != null && !"BASE_UNIT".equals(q.unit()))) throw invalid();
        access.requireStore(actor, q.storeId());
        // Management preview, not a client-supplied business-operation authorization.
        var request = new PolicyResolutionRequest(q.ruleTypeCodes(), null, null, "POLICY_CATALOG_VIEW",
                UUID.fromString(actor.merchantId()), q.storeId(), null, q.effectiveAt(), q.currency(), q.unit(),
                PolicyResolutionMode.LIVE, q.ruleTypeCodes(), Set.of());
        var response = resolution.resolve(request);
        // Never export an execution origin proof from a management preview.
        return new PolicyResolutionResponse(response.resolutionStatus(), response.resolvedPolicies(),
                response.diagnostics(), response.lineage(), response.resolvedAt());
    }

    @Override
    public Lineage getPolicyLineage(EffectiveQuery query) {
        var r = getEffectivePolicies(query);
        return new Lineage(r.resolutionStatus(), r.lineage(), r.resolvedPolicies(), r.diagnostics(), r.resolvedAt());
    }

    @Override
    public Page<PolicyAuditEntryResponse> getPolicyAuditTrail(PolicyAuditTrailQuery query) {
        if (query == null) throw invalid();
        owned(query.policyId());
        return traceability.getPolicyAuditTrail(query);
    }

    @Override
    public PolicyVersionProvenanceResponse getPolicyProvenance(UUID policyId, UUID versionId) {
        owned(policyId);
        if (versionId == null) throw invalid();
        return traceability.getPolicyVersionProvenance(policyId, versionId);
    }

    private PolicyDefinition owned(UUID id) {
        var actor = access.requireMerchant(PolicyPermission.POLICY_CATALOG);
        if (id == null) throw invalid();
        // Foreign, absent and SYSTEM governance resources have identical not-found responses here.
        return definitions.findById(id).filter(d -> d.getOwnerScope() == PolicyOwnerScope.MERCHANT
                && UUID.fromString(actor.merchantId()).equals(d.getOwnerId())).orElseThrow(this::notFound);
    }

    private Definition definition(PolicyDefinition d, Instant at, EffectiveSelection selected) {
        return new Definition(d.getId(), d.getPolicyCode(), d.getRuleTypeCode(), d.getPolicyKind(), d.getMergeStrategy(),
                d.getOwnerScope(), d.getOwnerId(), d.isMandatory(), d.getCreatedAt(), at, selected);
    }

    private EffectiveSelection selection(UUID policyId, Instant at, List<PolicyVersion> active) {
        try {
            var v = publishedSelector.select(policyId, at, active);
            return new EffectiveSelection(v.getId(), v.getVersionNo(), v.getEffectiveTo() == null ? "BASELINE" : "TEMPORARY", "SELECTED");
        } catch (BusinessException ex) {
            if ("EFFECTIVE_VERSION_NOT_FOUND".equals(ex.getMessage())) return new EffectiveSelection(null, null, null, "NO_EFFECTIVE_POLICY");
            if (ex.getMessage() != null && ex.getMessage().startsWith("AMBIGUOUS_EFFECTIVE_VERSION"))
                return new EffectiveSelection(null, null, null, "AMBIGUOUS_POLICY");
            throw ex;
        }
    }

    private Version version(PolicyDefinition d, PolicyVersion v, List<PolicyVersionParameterEntity> rows, Instant at) {
        var typed = rows.stream().map(r -> new ResolvedPolicyParameter(r.getParameterKey(), r.getValueDecimal(),
                r.getValueBoolean(), r.getValueText(), r.getValueUnit())).toList();
        List<ParameterSchema> schema = List.of();
        String schemaStatus = "HISTORICAL_SCHEMA_UNAVAILABLE";
        if (registry.isRegistered(d.getRuleTypeCode())) {
            var rule = registry.require(d.getRuleTypeCode());
            if (rule.schemaVersion() == v.getParameterSchemaVersion()) {
                schema = rule.parameters().values().stream().sorted(Comparator.comparing(PolicyRuleRegistry.ParameterSpec::key))
                        .map(p -> new ParameterSchema(p.key(), p.type(), p.unit(), p.required(), p.minimum(), p.maximum(),
                                p.allowedValues(), p.description())).toList();
                schemaStatus = "MATCHED_REGISTRY_VERSION";
            }
        }
        String state = v.getStatus() != PolicyLifecycleStatus.PUBLISHED ? "NOT_PUBLISHED"
                : v.getEffectiveFrom() == null ? "INVALID_WINDOW" : at.isBefore(v.getEffectiveFrom()) ? "SCHEDULED"
                : v.getEffectiveTo() != null && !at.isBefore(v.getEffectiveTo()) ? "EXPIRED" : "WITHIN_WINDOW";
        return new Version(v.getId(), v.getPolicyId(), v.getVersionNo(), v.getRevision(), v.getStatus(),
                v.getEffectiveTo() == null ? "BASELINE" : "TEMPORARY", state, v.getEffectiveFrom(), v.getEffectiveTo(),
                v.getContentHash(), v.getParameterSchemaVersion(), v.getFormulaCode(), v.getFormulaVersion(),
                v.getApprovedAt(), v.getPublishedAt(), v.getSourceReference() != null, schemaStatus, typed, schema);
    }

    private Pageable paging(int page, int size, Sort sort) {
        if (page < 0 || size < 1 || size > 200 || (long) page * size > 100000) throw invalid();
        return PageRequest.of(page, size, sort);
    }
    private BusinessException invalid() { return new BusinessException("INVALID_QUERY_FILTER", HttpStatus.BAD_REQUEST); }
    private BusinessException forbidden() { return new BusinessException("NOT_AUTHORIZED", HttpStatus.FORBIDDEN); }
    private BusinessException notFound() { return new BusinessException("POLICY_NOT_FOUND", HttpStatus.NOT_FOUND); }
}
