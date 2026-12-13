package com.posadvance.platform.inventory.internal.stock.repository;

import com.posadvance.platform.inventory.internal.stock.entity.StoreLotPriority;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface StoreLotPriorityRepository extends JpaRepository<StoreLotPriority, String> {

    List<StoreLotPriority> findByStoreIdAndMerchantProductIdAndIsActiveTrueOrderByPriorityRankAsc(
            String storeId, String merchantProductId);

    Optional<StoreLotPriority> findByStoreIdAndMerchantProductIdAndLotId(
            String storeId, String merchantProductId, String lotId);
}
