package com.posadvance.platform.category.internal.repository;

import com.posadvance.platform.category.api.dto.CategoryResponse;
import com.posadvance.platform.category.api.dto.CategorySummaryView;
import com.posadvance.platform.category.internal.entity.Category;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface CategoryRepository extends JpaRepository<Category, String>,
          JpaSpecificationExecutor<Category> {

     // Commit 1 Category dot 1: ownership doc tu owner_merchant_id, khong
     // con join assignment ownership/adopt. Merchant thay Category SYSTEM
     // dung chung + Category rieng cua dung Merchant do.
     @Query("""
               select c
               from Category c
               where (c.initialCategory = true or c.ownerMerchantId = :merchantId)
                 and (cast(:keyword as string) is null
                      or lower(c.name) like lower(concat('%', cast(:keyword as string), '%')) escape '\\'
                      or lower(c.code) like lower(concat('%', cast(:keyword as string), '%')) escape '\\')
               """)
     Page<Category> searchForMerchant(
               @Param("merchantId") String merchantId,
               @Param("keyword") String keyword,
               Pageable pageable);

     // Danh sách SYSTEM (Commit 3/7, 2b): tìm kiếm literal locate()
     // trên name/code/description, không LIKE %keyword% nên %/_ trong
     // từ khóa không thành wildcard; keyword đã trim + lower ở service.
     // Lọc status trước phân trang; chỉ Category SYSTEM, không bao giờ
     // trả Category riêng của Merchant.
     @Query("""
               select c from Category c
               where c.initialCategory = true
                 and (cast(:status as string) is null or c.status = cast(:status as string))
                 and (cast(:keyword as string) is null
                      or locate(cast(:keyword as string), lower(c.name)) > 0
                      or locate(cast(:keyword as string), lower(c.code)) > 0
                      or locate(cast(:keyword as string),
                                lower(coalesce(c.description, ''))) > 0)
               """)
     Page<Category> searchForSystem(
               @Param("keyword") String keyword,
               @Param("status") String status,
               Pageable pageable);

     Optional<Category> findByCategoryId(String categoryId);

     // Khóa hàng danh mục trong transaction ghi để tuần tự hóa
     // replacement/inactivation với các thao tác ghi danh mục đồng thời.
     // Chỉ đường sửa metadata/ngưng/kích hoạt/replace Category mới dùng
     // FOR UPDATE này (Commit 2a Category đợt 1, mục 3.1).
     @Lock(LockModeType.PESSIMISTIC_WRITE)
     @Query("select c from Category c where c.categoryId = :categoryId")
     Optional<Category> findByCategoryIdForUpdate(@Param("categoryId") String categoryId);

     // Validate chọn Category khi tạo/sửa/adopt Product/Template: khóa
     // FOR SHARE (PESSIMISTIC_READ) để nhiều request gắn cùng một
     // Category SYSTEM dùng chung không xếp hàng FOR UPDATE toàn sàn,
     // nhưng transaction sửa/ngưng Category (FOR UPDATE) không commit
     // chen giữa kiểm tra và ghi assignment (vá TOCTOU).
     @Lock(LockModeType.PESSIMISTIC_READ)
     @Query("select c from Category c where c.categoryId = :categoryId")
     Optional<Category> findByCategoryIdForShare(@Param("categoryId") String categoryId);

     // Một query projection nhẹ cho findSummariesByIds: chỉ cột hiển
     // thị/chọn, lọc scope ngay trong SQL (SYSTEM dùng chung hoặc riêng
     // của đúng Merchant), không hydrate entity, zero N+1. Caller guard
     // rỗng trước khi gọi để không bắn IN ().
     @Query("""
               select new com.posadvance.platform.category.api.dto.CategorySummaryView(
                   c.categoryId, c.code, c.name, c.status, c.initialCategory,
                   c.sortOrder, c.activityCode)
               from Category c
               where c.categoryId in :categoryIds
                 and (c.initialCategory = true or c.ownerMerchantId = :merchantId)
               """)
     List<CategorySummaryView> findSummariesByIdsForMerchant(
               @Param("merchantId") String merchantId,
               @Param("categoryIds") Collection<String> categoryIds);

     // Danh mục chọn được của Merchant (POS/tạo-adopt Product/
     // store-selling): SYSTEM ACTIVE + riêng ACTIVE của đúng Merchant,
     // một query có index đọc V5_137, sắp SYSTEM trước rồi sortOrder/tên.
     // Caller truyền Pageable giới hạn số lượng an toàn.
     @Query("""
               select new com.posadvance.platform.category.api.dto.CategorySummaryView(
                   c.categoryId, c.code, c.name, c.status, c.initialCategory,
                   c.sortOrder, c.activityCode)
               from Category c
               where c.status = 'ACTIVE'
                 and (c.initialCategory = true or c.ownerMerchantId = :merchantId)
               order by c.initialCategory desc, c.sortOrder asc, c.name asc
               """)
     List<CategorySummaryView> findActiveCatalogCategoriesForMerchant(
               @Param("merchantId") String merchantId, Pageable pageable);

     // CAT-01/CAT-02: code unique within SYSTEM, and within one Merchant's
     // owned categories (not globally across tenants).
     boolean existsByCodeIgnoreCaseAndInitialCategoryTrue(String code);

     @Query("""
               select count(c) > 0 from Category c
               where c.ownerMerchantId = :merchantId
                 and lower(c.code) = lower(:code) and c.initialCategory = false
               """)
     boolean existsMerchantCategoryCode(@Param("merchantId") String merchantId,
                                        @Param("code") String code);

     Optional<Category> findByCodeIgnoreCase(String code);

     boolean existsByCodeIgnoreCase(String code);

     List<Category> findByActivityCode(String activityCode);
}
