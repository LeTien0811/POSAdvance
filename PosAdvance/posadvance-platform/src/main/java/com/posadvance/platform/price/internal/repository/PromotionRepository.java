package com.posadvance.platform.price.internal.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.posadvance.platform.price.internal.entity.Promotion;
import com.posadvance.platform.price.internal.enums.PromotionScopeType;
import com.posadvance.platform.price.internal.enums.PromotionStatus;

import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Subquery;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

@Repository
public interface PromotionRepository extends JpaRepository<Promotion, String>,
        JpaSpecificationExecutor<Promotion> {

    Optional<Promotion> findByIdAndMerchantId(String id, String merchantId);

    /**
     * Claim ngân sách nguyên tử có điều kiện (Đợt 5 Commit 2a): chỉ
     * cộng budgetClaimedAmount khi tổng không vượt budgetAmount
     * (budgetAmount null = không giới hạn). Trả 0 khi hết suất/race
     * suất cuối để caller trả 409 PROMOTION_QUOTA_EXCEEDED, không
     * bao giờ chốt vượt ngân sách. Caller đã khóa hàng Promotion và
     * kiểm tra PUBLISHED/[startsAt, endsAt) trong cùng transaction.
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE Promotion p SET p.budgetClaimedAmount = "
            + "COALESCE(p.budgetClaimedAmount, 0) + :amount, "
            + "p.version = p.version + 1 "
            + "WHERE p.id = :id AND p.merchantId = :merchantId "
            + "AND (p.budgetAmount IS NULL "
            + "OR COALESCE(p.budgetClaimedAmount, 0) + :amount <= p.budgetAmount)")
    int claimBudget(@Param("id") String id, @Param("merchantId") String merchantId,
                    @Param("amount") java.math.BigDecimal amount);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM Promotion p WHERE p.id = :id AND p.merchantId = :merchantId")
    Optional<Promotion> lockByIdAndMerchantId(@Param("id") String id, @Param("merchantId") String merchantId);

    @Query("SELECT p FROM Promotion p WHERE p.merchantId = :merchantId "
            + "AND p.status = com.posadvance.platform.price.internal.enums.PromotionStatus.PUBLISHED "
            + "AND p.startsAt <= :now AND :now < p.endsAt")
    List<Promotion> findActivePromotions(
            @Param("merchantId") String merchantId,
            @Param("now") Instant now);

    @Query("SELECT p FROM Promotion p WHERE p.merchantId = :merchantId "
            + "AND p.status = com.posadvance.platform.price.internal.enums.PromotionStatus.PUBLISHED "
            + "AND (:excludeId IS NULL OR p.id != :excludeId) "
            + "AND (p.startsAt < :endsAt AND :startsAt < p.endsAt)")
    List<Promotion> findOverlappingPublished(
            @Param("merchantId") String merchantId,
            @Param("startsAt") Instant startsAt,
            @Param("endsAt") Instant endsAt,
            @Param("excludeId") String excludeId);

    /**
     * Danh sách theo WorkingContext (Đợt 5 Commit 2b): tìm literal
     * bằng locate() (ký tự %/_ trong keyword không thành wildcard),
     * lọc status/scope/khoảng thời gian chồng lấn nửa mở và Điểm áp
     * dụng trước phân trang. appliesToStoreId khác null nghĩa là
     * chương trình áp cho Điểm đó: phạm vi Chuỗi Kinh Doanh hoặc
     * phạm vi Điểm chứa Điểm này (khuôn đọc của Điểm Kinh Doanh và
     * bộ lọc Điểm của Chuỗi).
     *
     * <p>Specification thay cho JPQL {@code (:param IS NULL OR ...)}:
     * tham số Instant null trong mẫu đó không suy được kiểu trên
     * PostgreSQL (could not determine data type of parameter, UAT
     * 2026-12-20 mở trang khuyến mãi 500). Filter null thì bỏ hẳn
     * mệnh đề, không bind tham số null nào.
     */
    default Page<Promotion> search(
            String merchantId,
            PromotionStatus status,
            PromotionScopeType scopeType,
            String keyword,
            String appliesToStoreId,
            Instant fromTime,
            Instant toTime,
            Pageable pageable) {
        Specification<Promotion> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(root.get("merchantId"), merchantId));
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            if (scopeType != null) {
                predicates.add(cb.equal(root.get("scopeType"), scopeType));
            }
            if (keyword != null) {
                predicates.add(cb.greaterThan(
                        cb.function("locate", Integer.class,
                                cb.lower(cb.literal(keyword)),
                                cb.lower(root.<String>get("name"))),
                        0));
            }
            if (fromTime != null) {
                predicates.add(cb.greaterThan(root.<Instant>get("endsAt"), fromTime));
            }
            if (toTime != null) {
                predicates.add(cb.lessThan(root.<Instant>get("startsAt"), toTime));
            }
            if (appliesToStoreId != null) {
                Subquery<String> storeSubquery = query.subquery(String.class);
                var promotionStore = storeSubquery.from(
                        com.posadvance.platform.price.internal.entity.PromotionStore.class);
                storeSubquery.select(promotionStore.get("id"))
                        .where(cb.equal(promotionStore.get("promotionId"), root.get("id")),
                                cb.equal(promotionStore.get("storeId"), appliesToStoreId));
                predicates.add(cb.or(
                        cb.equal(root.get("scopeType"), PromotionScopeType.MERCHANT),
                        cb.exists(storeSubquery)));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
        return findAll(spec, pageable);
    }
}
