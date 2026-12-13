package com.posadvance.platform.price.internal.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import com.posadvance.platform.price.internal.entity.PromotionItem;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface PromotionItemRepository extends JpaRepository<PromotionItem, String> {

    List<PromotionItem> findByPromotionId(String promotionId);

    List<PromotionItem> findByPromotionIdIn(Collection<String> promotionIds);

    Optional<PromotionItem> findByPromotionIdAndMerchantProductId(String promotionId, String merchantProductId);

    boolean existsByMerchantProductId(String merchantProductId);

    void deleteByPromotionId(String promotionId);
}
