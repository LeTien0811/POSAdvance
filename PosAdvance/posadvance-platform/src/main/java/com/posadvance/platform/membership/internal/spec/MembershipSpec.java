package com.posadvance.platform.membership.internal.spec;

import java.util.ArrayList;
import java.util.List;

import jakarta.persistence.criteria.Predicate;

import org.springframework.data.jpa.domain.Specification;

import com.posadvance.platform.membership.internal.entity.MemberStoreAssignments;
import com.posadvance.platform.membership.internal.entity.Membership;

import lombok.NoArgsConstructor;

@NoArgsConstructor
public final class MembershipSpec {

    public Specification<Membership> search(
            String merchantId,
            String membershipType,
            String pattern,
            List<String> matchingStoreIds) {
        return (member, query, cb) -> {
            if (merchantId == null || merchantId.isBlank()) {
                return cb.disjunction(); // return 0
            }

            var filter = new ArrayList<Predicate>();
            filter.add(cb.equal(member.get("merchantId"), merchantId)); // check merchant Id.

            if (membershipType != null) {
                filter.add(cb.equal(member.get("merchantId"), merchantId)); // check merchant Id.
            }

            if (pattern != null) {
                Predicate keywordMatches = cb.or(
                        cb.like(member.get("firstName"), pattern),
                        cb.like(member.get("lastName"), pattern),
                        cb.like(member.get("email"), pattern),
                        cb.like(member.get("phone"), pattern),
                        cb.like(member.get("status"), pattern));

                if (!matchingStoreIds.isEmpty()) {
                    var subquery = query.subquery(Integer.class);
                    var assignment = subquery.from(MemberStoreAssignments.class); // tao truy van qua assignment

                    // tim assignment giua member va store.
                    subquery.select(cb.literal(1)).where(
                            cb.equal(
                                    assignment.get("membershipId"),
                                    member.get("membershipId")),
                            assignment.get("storeId").in(matchingStoreIds));

                    keywordMatches = cb.or(keywordMatches, cb.exists(subquery));
                }

                filter.add(keywordMatches);
            }
            return cb.and(filter.toArray(Predicate[]::new));
        };
    }
}