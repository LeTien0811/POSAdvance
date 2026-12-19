package com.posadvance.platform.price.internal.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.posadvance.platform.price.internal.entity.StoreProductBasePrice;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface StoreProductBasePriceRepository extends JpaRepository<StoreProductBasePrice, String> {

    Optional<StoreProductBasePrice> findByMerchantIdAndStoreIdAndMerchantProductId(String merchantId, String storeId, String merchantProductId);

    Optional<StoreProductBasePrice> findByMerchantIdAndStoreIdAndMerchantProductIdAndStatus(String merchantId, String storeId, String merchantProductId, String status);

    boolean existsByMerchantIdAndStoreIdAndMerchantProductId(String merchantId, String storeId, String merchantProductId);

    Page<StoreProductBasePrice> findByMerchantIdAndStoreId(String merchantId, String storeId, Pageable pageable);

    Page<StoreProductBasePrice> findByMerchantIdAndStoreIdAndStatus(String merchantId, String storeId, String status, Pageable pageable);

    List<StoreProductBasePrice> findByMerchantIdAndStoreIdAndMerchantProductIdIn(
            String merchantId, String storeId, Collection<String> merchantProductIds);

    List<StoreProductBasePrice> findByMerchantIdAndStoreIdAndMerchantProductIdInAndStatus(
            String merchantId, String storeId, Collection<String> merchantProductIds, String status);

    List<StoreProductBasePrice> findByMerchantIdAndStoreIdInAndMerchantProductIdInAndStatus(
            String merchantId, Collection<String> storeIds, Collection<String> merchantProductIds, String status);

    @Query("SELECT DISTINCT COALESCE(p.productId, p.merchantProductId) FROM StoreProductBasePrice p WHERE p.merchantId = :merchantId AND p.storeId = :storeId AND p.status = 'ACTIVE'")
    List<String> findConfiguredProductIdsByStoreId(@Param("merchantId") String merchantId, @Param("storeId") String storeId);

    // Đợt 4 (V5_145): khóa canonical (merchantId, storeId, productId, unitCode).
    @Query("SELECT p FROM StoreProductBasePrice p WHERE p.merchantId = :merchantId AND p.storeId = :storeId "
            + "AND (p.productId = :productId OR (p.productId IS NULL AND p.merchantProductId = :productId)) "
            + "AND p.unitCode = :unitCode")
    Optional<StoreProductBasePrice> findByMerchantIdAndStoreIdAndProductIdAndUnitCode(
            @Param("merchantId") String merchantId,
            @Param("storeId") String storeId,
            @Param("productId") String productId,
            @Param("unitCode") String unitCode);

    @Query("SELECT p FROM StoreProductBasePrice p WHERE p.merchantId = :merchantId AND p.storeId = :storeId "
            + "AND (p.productId = :productId OR (p.productId IS NULL AND p.merchantProductId = :productId)) "
            + "AND p.unitCode = :unitCode AND p.status = :status")
    Optional<StoreProductBasePrice> findByMerchantIdAndStoreIdAndProductIdAndUnitCodeAndStatus(
            @Param("merchantId") String merchantId,
            @Param("storeId") String storeId,
            @Param("productId") String productId,
            @Param("unitCode") String unitCode,
            @Param("status") String status);
    // Đợt 4 Commit 2a (PricingQueryApi): một query lô tầng STORE_BASE
    // cho nhiều Điểm theo khóa canonical; legacy product_id NULL tra
    // qua merchantProductId. Caller guard rỗng, không bắn IN ().
    @Query("SELECT p FROM StoreProductBasePrice p WHERE p.merchantId = :merchantId "
            + "AND p.storeId IN :storeIds AND p.status = 'ACTIVE' "
            + "AND p.unitCode IN :unitCodes "
            + "AND (p.productId IN :productIds "
            + "OR (p.productId IS NULL AND p.merchantProductId IN :productIds))")
    List<StoreProductBasePrice> findActiveByStoreIdsAndProductIdsAndUnitCodes(
            @Param("merchantId") String merchantId,
            @Param("storeIds") Collection<String> storeIds,
            @Param("productIds") Collection<String> productIds,
            @Param("unitCodes") Collection<String> unitCodes);

    /** Biến thể ma trận: mọi đơn vị đã cấu hình của các sản phẩm. */
    @Query("SELECT p FROM StoreProductBasePrice p WHERE p.merchantId = :merchantId "
            + "AND p.storeId IN :storeIds AND p.status = 'ACTIVE' "
            + "AND p.unitCode IS NOT NULL "
            + "AND (p.productId IN :productIds "
            + "OR (p.productId IS NULL AND p.merchantProductId IN :productIds))")
    List<StoreProductBasePrice> findActiveByStoreIdsAndProductIds(
            @Param("merchantId") String merchantId,
            @Param("storeIds") Collection<String> storeIds,
            @Param("productIds") Collection<String> productIds);
}
