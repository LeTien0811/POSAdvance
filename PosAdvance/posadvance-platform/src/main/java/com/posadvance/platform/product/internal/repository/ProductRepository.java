package com.posadvance.platform.product.internal.repository;

import com.posadvance.platform.product.internal.entity.Product;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

/**
 * Dot 3B Commit 1: SKU doc tu MerchantProductAssignment, barcode doc
 * tu dong quy doi base (product_unit_conversions.is_base) qua native
 * subquery trong cung module product; khong doc cot cu products.sku/
 * barcode nua.
 */
public interface ProductRepository extends JpaRepository<Product, String>, JpaSpecificationExecutor<Product> {

    Optional<Product> findByProductId(String productId);

    @Query(value = """
            select p.* from product_schema.products p
            left join product_schema.merchant_product_assignment mpa
                on mpa.product_id = p.product_id
            where (cast(:status as varchar) is null or p.status = cast(:status as varchar))
              and (cast(:keyword as varchar) is null
                   or lower(p.name) like lower(concat('%', cast(:keyword as varchar), '%')) escape '\\'
                   or lower(coalesce(mpa.sku, '')) like lower(concat('%', cast(:keyword as varchar), '%')) escape '\\'
                   or exists (select 1 from product_schema.product_unit_conversions c
                              where c.product_id = p.product_id and c.is_base
                                and lower(coalesce(c.barcode, ''))
                                    like lower(concat('%', cast(:keyword as varchar), '%')) escape '\\'))
            """,
            countQuery = """
            select count(*) from product_schema.products p
            left join product_schema.merchant_product_assignment mpa
                on mpa.product_id = p.product_id
            where (cast(:status as varchar) is null or p.status = cast(:status as varchar))
              and (cast(:keyword as varchar) is null
                   or lower(p.name) like lower(concat('%', cast(:keyword as varchar), '%')) escape '\\'
                   or lower(coalesce(mpa.sku, '')) like lower(concat('%', cast(:keyword as varchar), '%')) escape '\\'
                   or exists (select 1 from product_schema.product_unit_conversions c
                              where c.product_id = p.product_id and c.is_base
                                and lower(coalesce(c.barcode, ''))
                                    like lower(concat('%', cast(:keyword as varchar), '%')) escape '\\'))
            """, nativeQuery = true)
    Page<Product> searchProducts(
            @Param("keyword") String keyword,
            @Param("status") String status,
            Pageable pageable);

    /**
     * Tenant-scoped catalog search. Ownership la MerchantProductAssignment,
     * loc trong query truoc count/page; Category qua assignment canonical.
     * Keyword phai duoc caller escape LIKE truoc.
     */
    @Query(value = """
            select p.* from product_schema.products p
            join product_schema.merchant_product_assignment mpa
                on mpa.product_id = p.product_id and mpa.merchant_id = :merchantId
            where p.initial_product = false
              and (cast(:status as varchar) is null or p.status = cast(:status as varchar))
              and (cast(:categoryId as varchar) is null or exists (
                    select 1 from category_schema.merchant_categories_assignment pca
                    where pca.product_id = p.product_id
                      and pca.category_id = cast(:categoryId as varchar)))
              and (cast(:keyword as varchar) is null
                   or lower(p.name) like lower(concat('%', cast(:keyword as varchar), '%')) escape '\\'
                   or lower(coalesce(mpa.sku, '')) like lower(concat('%', cast(:keyword as varchar), '%')) escape '\\'
                   or exists (select 1 from product_schema.product_unit_conversions c
                              where c.product_id = p.product_id and c.is_base
                                and lower(coalesce(c.barcode, ''))
                                    like lower(concat('%', cast(:keyword as varchar), '%')) escape '\\'))
            """,
            countQuery = """
            select count(*) from product_schema.products p
            join product_schema.merchant_product_assignment mpa
                on mpa.product_id = p.product_id and mpa.merchant_id = :merchantId
            where p.initial_product = false
              and (cast(:status as varchar) is null or p.status = cast(:status as varchar))
              and (cast(:categoryId as varchar) is null or exists (
                    select 1 from category_schema.merchant_categories_assignment pca
                    where pca.product_id = p.product_id
                      and pca.category_id = cast(:categoryId as varchar)))
              and (cast(:keyword as varchar) is null
                   or lower(p.name) like lower(concat('%', cast(:keyword as varchar), '%')) escape '\\'
                   or lower(coalesce(mpa.sku, '')) like lower(concat('%', cast(:keyword as varchar), '%')) escape '\\'
                   or exists (select 1 from product_schema.product_unit_conversions c
                              where c.product_id = p.product_id and c.is_base
                                and lower(coalesce(c.barcode, ''))
                                    like lower(concat('%', cast(:keyword as varchar), '%')) escape '\\'))
            """, nativeQuery = true)
    Page<Product> searchProductsForMerchant(
            @Param("merchantId") String merchantId,
            @Param("categoryId") String categoryId,
            @Param("keyword") String keyword,
            @Param("status") String status,
            Pageable pageable);
}
