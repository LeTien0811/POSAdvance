package com.posadvance.platform.price.internal.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.posadvance.platform.price.internal.entity.MerchantProductBasePrice;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface MerchantProductBasePriceRepository extends JpaRepository<MerchantProductBasePrice, String> {

    Optional<MerchantProductBasePrice> findByMerchantIdAndMerchantProductId(String merchantId, String merchantProductId);

    Optional<MerchantProductBasePrice> findByMerchantIdAndMerchantProductIdAndStatus(String merchantId, String merchantProductId, String status);

    boolean existsByMerchantIdAndMerchantProductId(String merchantId, String merchantProductId);

    Page<MerchantProductBasePrice> findByMerchantId(String merchantId, Pageable pageable);

    Page<MerchantProductBasePrice> findByMerchantIdAndStatus(String merchantId, String status, Pageable pageable);

    List<MerchantProductBasePrice> findByMerchantIdAndMerchantProductIdInAndStatus(
            String merchantId, Collection<String> merchantProductIds, String status);

    List<MerchantProductBasePrice> findByMerchantIdAndMerchantProductIdIn(
            String merchantId, Collection<String> merchantProductIds);

    @Query("SELECT DISTINCT COALESCE(p.productId, p.merchantProductId) FROM MerchantProductBasePrice p WHERE p.merchantId = :merchantId AND p.status = 'ACTIVE'")
    List<String> findConfiguredProductIdsByMerchantId(@Param("merchantId") String merchantId);

    // Đợt 4 (V5_145): khóa canonical (merchantId, productId, unitCode).
    // Dòng legacy chưa ánh xạ product_id vẫn tra được qua merchantProductId
    // khi unitCode khớp; Commit 2a chuyển hẳn caller đọc sang khóa mới.
    @Query("SELECT p FROM MerchantProductBasePrice p WHERE p.merchantId = :merchantId "
            + "AND (p.productId = :productId OR (p.productId IS NULL AND p.merchantProductId = :productId)) "
            + "AND p.unitCode = :unitCode")
    Optional<MerchantProductBasePrice> findByMerchantIdAndProductIdAndUnitCode(
            @Param("merchantId") String merchantId,
            @Param("productId") String productId,
            @Param("unitCode") String unitCode);

    @Query("SELECT p FROM MerchantProductBasePrice p WHERE p.merchantId = :merchantId "
            + "AND (p.productId = :productId OR (p.productId IS NULL AND p.merchantProductId = :productId)) "
            + "AND p.unitCode = :unitCode AND p.status = :status")
    Optional<MerchantProductBasePrice> findByMerchantIdAndProductIdAndUnitCodeAndStatus(
            @Param("merchantId") String merchantId,
            @Param("productId") String productId,
            @Param("unitCode") String unitCode,
            @Param("status") String status);
    // Đợt 4 Commit 2a (PricingQueryApi): một query lô tầng MERCHANT_BASE
    // theo khóa canonical (productId, unitCode); dòng legacy product_id
    // NULL tra qua merchantProductId, không nhân đôi (impl ưu tiên
    // canonical). Caller guard rỗng, không bắn IN ().
    @Query("SELECT p FROM MerchantProductBasePrice p WHERE p.merchantId = :merchantId "
            + "AND p.status = 'ACTIVE' AND p.unitCode IN :unitCodes "
            + "AND (p.productId IN :productIds "
            + "OR (p.productId IS NULL AND p.merchantProductId IN :productIds))")
    List<MerchantProductBasePrice> findActiveByProductIdsAndUnitCodes(
            @Param("merchantId") String merchantId,
            @Param("productIds") Collection<String> productIds,
            @Param("unitCodes") Collection<String> unitCodes);

    /** Biến thể ma trận: mọi đơn vị đã cấu hình của các sản phẩm. */
    @Query("SELECT p FROM MerchantProductBasePrice p WHERE p.merchantId = :merchantId "
            + "AND p.status = 'ACTIVE' AND p.unitCode IS NOT NULL "
            + "AND (p.productId IN :productIds "
            + "OR (p.productId IS NULL AND p.merchantProductId IN :productIds))")
    List<MerchantProductBasePrice> findActiveByProductIds(
            @Param("merchantId") String merchantId,
            @Param("productIds") Collection<String> productIds);
}
