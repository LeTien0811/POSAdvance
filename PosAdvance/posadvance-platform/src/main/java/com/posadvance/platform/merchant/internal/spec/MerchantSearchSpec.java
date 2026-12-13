package com.posadvance.platform.merchant.internal.spec;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Component;

import com.posadvance.platform.merchant.api.dto.MerchantSearchRequest;
import com.posadvance.platform.merchant.internal.entity.Merchant;

import jakarta.persistence.criteria.Predicate;

@Component 
public class MerchantSearchSpec {

    public Specification<Merchant> search(MerchantSearchRequest request) {
        return (root, query, builder) -> {
            List<Predicate> conditions = new ArrayList<>();

            if (request.keyword() != null && !request.keyword().isBlank()) {
                String keyword = request.keyword()
                        .trim()
                        .toLowerCase(Locale.ROOT);

                // Escape LIKE wildcards so keyword is matched literally.
                String escaped = keyword.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
                String pattern = "%" + escaped + "%";

                Predicate displayName = builder.like(
                        builder.lower(root.get("displayName")),
                        pattern, '\\');

                Predicate legalName = builder.like(
                        builder.lower(root.get("legalName")),
                        pattern, '\\');

                Predicate taxCode = builder.like(
                        builder.lower(root.get("taxCode")),
                        pattern, '\\');

                conditions.add(builder.or(displayName, legalName, taxCode));
            }

            if (request.status() != null) {
                conditions.add(builder.equal(
                        root.get("status"),
                        request.status().name()));
            }

            return builder.and(conditions.toArray(Predicate[]::new));
        };
    }
}