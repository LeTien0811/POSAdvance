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

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * Repository lịch giá (Đợt 4 Commit 2a): khóa canonical
 * {@code (merchantId, storeId nullable, productId, unitCode)}, khoảng
 * nửa mở {@code [startsAt, endsAt)} trên cột TIMESTAMPTZ
 * ({@code starts_at_tz/ends_at_tz}, entity {@code startsAt/endsAt}
 * kiểu Instant). Dòng legacy chưa backfill tz
 * ({@code starts_at_tz IS NULL}, dữ liệu bẩn gate V5_145/V5_146) vẫn
 * khớp qua cột cũ {@code starts_at/ends_at} với {@code atLocal} là
 * giờ tường Asia/Ho_Chi_Minh của cùng thời điểm; dòng legacy
 * {@code product_id IS NULL} tra qua {@code merchantProductId}.
 * Mọi query lô guard rỗng ở caller, không bắn {@code IN ()}.
 */
@Repository
public interface ScheduledProductPricingRepository extends JpaRepository<ScheduledProductPricing, String> {

    String ACTIVE = "s.status = com.posadvance.platform.price.internal.enums.PricingStatus.ACTIVE ";
    String CANONICAL_PRODUCT = "AND (s.productId IN :productIds "
            + "OR (s.productId IS NULL AND s.merchantProductId IN :productIds)) ";
    String HALF_OPEN = "AND ((s.startsAt IS NOT NULL AND s.startsAt <= :atTime AND :atTime < s.endsAt) "
            + "OR (s.startsAt IS NULL AND s.startsAtLegacy <= :atLocal AND :atLocal < s.endsAtLegacy))";

    // --- PricingQueryApi: một query lô cho mỗi tầng lịch ---

    @Query("SELECT s FROM ScheduledProductPricing s WHERE s.merchantId = :merchantId "
            + "AND s.storeId IN :storeIds AND " + ACTIVE
            + "AND s.unitCode IN :unitCodes " + CANONICAL_PRODUCT + HALF_OPEN)
    List<ScheduledProductPricing> findActiveStoreScheduled(
            @Param("merchantId") String merchantId,
            @Param("storeIds") Collection<String> storeIds,
            @Param("productIds") Collection<String> productIds,
            @Param("unitCodes") Collection<String> unitCodes,
            @Param("atTime") Instant atTime,
            @Param("atLocal") LocalDateTime atLocal);

    /** Biến thể ma trận: mọi đơn vị đã cấu hình của các sản phẩm. */
    @Query("SELECT s FROM ScheduledProductPricing s WHERE s.merchantId = :merchantId "
            + "AND s.storeId IN :storeIds AND " + ACTIVE
            + "AND s.unitCode IS NOT NULL " + CANONICAL_PRODUCT + HALF_OPEN)
    List<ScheduledProductPricing> findActiveStoreScheduledAllUnits(
            @Param("merchantId") String merchantId,
            @Param("storeIds") Collection<String> storeIds,
            @Param("productIds") Collection<String> productIds,
            @Param("atTime") Instant atTime,
            @Param("atLocal") LocalDateTime atLocal);

    @Query("SELECT s FROM ScheduledProductPricing s WHERE s.merchantId = :merchantId "
            + "AND s.storeId IS NULL AND " + ACTIVE
            + "AND s.unitCode IN :unitCodes " + CANONICAL_PRODUCT + HALF_OPEN)
    List<ScheduledProductPricing> findActiveMerchantScheduled(
            @Param("merchantId") String merchantId,
            @Param("productIds") Collection<String> productIds,
            @Param("unitCodes") Collection<String> unitCodes,
            @Param("atTime") Instant atTime,
            @Param("atLocal") LocalDateTime atLocal);

