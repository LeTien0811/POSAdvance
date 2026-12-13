package com.posadvance.platform.price.internal.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.posadvance.platform.price.internal.entity.ProductPriceHistory;
import com.posadvance.platform.price.internal.enums.PriceChangeType;
import com.posadvance.platform.price.internal.enums.PriceScope;

import java.time.LocalDateTime;

@Repository
public interface ProductPriceHistoryRepository extends JpaRepository<ProductPriceHistory, String> {

    @Query("SELECT h FROM ProductPriceHistory h WHERE (:merchantId IS NULL OR h.merchantId = :merchantId) "
            + "AND (:storeId IS NULL OR h.storeId = :storeId) "
            + "AND (:merchantProductId IS NULL OR h.merchantProductId = :merchantProductId) "
            + "AND (:productId IS NULL OR h.productId = :productId) "
            + "AND (:priceScope IS NULL OR h.priceScope = :priceScope) "
            + "AND (:changeType IS NULL OR h.changeType = :changeType) "
            + "AND (cast(:fromDate as timestamp) IS NULL OR h.createdAt >= :fromDate) "
            + "AND (cast(:toDate as timestamp) IS NULL OR h.createdAt <= :toDate)")
    Page<ProductPriceHistory> searchHistory(
            @Param("merchantId") String merchantId,
            @Param("storeId") String storeId,
            @Param("merchantProductId") String merchantProductId,
            @Param("productId") String productId,
            @Param("priceScope") PriceScope priceScope,
            @Param("changeType") PriceChangeType changeType,
            @Param("fromDate") LocalDateTime fromDate,
            @Param("toDate") LocalDateTime toDate,
            Pageable pageable);
}
