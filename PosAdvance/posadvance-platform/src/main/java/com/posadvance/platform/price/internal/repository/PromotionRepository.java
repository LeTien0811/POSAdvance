package com.posadvance.platform.price.internal.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.posadvance.platform.price.internal.entity.Promotion;
import com.posadvance.platform.price.internal.enums.PromotionScopeType;
import com.posadvance.platform.price.internal.enums.PromotionStatus;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

@Repository
public interface PromotionRepository extends JpaRepository<Promotion, String> {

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
     */
    @Query("SELECT p FROM Promotion p WHERE p.merchantId = :merchantId "
            + "AND (:status IS NULL OR p.status = :status) "
            + "AND (:scopeType IS NULL OR p.scopeType = :scopeType) "
            + "AND (cast(:keyword as string) IS NULL "
            + "OR locate(lower(cast(:keyword as string)), lower(p.name)) > 0) "
            + "AND (:fromTime IS NULL OR p.endsAt > :fromTime) "
            + "AND (:toTime IS NULL OR p.startsAt < :toTime) "
            + "AND (:appliesToStoreId IS NULL "
            + "OR p.scopeType = com.posadvance.platform.price.internal.enums.PromotionScopeType.MERCHANT "
            + "OR EXISTS (SELECT ps.id FROM PromotionStore ps "
            + "WHERE ps.promotionId = p.id AND ps.storeId = :appliesToStoreId))")
    Page<Promotion> search(
            @Param("merchantId") String merchantId,
            @Param("status") PromotionStatus status,
            @Param("scopeType") PromotionScopeType scopeType,
            @Param("keyword") String keyword,
            @Param("appliesToStoreId") String appliesToStoreId,
            @Param("fromTime") Instant fromTime,
            @Param("toTime") Instant toTime,
            Pageable pageable);
}
