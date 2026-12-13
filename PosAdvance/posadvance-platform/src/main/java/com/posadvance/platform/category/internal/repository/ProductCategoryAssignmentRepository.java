package com.posadvance.platform.category.internal.repository;

import com.posadvance.platform.category.internal.entity.ProductCategoryAssignment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

public interface ProductCategoryAssignmentRepository extends JpaRepository<ProductCategoryAssignment, String> {

    List<ProductCategoryAssignment> findByCategoryIdIn(Collection<String> categoryIds);

    List<ProductCategoryAssignment> findByCategoryId(String categoryId);

    @Query("select p from ProductCategoryAssignment p where p.product = :productId")
    List<ProductCategoryAssignment> findByProductId(@Param("productId") String productId);

    List<ProductCategoryAssignment> findByProductIn(Collection<String> productIds);

    @Query("select (count(p) > 0) from ProductCategoryAssignment p where p.product = :productId")
    boolean existsByProductId(@Param("productId") String productId);
}