    /** Biến thể ma trận: mọi đơn vị đã cấu hình của các sản phẩm. */
    @Query("SELECT s FROM ScheduledProductPricing s WHERE s.merchantId = :merchantId "
            + "AND s.storeId IS NULL AND " + ACTIVE
            + "AND s.unitCode IS NOT NULL " + CANONICAL_PRODUCT + HALF_OPEN)
    List<ScheduledProductPricing> findActiveMerchantScheduledAllUnits(
            @Param("merchantId") String merchantId,
            @Param("productIds") Collection<String> productIds,
            @Param("atTime") Instant atTime,
            @Param("atLocal") LocalDateTime atLocal);

    // --- Tra đơn lẻ theo khóa canonical (caller cũ) ---

    @Query("SELECT s FROM ScheduledProductPricing s WHERE s.merchantId = :merchantId AND s.storeId = :storeId "
            + "AND (s.productId = :productId OR (s.productId IS NULL AND s.merchantProductId = :productId)) "
            + "AND s.unitCode = :unitCode AND " + ACTIVE
            + "AND ((s.startsAt IS NOT NULL AND s.startsAt <= :atTime AND :atTime < s.endsAt) "
            + "OR (s.startsAt IS NULL AND s.startsAtLegacy <= :atLocal AND :atLocal < s.endsAtLegacy))")
    Optional<ScheduledProductPricing> findActiveForStore(
            @Param("merchantId") String merchantId,
            @Param("storeId") String storeId,
            @Param("productId") String productId,
            @Param("unitCode") String unitCode,
            @Param("atTime") Instant atTime,
            @Param("atLocal") LocalDateTime atLocal);

    @Query("SELECT s FROM ScheduledProductPricing s WHERE s.merchantId = :merchantId AND s.storeId IS NULL "
            + "AND (s.productId = :productId OR (s.productId IS NULL AND s.merchantProductId = :productId)) "
            + "AND s.unitCode = :unitCode AND " + ACTIVE
            + "AND ((s.startsAt IS NOT NULL AND s.startsAt <= :atTime AND :atTime < s.endsAt) "
            + "OR (s.startsAt IS NULL AND s.startsAtLegacy <= :atLocal AND :atLocal < s.endsAtLegacy))")
    Optional<ScheduledProductPricing> findActiveForMerchant(
            @Param("merchantId") String merchantId,
            @Param("productId") String productId,
            @Param("unitCode") String unitCode,
            @Param("atTime") Instant atTime,
            @Param("atLocal") LocalDateTime atLocal);

    /**
     * Lịch ACTIVE chồng khoảng nửa mở cùng scope/đơn vị: lịch liền kề
     * {@code [T1,T2)} và {@code [T2,T3)} không chồng nhau. So trên
     * cột tz; dòng legacy thiếu tz so trên cột cũ giờ
     * Asia/Ho_Chi_Minh ({@code startsLocal/endsLocal} cùng mốc).
     */
    @Query("SELECT s FROM ScheduledProductPricing s WHERE s.merchantId = :merchantId "
            + "AND ((:storeId IS NULL AND s.storeId IS NULL) OR (:storeId IS NOT NULL AND s.storeId = :storeId)) "
            + "AND (s.productId = :productId OR (s.productId IS NULL AND s.merchantProductId = :productId)) "
            + "AND s.unitCode = :unitCode AND " + ACTIVE
            + "AND (:excludeId IS NULL OR s.id != :excludeId) "
            + "AND ((s.startsAt IS NOT NULL AND s.startsAt < :endsAt AND :startsAt < s.endsAt) "
            + "OR (s.startsAt IS NULL AND s.startsAtLegacy < :endsLocal AND :startsLocal < s.endsAtLegacy))")
    List<ScheduledProductPricing> findOverlappingActive(
            @Param("merchantId") String merchantId,
            @Param("storeId") String storeId,
            @Param("productId") String productId,
            @Param("unitCode") String unitCode,
            @Param("startsAt") Instant startsAt,
            @Param("endsAt") Instant endsAt,
            @Param("startsLocal") LocalDateTime startsLocal,
            @Param("endsLocal") LocalDateTime endsLocal,
            @Param("excludeId") String excludeId);

