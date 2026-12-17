package com.posadvance.platform.product.internal.repository;

import com.posadvance.platform.product.internal.entity.ProductTemplate;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ProductTemplateRepository extends JpaRepository<ProductTemplate, String> {

    /** Chỉ mẫu PUBLISHED; chuỗi rỗng biểu thị không lọc. Không truyền null vào JPQL concat/lower. */
    @Query("""
            SELECT t FROM ProductTemplate t
            WHERE t.status = 'PUBLISHED'
              AND (:categoryId = '' OR t.categoryId = :categoryId)
              AND (:businessActivityCode = '' OR t.businessActivityCode IS NULL
                   OR t.businessActivityCode = :businessActivityCode)
              AND (:keyword = ''
                   OR lower(t.name) LIKE lower(concat('%', :keyword, '%'))
                   OR lower(t.templateCode) LIKE lower(concat('%', :keyword, '%')))
            ORDER BY t.name ASC, t.templateId ASC
            """)
    List<ProductTemplate> searchPublished(@Param("keyword") String keyword,
            @Param("categoryId") String categoryId,
            @Param("businessActivityCode") String businessActivityCode, Pageable pageable);
}
