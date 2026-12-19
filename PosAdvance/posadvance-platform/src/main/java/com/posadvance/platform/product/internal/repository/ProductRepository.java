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

    // --- Dot 3B Commit 2b: mau SYSTEM (initial_product = true) ---

    /** Khoa ghi dong Product trong transaction sua/ngung mau. */
    @org.springframework.data.jpa.repository.Lock(
            jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Product p where p.productId = :productId")
    Optional<Product> findByProductIdForUpdate(@Param("productId") String productId);

    /** Trung template_code khong phan biet hoa/thuong tren mau SYSTEM. */
    @Query("""
            select (count(p) > 0) from Product p
            where p.initialProduct = true
              and lower(p.templateCode) = lower(:templateCode)
            """)
    boolean existsSystemTemplateCodeIgnoreCase(@Param("templateCode") String templateCode);

    /**
     * Danh sach mau SYSTEM loc truoc phan trang, tim literal locate()
     * tren ten/template_code (khong wildcard LIKE). Chi initial_product
     * = true; san pham Merchant khong bao gio lo qua duong System.
     * Cast tham so nullable as string: khong cast, PostgreSQL suy
     * kieu keyword null thanh bytea va position(text, bytea) loi 500.
     */
    @Query(value = """
            select p from Product p
            where p.initialProduct = true
              and (cast(:status as string) is null or p.status = cast(:status as string))
              and (cast(:businessActivityCode as string) is null
                   or p.businessActivityCode = cast(:businessActivityCode as string))
              and (cast(:keyword as string) is null
                   or locate(cast(:keyword as string), lower(p.name)) > 0
                   or locate(cast(:keyword as string), lower(p.templateCode)) > 0)
            order by p.name asc, p.templateCode asc
            """,
            countQuery = """
            select count(p) from Product p
            where p.initialProduct = true
              and (cast(:status as string) is null or p.status = cast(:status as string))
              and (cast(:businessActivityCode as string) is null
                   or p.businessActivityCode = cast(:businessActivityCode as string))
              and (cast(:keyword as string) is null
                   or locate(cast(:keyword as string), lower(p.name)) > 0
                   or locate(cast(:keyword as string), lower(p.templateCode)) > 0)
            """)
    Page<Product> searchSystemTemplates(
            @Param("keyword") String keyword,
            @Param("status") String status,
            @Param("businessActivityCode") String businessActivityCode,
            Pageable pageable);

    /**
     * Tenant-scoped catalog search. Ownership la MerchantProductAssignment,
     * loc trong query truoc count/page; Category qua assignment canonical.
     * Keyword phai duoc caller escape LIKE truoc.
     *
     * <p>Sap xep tuong minh trong SQL theo sortField/sortDirection da
     * qua allowlist o ProductCatalogPolicy: Pageable truyen vao phai
     * khong chua Sort, neu khong Spring Data append ten thuoc tinh
     * Java (p.productId) vao ORDER BY native va PostgreSQL bao cot
     * khong ton tai (UAT ma tran gia 2026-12-20). Map truong -> cot
     * that: productId -> p.product_id, sku -> mpa.sku, barcode ->
     * barcode dong quy doi base cua dung Chuoi, unitCode ->
     * p.base_uom_code, createdAt/updatedAt -> p.created_at/updated_at;
     * tie-break cuoi p.product_id de phan trang on dinh.
     */
    @Query(value = """
            select p.* from product_schema.products p
            join product_schema.merchant_product_assignment mpa
                on mpa.product_id = p.product_id and mpa.merchant_id = :merchantId
            left join product_schema.product_unit_conversions base_c
                on base_c.merchant_id = mpa.merchant_id
               and base_c.product_id = p.product_id and base_c.is_base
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
            order by
              case when cast(:sortField as varchar) = 'name' and cast(:sortDirection as varchar) = 'DESC' then p.name end desc nulls last,
              case when cast(:sortField as varchar) = 'name' and cast(:sortDirection as varchar) <> 'DESC' then p.name end asc nulls last,
              case when cast(:sortField as varchar) = 'sku' and cast(:sortDirection as varchar) = 'DESC' then mpa.sku end desc nulls last,
              case when cast(:sortField as varchar) = 'sku' and cast(:sortDirection as varchar) <> 'DESC' then mpa.sku end asc nulls last,
              case when cast(:sortField as varchar) = 'barcode' and cast(:sortDirection as varchar) = 'DESC' then base_c.barcode end desc nulls last,
              case when cast(:sortField as varchar) = 'barcode' and cast(:sortDirection as varchar) <> 'DESC' then base_c.barcode end asc nulls last,
              case when cast(:sortField as varchar) = 'status' and cast(:sortDirection as varchar) = 'DESC' then p.status end desc nulls last,
              case when cast(:sortField as varchar) = 'status' and cast(:sortDirection as varchar) <> 'DESC' then p.status end asc nulls last,
              case when cast(:sortField as varchar) = 'unitCode' and cast(:sortDirection as varchar) = 'DESC' then p.base_uom_code end desc nulls last,
              case when cast(:sortField as varchar) = 'unitCode' and cast(:sortDirection as varchar) <> 'DESC' then p.base_uom_code end asc nulls last,
              case when cast(:sortField as varchar) = 'createdAt' and cast(:sortDirection as varchar) = 'DESC' then p.created_at end desc nulls last,
              case when cast(:sortField as varchar) = 'createdAt' and cast(:sortDirection as varchar) <> 'DESC' then p.created_at end asc nulls last,
              case when cast(:sortField as varchar) = 'updatedAt' and cast(:sortDirection as varchar) = 'DESC' then p.updated_at end desc nulls last,
              case when cast(:sortField as varchar) = 'updatedAt' and cast(:sortDirection as varchar) <> 'DESC' then p.updated_at end asc nulls last,
              case when cast(:sortField as varchar) = 'productId' and cast(:sortDirection as varchar) = 'DESC' then p.product_id end desc nulls last,
              case when cast(:sortField as varchar) = 'productId' and cast(:sortDirection as varchar) <> 'DESC' then p.product_id end asc nulls last,
              p.product_id asc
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
            @Param("sortField") String sortField,
            @Param("sortDirection") String sortDirection,
            Pageable pageable);
}
