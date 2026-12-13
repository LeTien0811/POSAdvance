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
}
