package com.posadvance.platform.price.internal.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.posadvance.platform.price.internal.entity.ScheduledProductPricing;
import com.posadvance.platform.price.internal.enums.PricingMode;
import com.posadvance.platform.price.internal.enums.PricingStatus;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface ScheduledProductPricingRepository extends JpaRepository<ScheduledProductPricing, String> {

    @Query("SELECT s FROM ScheduledProductPricing s WHERE s.merchantId = :merchantId AND s.storeId = :storeId "
            + "AND s.merchantProductId = :merchantProductId AND s.unitCode = :unitCode "
            + "AND s.status = com.posadvance.platform.price.internal.enums.PricingStatus.ACTIVE "
            + "AND s.startsAt <= :now AND :now < s.endsAt")
    Optional<ScheduledProductPricing> findActiveForStore(
            @Param("merchantId") String merchantId,
            @Param("storeId") String storeId,
            @Param("merchantProductId") String merchantProductId,
            @Param("unitCode") String unitCode,
            @Param("now") LocalDateTime now);

    @Query("SELECT s FROM ScheduledProductPricing s WHERE s.merchantId = :merchantId AND s.storeId = :storeId "
            + "AND s.merchantProductId IN :merchantProductIds AND s.status = com.posadvance.platform.price.internal.enums.PricingStatus.ACTIVE "
            + "AND s.startsAt <= :now AND :now < s.endsAt")
    List<ScheduledProductPricing> findActiveForStoreBatch(
            @Param("merchantId") String merchantId,
            @Param("storeId") String storeId,
            @Param("merchantProductIds") Collection<String> merchantProductIds,
            @Param("now") LocalDateTime now);

    @Query("SELECT s FROM ScheduledProductPricing s WHERE s.merchantId = :merchantId AND s.storeId IN :storeIds "
            + "AND s.merchantProductId IN :merchantProductIds AND s.status = com.posadvance.platform.price.internal.enums.PricingStatus.ACTIVE "
            + "AND s.startsAt <= :now AND :now < s.endsAt")
    List<ScheduledProductPricing> findActiveForStoresBatch(
            @Param("merchantId") String merchantId,
            @Param("storeIds") Collection<String> storeIds,
            @Param("merchantProductIds") Collection<String> merchantProductIds,
            @Param("now") LocalDateTime now);

    @Query("SELECT s FROM ScheduledProductPricing s WHERE s.merchantId = :merchantId AND s.storeId IS NULL "
            + "AND s.merchantProductId = :merchantProductId AND s.unitCode = :unitCode "
            + "AND s.status = com.posadvance.platform.price.internal.enums.PricingStatus.ACTIVE "
            + "AND s.startsAt <= :now AND :now < s.endsAt")
    Optional<ScheduledProductPricing> findActiveForMerchant(
            @Param("merchantId") String merchantId,
            @Param("merchantProductId") String merchantProductId,
            @Param("unitCode") String unitCode,
            @Param("now") LocalDateTime now);

    @Query("SELECT s FROM ScheduledProductPricing s WHERE s.merchantId = :merchantId AND s.storeId IS NULL "
            + "AND s.merchantProductId IN :merchantProductIds AND s.status = com.posadvance.platform.price.internal.enums.PricingStatus.ACTIVE "
            + "AND s.startsAt <= :now AND :now < s.endsAt")
    List<ScheduledProductPricing> findActiveForMerchantBatch(
            @Param("merchantId") String merchantId,
            @Param("merchantProductIds") Collection<String> merchantProductIds,
            @Param("now") LocalDateTime now);

    @Query("SELECT s FROM ScheduledProductPricing s WHERE s.merchantId = :merchantId "
            + "AND ((:storeId IS NULL AND s.storeId IS NULL) OR (:storeId IS NOT NULL AND s.storeId = :storeId)) "
            + "AND s.merchantProductId = :merchantProductId AND s.unitCode = :unitCode "
            + "AND s.status = com.posadvance.platform.price.internal.enums.PricingStatus.ACTIVE "
            + "AND (:excludeId IS NULL OR s.id != :excludeId) "
            + "AND (s.startsAt < :endsAt AND :startsAt < s.endsAt)")
    List<ScheduledProductPricing> findOverlappingActive(
            @Param("merchantId") String merchantId,
            @Param("storeId") String storeId,
            @Param("merchantProductId") String merchantProductId,
            @Param("unitCode") String unitCode,
            @Param("startsAt") LocalDateTime startsAt,
            @Param("endsAt") LocalDateTime endsAt,
            @Param("excludeId") String excludeId);

    @Query("SELECT s FROM ScheduledProductPricing s WHERE s.merchantId = :merchantId "
            + "AND (:storeId IS NULL OR s.storeId = :storeId) "
            + "AND (:merchantProductId IS NULL OR s.merchantProductId = :merchantProductId) "
            + "AND (:pricingMode IS NULL OR s.pricingMode = :pricingMode) "
            + "AND (:status IS NULL OR s.status = :status)")
    Page<ScheduledProductPricing> search(
            @Param("merchantId") String merchantId,
            @Param("storeId") String storeId,
            @Param("merchantProductId") String merchantProductId,
            @Param("pricingMode") PricingMode pricingMode,
            @Param("status") PricingStatus status,
            Pageable pageable);

    @Query("SELECT DISTINCT s.merchantProductId FROM ScheduledProductPricing s WHERE s.merchantId = :merchantId "
            + "AND s.status = com.posadvance.platform.price.internal.enums.PricingStatus.ACTIVE "
            + "AND s.startsAt <= :now AND :now < s.endsAt")
    List<String> findActiveProductIdsForMerchant(@Param("merchantId") String merchantId, @Param("now") LocalDateTime now);

    @Query("SELECT DISTINCT s.merchantProductId FROM ScheduledProductPricing s WHERE s.merchantId = :merchantId AND s.storeId = :storeId "
            + "AND s.status = com.posadvance.platform.price.internal.enums.PricingStatus.ACTIVE "
            + "AND s.startsAt <= :now AND :now < s.endsAt")
    List<String> findActiveProductIdsForStore(@Param("merchantId") String merchantId, @Param("storeId") String storeId, @Param("now") LocalDateTime now);
}
