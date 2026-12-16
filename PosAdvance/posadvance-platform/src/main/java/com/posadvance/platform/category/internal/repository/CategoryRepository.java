package com.posadvance.platform.category.internal.repository;

import com.posadvance.platform.category.api.dto.CategoryResponse;
import com.posadvance.platform.category.internal.entity.Category;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface CategoryRepository extends JpaRepository<Category, String>,
          JpaSpecificationExecutor<Category> {

     @Query("""
               select c
               from Category c
               left join MerchantCategoryAssignment mca
                   on mca.categoryId = c.categoryId and mca.merchantId = :merchantId
               where (c.initialCategory = true or mca.merchantCategoryAssignmentId is not null)
                 and (cast(:keyword as string) is null
                      or lower(c.name) like lower(concat('%', cast(:keyword as string), '%')) escape '\\'
                      or lower(c.code) like lower(concat('%', cast(:keyword as string), '%')) escape '\\')
               """)
     Page<Category> searchForMerchant(
               @Param("merchantId") String merchantId,
               @Param("keyword") String keyword,
               Pageable pageable);

     @Query("""
               select c from Category c
               where c.initialCategory = true
                 and (cast(:keyword as string) is null
                      or lower(c.name) like lower(concat('%', cast(:keyword as string), '%')) escape '\\'
                      or lower(c.code) like lower(concat('%', cast(:keyword as string), '%')) escape '\\')
               """)
     Page<Category> searchForSystem(
               @Param("keyword") String keyword,
               Pageable pageable);

     Optional<Category> findByCategoryId(String categoryId);

     // Khóa hàng danh mục trong transaction ghi để tuần tự hóa
     // replacement/inactivation với các thao tác ghi danh mục đồng thời.
     @Lock(LockModeType.PESSIMISTIC_WRITE)
     @Query("select c from Category c where c.categoryId = :categoryId")
     Optional<Category> findByCategoryIdForUpdate(@Param("categoryId") String categoryId);

     // CAT-01/CAT-02: code unique within SYSTEM, and within one Merchant's
     // owned categories (not globally across tenants).
     boolean existsByCodeIgnoreCaseAndInitialCategoryTrue(String code);

     @Query("""
               select count(c) > 0 from Category c
               join MerchantCategoryAssignment mca
                   on mca.categoryId = c.categoryId and mca.merchantId = :merchantId
               where lower(c.code) = lower(:code) and c.initialCategory = false
               """)
     boolean existsMerchantCategoryCode(@Param("merchantId") String merchantId,
                                        @Param("code") String code);

     Optional<Category> findByCodeIgnoreCase(String code);

     boolean existsByCodeIgnoreCase(String code);

     List<Category> findByActivityCode(String activityCode);
}
