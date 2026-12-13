package com.posadvance.platform.policy.internal.webs;

import com.posadvance.platform.policy.api.PolicyQueryApi;
import com.posadvance.platform.policy.api.dto.*;
import com.posadvance.platform.policy.api.dto.PolicyCatalogModels.*;
import com.posadvance.platform.policy.api.enums.*;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import java.time.Instant;
import java.util.*;

/** Read-only management views. Every Java API entrypoint checks backend authorization. */
@RestController
@RequestMapping("/api/v1/policies")
@RequiredArgsConstructor
public class PolicyQueryController {
    private final PolicyQueryApi queries;

    @GetMapping("/catalog")
    public ResponseEntity<Page<Definition>> search(
            @RequestParam(required = false) String policyCode, @RequestParam(required = false) String ruleTypeCode,
            @RequestParam(required = false) String domainTag, @RequestParam(required = false) String policyFamily,
            @RequestParam(required = false) PolicyOwnerScope ownerScope, @RequestParam(required = false) UUID ownerId,
            @RequestParam(required = false) PolicyKind policyKind, @RequestParam(required = false) PolicyLifecycleStatus lifecycleStatus,
            @RequestParam(required = false) Instant effectiveAt, @RequestParam(required = false) String formulaCode,
            @RequestParam(required = false) PolicyTargetScope assignmentTargetScope, @RequestParam(required = false) UUID storeId,
            @RequestParam(required = false) Boolean onlyOverrides, @RequestParam(required = false) String overrideType,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "createdAt") String sort, @RequestParam(defaultValue = "DESC") String direction) {
        return noStore(queries.searchPolicyDefinitions(new Search(policyCode, ruleTypeCode, domainTag, policyFamily,
                ownerScope, ownerId, policyKind, lifecycleStatus, effectiveAt, formulaCode, assignmentTargetScope,
                storeId, onlyOverrides, overrideType, page, size, sort, direction)));
    }

    @GetMapping("/{policyId}/catalog-detail")
    public ResponseEntity<Detail> detail(@PathVariable UUID policyId, @RequestParam UUID versionId,
            @RequestParam(required = false) Instant at) {
        return noStore(queries.getPolicyDetail(policyId, versionId, at));
    }

    @GetMapping("/{policyId}/version-history")
    public ResponseEntity<Page<Version>> history(@PathVariable UUID policyId,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) Instant at) {
        return noStore(queries.getPolicyHistory(policyId, page, size, at));
    }

    @GetMapping("/effective-context")
    public ResponseEntity<PolicyResolutionResponse> effective(@RequestParam Set<String> ruleTypeCodes,
            @RequestParam(required = false) UUID storeId, @RequestParam Instant effectiveAt,
            @RequestParam(required = false) String currency, @RequestParam(required = false) String unit) {
        return noStore(queries.getEffectivePolicies(new EffectiveQuery(ruleTypeCodes, storeId, effectiveAt, currency, unit)));
    }

    @GetMapping("/context-lineage")
    public ResponseEntity<Lineage> lineage(@RequestParam Set<String> ruleTypeCodes,
            @RequestParam(required = false) UUID storeId, @RequestParam Instant effectiveAt,
            @RequestParam(required = false) String currency, @RequestParam(required = false) String unit) {
        return noStore(queries.getPolicyLineage(new EffectiveQuery(ruleTypeCodes, storeId, effectiveAt, currency, unit)));
    }

    @GetMapping("/{policyId}/audit-trail")
    public ResponseEntity<Page<PolicyAuditEntryResponse>> audit(@PathVariable UUID policyId,
            @RequestParam(required = false) UUID versionId, @RequestParam(required = false) UUID assignmentId,
            @RequestParam(required = false) UUID actorId, @RequestParam(required = false) String action,
            @RequestParam(required = false) Instant fromTime, @RequestParam(required = false) Instant toTime,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return noStore(queries.getPolicyAuditTrail(new PolicyAuditTrailQuery(policyId, versionId, assignmentId,
                actorId, action, fromTime, toTime, page, size)));
    }

    @GetMapping("/{policyId}/versions/{versionId}/provenance")
    public ResponseEntity<PolicyVersionProvenanceResponse> provenance(@PathVariable UUID policyId, @PathVariable UUID versionId) {
        return noStore(queries.getPolicyProvenance(policyId, versionId));
    }

    private <T> ResponseEntity<T> noStore(T value) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(value);
    }
}
