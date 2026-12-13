package com.posadvance.platform.category.internal.repository;

import com.posadvance.platform.category.internal.entity.MerchantCategoryAssignment;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface MerchantCategoryRepository extends JpaRepository<MerchantCategoryAssignment, String> {
    boolean existsByMerchantIdAndCategoryId(String merchantId, String categoryId);

    List<MerchantCategoryAssignment> findByCategoryIdIn(Collection<String> categoryIds);

    List<MerchantCategoryAssignment> findByCategoryId(String categoryId);

    List<MerchantCategoryAssignment> findByMerchantId(String merchantId);

    List<MerchantCategoryAssignment> findByMerchantIdIn(Collection<String> merchantIds);
}
