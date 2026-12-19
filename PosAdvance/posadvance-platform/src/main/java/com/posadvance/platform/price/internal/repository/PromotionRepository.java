package com.posadvance.platform.price.internal.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.posadvance.platform.price.internal.entity.Promotion;
import com.posadvance.platform.price.internal.enums.PromotionScopeType;
import com.posadvance.platform.price.internal.enums.PromotionStatus;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface PromotionRepository extends JpaRepository<Promotion, String> {

    Optional<Promotion> findByIdAndMerchantId(String id, String merchantId);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM Promotion p WHERE p.id = :id AND p.merchantId = :merchantId")
    Optional<Promotion> lockByIdAndMerchantId(@Param("id") String id, @Param("merchantId") String merchantId);

    @Query("SELECT p FROM Promotion p WHERE p.merchantId = :merchantId "
            + "AND p.status = com.posadvance.platform.price.internal.enums.PromotionStatus.PUBLISHED "
            + "AND p.startsAt <= :now AND :now < p.endsAt")
    List<Promotion> findActivePromotions(
            @Param("merchantId") String merchantId,
            @Param("now") LocalDateTime now);

    @Query("SELECT p FROM Promotion p WHERE p.merchantId = :merchantId "
            + "AND p.status = com.posadvance.platform.price.internal.enums.PromotionStatus.PUBLISHED "
            + "AND (:excludeId IS NULL OR p.id != :excludeId) "
            + "AND (p.startsAt < :endsAt AND :startsAt < p.endsAt)")
    List<Promotion> findOverlappingPublished(
            @Param("merchantId") String merchantId,
            @Param("startsAt") LocalDateTime startsAt,
            @Param("endsAt") LocalDateTime endsAt,
            @Param("excludeId") String excludeId);

    @Query("SELECT p FROM Promotion p WHERE p.merchantId = :merchantId "
            + "AND (:status IS NULL OR p.status = :status) "
            + "AND (:scopeType IS NULL OR p.scopeType = :scopeType) "
            + "AND (cast(:keyword as string) IS NULL "
            + "OR LOWER(p.name) LIKE LOWER(CONCAT('%', cast(:keyword as string), '%')))")
    Page<Promotion> search(
            @Param("merchantId") String merchantId,
            @Param("status") PromotionStatus status,
            @Param("scopeType") PromotionScopeType scopeType,
            @Param("keyword") String keyword,
            Pageable pageable);
}