    @Query("SELECT s FROM ScheduledProductPricing s WHERE s.merchantId = :merchantId "
            + "AND (:storeId IS NULL OR s.storeId = :storeId) "
            + "AND (:merchantProductId IS NULL OR s.merchantProductId = :merchantProductId "
            + "OR s.productId = :merchantProductId) "
            + "AND (:pricingMode IS NULL OR s.pricingMode = :pricingMode) "
            + "AND (:status IS NULL OR s.status = :status)")
    Page<ScheduledProductPricing> search(
            @Param("merchantId") String merchantId,
            @Param("storeId") String storeId,
            @Param("merchantProductId") String merchantProductId,
            @Param("pricingMode") PricingMode pricingMode,
            @Param("status") PricingStatus status,
            Pageable pageable);

    @Query("SELECT DISTINCT COALESCE(s.productId, s.merchantProductId) FROM ScheduledProductPricing s "
            + "WHERE s.merchantId = :merchantId AND s.storeId IS NULL AND " + ACTIVE
            + "AND ((s.startsAt IS NOT NULL AND s.startsAt <= :atTime AND :atTime < s.endsAt) "
            + "OR (s.startsAt IS NULL AND s.startsAtLegacy <= :atLocal AND :atLocal < s.endsAtLegacy))")
    List<String> findActiveProductIdsForMerchant(
            @Param("merchantId") String merchantId,
            @Param("atTime") Instant atTime,
            @Param("atLocal") LocalDateTime atLocal);

    @Query("SELECT DISTINCT COALESCE(s.productId, s.merchantProductId) FROM ScheduledProductPricing s "
            + "WHERE s.merchantId = :merchantId AND s.storeId = :storeId AND " + ACTIVE
            + "AND ((s.startsAt IS NOT NULL AND s.startsAt <= :atTime AND :atTime < s.endsAt) "
            + "OR (s.startsAt IS NULL AND s.startsAtLegacy <= :atLocal AND :atLocal < s.endsAtLegacy))")
    List<String> findActiveProductIdsForStore(
            @Param("merchantId") String merchantId,
            @Param("storeId") String storeId,
            @Param("atTime") Instant atTime,
            @Param("atLocal") LocalDateTime atLocal);

    // --- Commit 2b: lịch sắp tới + trạng thái SCHEDULED theo lô ---

    /**
     * Lịch DRAFT/ACTIVE chưa kết thúc của các cặp trên trang (một
     * query lô): caller chọn lịch gần nhất theo (storeId, productId,
     * unitCode), gồm cả tầng Chuỗi (storeId null) và tầng Điểm yêu
     * cầu. Dòng legacy thiếu tz so trên cột cũ giờ Asia/Ho_Chi_Minh.
     */
    @Query("SELECT s FROM ScheduledProductPricing s WHERE s.merchantId = :merchantId "
            + "AND (s.storeId IS NULL OR s.storeId = :storeId) "
            + "AND s.status IN (com.posadvance.platform.price.internal.enums.PricingStatus.DRAFT, "
            + "com.posadvance.platform.price.internal.enums.PricingStatus.ACTIVE) "
            + "AND s.unitCode IN :unitCodes " + CANONICAL_PRODUCT
            + "AND ((s.endsAt IS NOT NULL AND s.endsAt > :atTime) "
            + "OR (s.endsAt IS NULL AND s.endsAtLegacy > :atLocal)) "
            + "ORDER BY s.startsAt ASC NULLS LAST, s.startsAtLegacy ASC")
    List<ScheduledProductPricing> findUpcomingByProductIdsAndUnitCodes(
            @Param("merchantId") String merchantId,
            @Param("storeId") String storeId,
            @Param("productIds") Collection<String> productIds,
            @Param("unitCodes") Collection<String> unitCodes,
            @Param("atTime") Instant atTime,
            @Param("atLocal") LocalDateTime atLocal);
}
