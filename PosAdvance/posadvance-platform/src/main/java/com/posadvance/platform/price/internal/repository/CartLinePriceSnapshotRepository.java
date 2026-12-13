package com.posadvance.platform.price.internal.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.posadvance.platform.price.internal.entity.CartLinePriceSnapshot;

import java.util.Optional;

public interface CartLinePriceSnapshotRepository extends JpaRepository<CartLinePriceSnapshot,String> {
    Optional<CartLinePriceSnapshot> findByMerchantIdAndStoreIdAndCartIdAndLineId(
        String merchantId, String storeId, String cartId, String lineId);
}
