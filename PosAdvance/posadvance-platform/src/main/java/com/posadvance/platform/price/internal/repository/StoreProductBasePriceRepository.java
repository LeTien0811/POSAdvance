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

    List<StoreProductBasePrice> findByMerchantIdAndStoreIdAndMerchantProductIdInAndStatus(
            String merchantId, String storeId, Collection<String> merchantProductIds, String status);

    List<StoreProductBasePrice> findByMerchantIdAndStoreIdInAndMerchantProductIdInAndStatus(
            String merchantId, Collection<String> storeIds, Collection<String> merchantProductIds, String status);

    @Query("SELECT p.merchantProductId FROM StoreProductBasePrice p WHERE p.merchantId = :merchantId AND p.storeId = :storeId AND p.status = 'ACTIVE'")
    List<String> findConfiguredProductIdsByStoreId(@Param("merchantId") String merchantId, @Param("storeId") String storeId);
}
