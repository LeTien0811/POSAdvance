package com.posadvance.platform.inventory.internal.stock.repository;

import com.posadvance.platform.inventory.internal.stock.entity.LotBalance;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface LotBalanceRepository extends JpaRepository<LotBalance, String> {

    Optional<LotBalance> findByLotId(String lotId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT b FROM LotBalance b WHERE b.lotId = :lotId")
    Optional<LotBalance> findByLotIdWithLock(@Param("lotId") String lotId);

    List<LotBalance> findByStoreIdAndMerchantProductId(String storeId, String merchantProductId);

    // 6A-7: tong ton lo theo product de doi soat voi ton tong tai chot ngay.
    @Query("SELECT b.merchantProductId, COALESCE(SUM(b.onHandQty), 0) FROM LotBalance b "
            + "WHERE b.merchantId = :merchantId AND b.storeId = :storeId "
            + "AND b.merchantProductId IN :productIds GROUP BY b.merchantProductId")
    List<Object[]> sumOnHandQtyByProductIds(@Param("merchantId") String merchantId,
            @Param("storeId") String storeId,
            @Param("productIds") java.util.Collection<String> productIds);
}
