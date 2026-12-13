package com.posadvance.platform.membership.internal.spec;

import java.util.ArrayList;
import java.util.List;
import jakarta.persistence.criteria.Predicate;

import org.springframework.data.jpa.domain.Specification;

import com.posadvance.platform.membership.internal.entity.StaffInvitation;

@org.springframework.stereotype.Component
public class InvitationSpec {
    public Specification<StaffInvitation> search(String merchantId, String normalizedType, String normalizedKeyword, com.posadvance.platform.membership.internal.enums.InvitationStatus status, String pattern) {
        return (invitation, query, cb) -> {
            List<Predicate> filters = new ArrayList<>(); // Create a list filters

            filters.add(cb.equal(invitation.get("merchantId"), merchantId)); // so sanh voi merchant id

            if (!normalizedType.isEmpty()) {
                filters.add(cb.equal(invitation.get("membershipType"), normalizedType)); // voi type
            }
            if (status != null) {
                filters.add(cb.equal(invitation.get("status"), status)); // voi trang thai
            }
            if (!normalizedKeyword.isEmpty()) { // neu search khogn rong
                filters.add(cb.or(
                        cb.like(cb.lower(invitation.get("firstName")), pattern, '!'),
                        cb.like(cb.lower(invitation.get("lastName")), pattern, '!'),
                        cb.like(cb.lower(invitation.get("email")), pattern, '!'),
                        cb.like(invitation.get("phone"), pattern, '!')));
            }
            return cb.and(filters.toArray(Predicate[]::new));
        };
    }
}
