package com.posadvance.platform.product.internal.repository;

import com.posadvance.platform.product.internal.entity.Product;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface ProductRepository extends JpaRepository<Product, String>, JpaSpecificationExecutor<Product> {

    Optional<Product> findByProductId(String productId);

    boolean existsBySkuIgnoreCase(String sku);

    boolean existsByBarcodeIgnoreCase(String barcode);

    @Query("""
            select p from Product p
            where (cast(:status as string) is null or p.status = cast(:status as string))
              and (cast(:keyword as string) is null
                   or lower(p.name) like lower(concat('%', cast(:keyword as string), '%')) escape '\\'
                   or lower(p.sku) like lower(concat('%', cast(:keyword as string), '%')) escape '\\'
                   or lower(p.barcode) like lower(concat('%', cast(:keyword as string), '%')) escape '\\')
            """)
    Page<Product> searchProducts(
            @Param("keyword") String keyword,
            @Param("status") String status,
            Pageable pageable);

    /**
     * Tenant-scoped catalog search (PRD-03, PRD F1/F2). Ownership is the real
     * MerchantProductAssignment link, filtered in the query before count/page;
     * merchantId is never merely echoed into the response. Category filter
     * uses the single current Product-Category assignment (CAT-06).
     * Keyword must already be LIKE-escaped by the caller.
     */
    @Query("""
            select p from Product p
            join MerchantProductAssignment mpa
                on mpa.productId = p.productId and mpa.merchantId = :merchantId
            where (cast(:status as string) is null or p.status = cast(:status as string))
              and (cast(:categoryId as string) is null or exists (
                    select 1 from ProductCategoryAssignment pca
                    where pca.product = p.productId and pca.categoryId = cast(:categoryId as string)))
              and (cast(:keyword as string) is null
                   or lower(p.name) like lower(concat('%', cast(:keyword as string), '%')) escape '\\'
                   or lower(p.sku) like lower(concat('%', cast(:keyword as string), '%')) escape '\\'
                   or lower(p.barcode) like lower(concat('%', cast(:keyword as string), '%')) escape '\\')
            """)
    Page<Product> searchProductsForMerchant(
            @Param("merchantId") String merchantId,
            @Param("categoryId") String categoryId,
            @Param("keyword") String keyword,
            @Param("status") String status,
            Pageable pageable);
}
