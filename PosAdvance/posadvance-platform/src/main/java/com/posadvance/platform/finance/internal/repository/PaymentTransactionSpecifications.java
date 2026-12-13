
package com.posadvance.platform.finance.internal.repository;

import com.posadvance.platform.finance.internal.entity.PaymentTransaction;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.jpa.domain.Specification;

import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

public final class PaymentTransactionSpecifications {

    private PaymentTransactionSpecifications() {}

    public static Specification<PaymentTransaction> search(
            List<String> authorizedStoreIds,
            String status,
            String paymentMethod,
            Timestamp startDate,
            Timestamp endDate,
            String search) {
        return search(authorizedStoreIds,status,paymentMethod,startDate,endDate,search,null,null,null,false);
    }

    public static Specification<PaymentTransaction> search(
            List<String> authorizedStoreIds, String status, String paymentMethod,
            Timestamp startDate, Timestamp endDate, String search, String orderId,
            UUID paymentId, Long payosOrderCode, boolean endExclusive) {

        return (root, query, cb) -> {

            if (authorizedStoreIds == null ||
                    authorizedStoreIds.isEmpty()) {
                return cb.disjunction();
            }

            List<Predicate> predicates = new ArrayList<>();

            // Scope bắt buộc: Store IDs đã được backend kiểm quyền
            predicates.add(
                    root.get("storeId").in(authorizedStoreIds)
            );

            if (status != null && !status.isBlank()) {
                predicates.add(
                        cb.equal(root.get("status"), status.trim())
                );
            }

            if (paymentMethod != null && !paymentMethod.isBlank()) {
                predicates.add(
                        cb.equal(
                                root.get("paymentMethod"),
                                paymentMethod.trim()
                        )
                );
            }

            if (startDate != null) {
                predicates.add(
                        cb.greaterThanOrEqualTo(
                                root.<Timestamp>get("createdAt"),
                                startDate
                        )
                );
            }

            if (endDate != null) {
                predicates.add(endExclusive
                        ? cb.lessThan(root.<Timestamp>get("createdAt"),endDate)
                        : cb.lessThanOrEqualTo(root.<Timestamp>get("createdAt"),endDate));
            }
            if(orderId!=null && !orderId.isBlank()) predicates.add(cb.equal(root.get("orderId"),orderId.trim()));
            if(paymentId!=null) predicates.add(cb.equal(root.get("id"),paymentId));
            if(payosOrderCode!=null) predicates.add(cb.equal(root.get("payosOrderCode"),payosOrderCode));

            if (search != null && !search.isBlank()) {

                String term = search.trim();
                String pattern = "%" + escapeLike(
                        term.toLowerCase(Locale.ROOT)
                ) + "%";

                List<Predicate> matches = new ArrayList<>();

                // Tìm mã Order dạng chuỗi
                matches.add(
                        cb.like(
                                cb.lower(root.get("orderId")),
                                pattern,
                                '\\'
                        )
                );

                // Tìm PayOS order code chính xác nếu là số
                try {
                    long code = Long.parseLong(term);
                    matches.add(
                            cb.equal(root.get("payosOrderCode"), code)
                    );
                } catch (NumberFormatException ignored) {
                    // Không phải mã số PayOS
                }

                // Tìm Payment ID chính xác nếu là UUID
                try {
                    UUID matchedPaymentId = UUID.fromString(term);
                    matches.add(
                            cb.equal(root.get("id"), matchedPaymentId)
                    );
                } catch (IllegalArgumentException ignored) {
                    // Không phải UUID
                }

                predicates.add(
                        cb.or(matches.toArray(new Predicate[0]))
                );
            }

            return cb.and(predicates.toArray(new Predicate[0]));
        };
    }

    private static String escapeLike(String value) {
        return value
                .replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_");
    }
}
