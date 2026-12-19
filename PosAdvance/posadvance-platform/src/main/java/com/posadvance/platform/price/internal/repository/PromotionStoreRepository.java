package com.posadvance.platform.price.internal.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import com.posadvance.platform.price.internal.entity.PromotionStore;

import java.util.Collection;
import java.util.List;

@Repository
public interface PromotionStoreRepository extends JpaRepository<PromotionStore, String> {

    List<PromotionStore> findByPromotionId(String promotionId);

    List<PromotionStore> findByPromotionIdIn(Collection<String> promotionIds);

    boolean existsByPromotionIdAndStoreId(String promotionId, String storeId);

    // Engine Multi-UOM theo lô: Điểm áp dụng của mọi chương trình trong một query.
    List<PromotionStore> findByPromotionIdInAndStoreId(
            Collection<String> promotionIds, String storeId);

    void deleteByPromotionId(String promotionId);
}
