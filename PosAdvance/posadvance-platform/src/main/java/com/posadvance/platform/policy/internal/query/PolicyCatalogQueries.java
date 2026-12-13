package com.posadvance.platform.policy.internal.query;

import com.posadvance.platform.policy.api.dto.PolicyCatalogModels.Search;
import com.posadvance.platform.policy.api.enums.*;
import com.posadvance.platform.policy.internal.persistence.entity.*;
import jakarta.persistence.EntityManager;
import jakarta.persistence.criteria.*;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.*;
import org.springframework.stereotype.Repository;
import java.time.Instant;
import java.util.*;

/** SELECT-only, scoped before content AND count. No collection joins in paginated queries. */
@Repository
@RequiredArgsConstructor
public class PolicyCatalogQueries {
    private final EntityManager entityManager;

    public Page<PolicyDefinition> search(UUID merchantId, Search filter, Set<String> domainCodes, Pageable page) {
        var cb = entityManager.getCriteriaBuilder();
        var query = cb.createQuery(PolicyDefinition.class);
        var root = query.from(PolicyDefinition.class);
        query.where(predicates(merchantId, filter, domainCodes, query, root, cb));
        query.orderBy(page.getSort().stream().map(o -> o.isAscending()
                ? cb.asc(root.get(o.getProperty())) : cb.desc(root.get(o.getProperty()))).toList());
        var rows = entityManager.createQuery(query).setFirstResult(Math.toIntExact(page.getOffset()))
                .setMaxResults(page.getPageSize()).getResultList();
        var count = cb.createQuery(Long.class);
        var countRoot = count.from(PolicyDefinition.class);
        count.select(cb.count(countRoot)).where(predicates(merchantId, filter, domainCodes, count, countRoot, cb));
        return new PageImpl<>(rows, page, entityManager.createQuery(count).getSingleResult());
    }

    private Predicate[] predicates(UUID merchant, Search f, Set<String> codes, AbstractQuery<?> query,
            Root<PolicyDefinition> root, CriteriaBuilder cb) {
        List<Predicate> p = new ArrayList<>();
        p.add(cb.equal(root.get("ownerScope"), PolicyOwnerScope.MERCHANT));
        p.add(cb.equal(root.get("ownerId"), merchant));
        if (f.policyCode() != null) p.add(cb.equal(root.get("policyCode"), f.policyCode()));
        if (f.ruleTypeCode() != null) p.add(cb.equal(root.get("ruleTypeCode"), f.ruleTypeCode()));
        if (codes != null) p.add(codes.isEmpty() ? cb.disjunction() : root.get("ruleTypeCode").in(codes));
        if (f.policyKind() != null) p.add(cb.equal(root.get("policyKind"), f.policyKind()));
        if (f.lifecycleStatus() != null || f.formulaCode() != null || f.effectiveAt() != null) {
            var sq = query.subquery(UUID.class);
            var v = sq.from(PolicyVersion.class);
            List<Predicate> vp = new ArrayList<>();
            vp.add(cb.equal(v.get("policyId"), root.get("id")));
            if (f.lifecycleStatus() != null) vp.add(cb.equal(v.get("status"), f.lifecycleStatus()));
            if (f.formulaCode() != null) vp.add(cb.equal(v.get("formulaCode"), f.formulaCode()));
            if (f.effectiveAt() != null) {
                vp.add(cb.equal(v.get("status"), PolicyLifecycleStatus.PUBLISHED));
                window(v, f.effectiveAt(), cb, vp, false);
            }
            sq.select(v.get("id")).where(vp.toArray(Predicate[]::new));
            p.add(cb.exists(sq));
        }
        boolean storeSpecific = Boolean.TRUE.equals(f.onlyOverrides()) || f.overrideType() != null;
        if (f.assignmentTargetScope() != null || f.storeId() != null || storeSpecific) {
            var sq = query.subquery(UUID.class);
            var a = sq.from(PolicyAssignment.class);
            List<Predicate> ap = new ArrayList<>();
            ap.add(cb.equal(a.get("policyId"), root.get("id")));
            ap.add(cb.equal(a.get("merchantId"), merchant));
            ap.add(cb.isNull(a.get("revokedAt")));
            if (storeSpecific) ap.add(cb.equal(a.get("targetScope"), PolicyTargetScope.STORE));
            else if (f.assignmentTargetScope() != null) ap.add(cb.equal(a.get("targetScope"), f.assignmentTargetScope()));
            if (f.storeId() != null) {
                Predicate exactStore = cb.and(cb.equal(a.get("targetScope"), PolicyTargetScope.STORE),
                        cb.equal(a.get("targetStoreId"), f.storeId()));
                ap.add(storeSpecific || f.assignmentTargetScope() == PolicyTargetScope.STORE ? exactStore
                        : cb.or(cb.equal(a.get("targetScope"), PolicyTargetScope.MERCHANT), exactStore));
            }
            if (f.effectiveAt() != null) {
                ap.add(cb.equal(a.get("status"), PolicyAssignmentStatus.ENABLED));
                window(a, f.effectiveAt(), cb, ap, true);
            }
            sq.select(a.get("id")).where(ap.toArray(Predicate[]::new));
            p.add(cb.exists(sq));
        }
        return p.toArray(Predicate[]::new);
    }

    private void window(Root<?> root, Instant at, CriteriaBuilder cb, List<Predicate> p, boolean openStart) {
        Predicate start = cb.lessThanOrEqualTo(root.<Instant>get("effectiveFrom"), at);
        p.add(openStart ? cb.or(cb.isNull(root.get("effectiveFrom")), start) : start);
        p.add(cb.or(cb.isNull(root.get("effectiveTo")), cb.greaterThan(root.<Instant>get("effectiveTo"), at)));
    }

    public List<PolicyVersion> activeVersions(Collection<UUID> ids, Instant at) {
        if (ids.isEmpty()) return List.of();
        return entityManager.createQuery("select v from PolicyVersion v where v.policyId in :ids "
                + "and v.status = :status and v.effectiveFrom <= :at and (v.effectiveTo is null or v.effectiveTo > :at)",
                PolicyVersion.class).setParameter("ids", ids).setParameter("status", PolicyLifecycleStatus.PUBLISHED)
                .setParameter("at", at).getResultList();
    }

    public Page<PolicyVersion> history(UUID policyId, Pageable page) {
        var rows = entityManager.createQuery("select v from PolicyVersion v where v.policyId = :id order by v.versionNo desc, v.id desc",
                PolicyVersion.class).setParameter("id", policyId).setFirstResult(Math.toIntExact(page.getOffset()))
                .setMaxResults(page.getPageSize()).getResultList();
        var total = entityManager.createQuery("select count(v) from PolicyVersion v where v.policyId = :id", Long.class)
                .setParameter("id", policyId).getSingleResult();
        return new PageImpl<>(rows, page, total);
    }
}
