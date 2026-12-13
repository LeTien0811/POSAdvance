package com.posadvance.platform.policy.internal.trace;

import com.posadvance.platform.policy.api.dto.PolicyAuditTrailQuery;
import com.posadvance.platform.policy.internal.persistence.entity.PolicyAuditEvent;
import jakarta.persistence.EntityManager;
import jakarta.persistence.criteria.*;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.*;
import org.springframework.stereotype.Repository;
import java.util.*;

/** Read-only criteria queries, without exposing bulk update/delete Specification APIs on the history repository. */
@Repository
@RequiredArgsConstructor
public class PolicyAuditTrailQueries {
    private final EntityManager entityManager;

    public Page<PolicyAuditEvent> find(PolicyAuditTrailQuery filter) {
        var page = PageRequest.of(filter.page(), filter.size(), Sort.by(Sort.Order.desc("occurredAt"), Sort.Order.desc("id")));
        var cb = entityManager.getCriteriaBuilder();
        var query = cb.createQuery(PolicyAuditEvent.class);
        var root = query.from(PolicyAuditEvent.class);
        query.where(predicates(filter, root, cb)).orderBy(cb.desc(root.get("occurredAt")), cb.desc(root.get("id")));
        var content = entityManager.createQuery(query).setFirstResult(Math.toIntExact(page.getOffset()))
                .setMaxResults(page.getPageSize()).getResultList();
        var count = cb.createQuery(Long.class);
        var countRoot = count.from(PolicyAuditEvent.class);
        count.select(cb.count(countRoot)).where(predicates(filter, countRoot, cb));
        return new PageImpl<>(content, page, entityManager.createQuery(count).getSingleResult());
    }

    private Predicate[] predicates(PolicyAuditTrailQuery f, Root<PolicyAuditEvent> root, CriteriaBuilder cb) {
        List<Predicate> predicates = new ArrayList<>();
        predicates.add(cb.equal(root.get("policyId"), f.policyId()));
        if (f.versionId() != null) predicates.add(cb.equal(root.get("versionId"), f.versionId()));
        if (f.assignmentId() != null) predicates.add(cb.equal(root.get("assignmentId"), f.assignmentId()));
        if (f.actorId() != null) predicates.add(cb.equal(root.get("actorId"), f.actorId()));
        if (f.action() != null) predicates.add(cb.equal(root.get("eventType"), f.action()));
        if (f.fromTime() != null) predicates.add(cb.greaterThanOrEqualTo(root.get("occurredAt"), f.fromTime()));
        if (f.toTime() != null) predicates.add(cb.lessThan(root.get("occurredAt"), f.toTime()));
        return predicates.toArray(Predicate[]::new);
    }
}
