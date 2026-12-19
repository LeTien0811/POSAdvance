package com.posadvance.platform.product.internal.repository;

import com.posadvance.platform.product.internal.entity.MerchantProductAssignment;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface MerchantProductAssignmentRepository extends JpaRepository<MerchantProductAssignment, String> {

    boolean existsByMerchantIdAndProductId(String merchantId, String productId);

    Optional<MerchantProductAssignment> findByMerchantIdAndProductId(String merchantId, String productId);

    List<MerchantProductAssignment> findByMerchantId(String merchantId);

    List<MerchantProductAssignment> findByProductIdIn(Collection<String> productIds);

    boolean existsByMerchantIdAndSourceProductId(String merchantId, String sourceProductId);

    /** Tong luot adopt mot mau SYSTEM (chi so tong hop, khong lo Merchant). */
    long countBySourceProductId(String sourceProductId);

    /** Luot adopt con ACTIVE cua mot mau SYSTEM. */
    @Query("""
            select count(a) from MerchantProductAssignment a, Product p
            where a.sourceProductId = :sourceProductId
              and p.productId = a.productId
              and p.initialProduct = false
              and p.status = 'ACTIVE'
            """)
    long countActiveAdoptionsBySourceProductId(
            @Param("sourceProductId") String sourceProductId);

    /** Dem adopt theo lo mau cho trang danh sach, tranh N+1. */
    @Query("""
            select a.sourceProductId, count(a),
                   sum(case when p.status = 'ACTIVE' then 1 else 0 end)
            from MerchantProductAssignment a, Product p
            where a.sourceProductId in :sourceProductIds
              and p.productId = a.productId
              and p.initialProduct = false
            group by a.sourceProductId
            """)
    List<Object[]> countAdoptionsBySourceProductIds(
            @Param("sourceProductIds") Collection<String> sourceProductIds);

    Optional<MerchantProductAssignment> findByMerchantIdAndSourceProductId(
            String merchantId, String sourceProductId);

    /** Trung SKU trong cung Chuoi (khong phan biet hoa/thuong), tru chinh san pham. */
    @Query("""
            select (count(a) > 0) from MerchantProductAssignment a
            where a.merchantId = :merchantId
              and lower(a.sku) = lower(:sku)
              and (cast(:excludeProductId as string) is null or a.productId <> :excludeProductId)
            """)
    boolean existsSkuIgnoreCase(@Param("merchantId") String merchantId,
            @Param("sku") String sku,
            @Param("excludeProductId") String excludeProductId);

    /** Khoa ghi assignment mot san pham (thu tu Product -> Assignment). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from MerchantProductAssignment a where a.merchantId = :merchantId and a.productId = :productId")
    Optional<MerchantProductAssignment> findByMerchantIdAndProductIdForUpdate(
            @Param("merchantId") String merchantId, @Param("productId") String productId);

    /** Khóa ghi assignment trong transaction caller để chốt tracking mode. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from MerchantProductAssignment a where a.merchantId = :merchantId and a.productId in :productIds")
    List<MerchantProductAssignment> lockByMerchantIdAndProductIdIn(
            @Param("merchantId") String merchantId,
            @Param("productIds") Collection<String> productIds);
}
