package com.posadvance.platform.membership.internal.spec;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Component;

import com.posadvance.platform.membership.internal.entity.MemberMerchantAssignment;

import jakarta.persistence.criteria.Predicate;

@Component
public class MerchantMembershipAsssignmentSpec {

    public Specification<MemberMerchantAssignment> fullSearch(String merchantId, String membershipId,
            String keyword, String membershipType, String workingStatus) {
        return (root, query, builder) -> {
            if (merchantId == null || merchantId.isBlank()) {
                return builder.disjunction();
            }

            List<Predicate> predicates = new ArrayList<>();
            predicates.add(builder.equal(root.get("merchantId"), merchantId));
            if (membershipId != null && !membershipId.isBlank()) {
                predicates.add(builder.equal(root.get("id"), membershipId.trim()));
            }
            if (membershipType != null && !membershipType.isBlank()) {
                predicates.add(builder.equal(root.get("membershipType"), membershipType.trim()));
            }
            if (workingStatus != null && !workingStatus.isBlank()) {
                predicates.add(builder.equal(root.get("workingStatus"), workingStatus.trim()));
            }
            if (keyword != null && !keyword.isBlank()) {
                String pattern = "%" + keyword.trim().toLowerCase(Locale.ROOT) + "%";
                predicates.add(builder.or(
                        builder.like(builder.lower(root.get("id")), pattern),
                        builder.like(builder.lower(root.get("membershipType")), pattern),
                        builder.like(builder.lower(root.get("workingStatus")), pattern)));
            }
            return builder.and(predicates.toArray(Predicate[]::new));
        };
    }
}
