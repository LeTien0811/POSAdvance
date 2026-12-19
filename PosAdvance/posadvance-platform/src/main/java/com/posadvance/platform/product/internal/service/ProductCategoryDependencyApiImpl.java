package com.posadvance.platform.product.internal.service;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.product.api.ProductCategoryDependencyApi;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Triển khai phía Product của {@link ProductCategoryDependencyApi}
 * (Commit 2a Category đợt 1). Nguồn canonical duy nhất là assignment
 * Product-Category (dòng product_id trong
 * category_schema.merchant_categories_assignment, index
 * idx_mca_product_category/idx_mca_product_lookup từ V5_137); ownership
 * Product theo product_schema.merchant_product_assignment. Tuyệt đối
 * không đọc/ghi mirror merchant_products.category_id (logic cũ trong
 * MerchantProductCategoryApiImpl đã xóa; cột vật lý chưa DROP vì view
 * catalog_schema.merchant_products SELECT * và caller ngoài repo chưa
 * chứng minh được, báo Owner ở checkpoint Commit 2a).
 *
 * <p>Thứ tự khóa toàn cục: Category (caller, FOR SHARE khi validate
 * chọn, FOR UPDATE khi sửa/ngưng/replace, categoryId tăng dần) -&gt;
 * Product (productId tăng dần) -&gt; dòng assignment. Mọi method ghi
 * tham gia transaction của caller (REQUIRED) nên rollback lẫn tenant
 * hủy toàn bộ, gồm Category đích vừa tạo ở copy-customize.</p>
 */
@Service
@RequiredArgsConstructor
public class ProductCategoryDependencyApiImpl implements ProductCategoryDependencyApi {

    private final JdbcTemplate jdbcTemplate;

    @Override
    @Transactional(readOnly = true)
    public CategoryDependencySummary countActiveCategoryDependencies(String categoryId) {
        requireCategoryId(categoryId);
        // Nhánh (a): Product ACTIVE gắn trực tiếp qua assignment, cộng
        // Product ACTIVE adopt từ initial_product đang gắn Category;
        // COUNT(DISTINCT product_id) khử trùng một Product khớp cả hai.
        Long activeProducts = jdbcTemplate.queryForObject("""
                SELECT COUNT(DISTINCT p.product_id)
                FROM product_schema.products p
                WHERE p.status = 'ACTIVE'
                  AND (EXISTS (SELECT 1
                               FROM category_schema.merchant_categories_assignment a
                               WHERE a.product_id = p.product_id
                                 AND a.category_id = ?)
                       OR EXISTS (SELECT 1
                                  FROM category_schema.merchant_categories_assignment a
                                  JOIN product_schema.merchant_product_assignment mpa
                                    ON mpa.product_id = p.product_id
                                   AND mpa.source_product_id = a.product_id
                                  WHERE a.category_id = ?))
                """, Long.class, categoryId.trim(), categoryId.trim());
        // Dot 3B: mau da hop nhat vao products (initial_product=true)
        // va dem o nhanh (a); nhanh product_templates bo de khong dem trung.
        Long publishedTemplates = 0L;
        return new CategoryDependencySummary(
                activeProducts == null ? 0L : activeProducts,
                publishedTemplates == null ? 0L : publishedTemplates);
    }

    @Override
    @Transactional(readOnly = true)
    public SystemCategoryDependencyPreview previewSystemCategoryDependencies(
            String categoryId) {
        requireCategoryId(categoryId);
        String id = categoryId.trim();
        // Product gắn trực tiếp hoặc qua initial_product, khử trùng
        // theo product_id, tách ACTIVE/không ACTIVE (bucket không
        // ACTIVE khớp tập sẽ chuyển khi thay thế).
        var products = jdbcTemplate.queryForObject("""
                SELECT COUNT(DISTINCT CASE WHEN p.status = 'ACTIVE'
                                           THEN p.product_id END) AS active_count,
                       COUNT(DISTINCT CASE WHEN p.status <> 'ACTIVE'
                                           THEN p.product_id END) AS inactive_count
                FROM product_schema.products p
                WHERE EXISTS (SELECT 1
                              FROM category_schema.merchant_categories_assignment a
                              WHERE a.category_id = ?
                                AND (a.product_id = p.product_id
                                     OR EXISTS (SELECT 1
                                                FROM product_schema.merchant_product_assignment mpa
                                                WHERE mpa.product_id = p.product_id
                                                  AND mpa.source_product_id = a.product_id)))
                """, (rs, rowNum) -> new long[] {
                        rs.getLong("active_count"), rs.getLong("inactive_count") },
                id);
        // Dot 3B: mau nam trong products, preview dem o bucket products.
        var templates = new long[] { 0L, 0L };
        return new SystemCategoryDependencyPreview(
                products[0], products[1], templates[0], templates[1]);
    }

    @Override
    @Transactional
    public SystemCategoryReassignment reassignSystemCategoryDependencies(
            String fromCategoryId, String toCategoryId) {
        requireCategoryId(fromCategoryId);
        requireCategoryId(toCategoryId);
        String from = fromCategoryId.trim();
        String to = toCategoryId.trim();
        if (from.equals(to)) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        // Thứ tự khóa: caller giữ FOR UPDATE Category nguồn/đích
        // (tăng dần) -> Product tăng dần -> dòng assignment -> template.
        // Đường gắn Product/template giữ FOR SHARE Category trước nên
        // phụ thuộc mới không chen giữa đếm và chuyển được.
        List<String> lockedProducts = jdbcTemplate.queryForList("""
                SELECT p.product_id
                FROM product_schema.products p
                WHERE EXISTS (SELECT 1
                              FROM category_schema.merchant_categories_assignment a
                              WHERE a.category_id = ?
                                AND (a.product_id = p.product_id
                                     OR EXISTS (SELECT 1
                                                FROM product_schema.merchant_product_assignment mpa
                                                WHERE mpa.product_id = p.product_id
                                                  AND mpa.source_product_id = a.product_id)))
                ORDER BY p.product_id ASC
                FOR UPDATE OF p
                """, String.class, from);
        jdbcTemplate.queryForList("""
                SELECT a.product_categories_assignment_id
                FROM category_schema.merchant_categories_assignment a
                WHERE a.category_id = ?
                ORDER BY a.product_categories_assignment_id ASC
                FOR UPDATE
                """, String.class, from);
        List<String> lockedTemplates = jdbcTemplate.queryForList("""
                SELECT t.template_id
                FROM product_schema.product_templates t
                WHERE t.category_id = ?
                ORDER BY t.template_id ASC
                FOR UPDATE
                """, String.class, from);
        // Khử trùng: Product/Chuỗi Kinh Doanh đã có dòng ở đích thì xóa
        // dòng nguồn thay vì tạo dòng trùng (unique merchant+category).
        jdbcTemplate.update("""
                DELETE FROM category_schema.merchant_categories_assignment a
                WHERE a.category_id = ?
                  AND ((a.product_id IS NOT NULL AND EXISTS (
                            SELECT 1
                            FROM category_schema.merchant_categories_assignment b
                            WHERE b.category_id = ? AND b.product_id = a.product_id))
                       OR (a.merchant_id IS NOT NULL AND EXISTS (
                            SELECT 1
                            FROM category_schema.merchant_categories_assignment b
                            WHERE b.category_id = ? AND b.merchant_id = a.merchant_id)))
                """, from, to, to);
        jdbcTemplate.update("""
                UPDATE category_schema.merchant_categories_assignment
                SET category_id = ?, updated_at = LOCALTIMESTAMP
                WHERE category_id = ?
                """, to, from);
        int movedTemplates = jdbcTemplate.update("""
                UPDATE product_schema.product_templates
                SET category_id = ?, updated_at = LOCALTIMESTAMP
                WHERE category_id = ?
                """, to, from);
        if (movedTemplates != lockedTemplates.size()) {
            throw new BusinessException(
                    "CATEGORY_REPLACEMENT_INCOMPLETE", HttpStatus.CONFLICT);
        }
        return new SystemCategoryReassignment(lockedProducts.size(), movedTemplates);
    }

    @Override
    @Transactional(readOnly = true)
    public Map<String, Long> countProductsByCategoryIdsForMerchant(
            String merchantId, Collection<String> categoryIds) {
        List<String> ids = normalizeIds(categoryIds);
        if (ids.isEmpty() || isNullOrBlank(merchantId)) {
            // Guard rỗng: không bắn SQL IN (), không đếm xuyên tenant.
            return Map.of();
        }
        // Một query GROUP BY cho cả trang Category (zero N+1), chỉ
        // Product ACTIVE của đúng Merchant qua ownership assignment.
        List<Object> params = new ArrayList<>();
        params.add(merchantId.trim());
        params.addAll(ids);
        Map<String, Long> counts = new LinkedHashMap<>();
        jdbcTemplate.query("""
                SELECT a.category_id, COUNT(DISTINCT p.product_id) AS product_count
                FROM category_schema.merchant_categories_assignment a
                JOIN product_schema.merchant_product_assignment mpa
                  ON mpa.product_id = a.product_id AND mpa.merchant_id = ?
                JOIN product_schema.products p
                  ON p.product_id = a.product_id AND p.status = 'ACTIVE'
                WHERE a.category_id IN (%s)
                GROUP BY a.category_id
                """.formatted(placeholders(ids.size())),
                rs -> {
                    counts.put(rs.getString("category_id"), rs.getLong("product_count"));
                },
                params.toArray());
        return counts;
    }

    @Override
    @Transactional(readOnly = true)
    public MerchantCategoryProductCounts countMerchantProductsByCategory(
            String merchantId, String categoryId) {
        requireMerchantAndCategory(merchantId, categoryId);
        // inactiveCount là bucket không-ACTIVE (INACTIVE theo vòng đời
        // hiện tại) để totalCount khớp đúng tập replace sẽ chuyển.
        return jdbcTemplate.queryForObject("""
                SELECT COUNT(DISTINCT CASE WHEN p.status = 'ACTIVE'
                                           THEN p.product_id END) AS active_count,
                       COUNT(DISTINCT CASE WHEN p.status <> 'ACTIVE'
                                           THEN p.product_id END) AS inactive_count
                FROM category_schema.merchant_categories_assignment a
                JOIN product_schema.merchant_product_assignment mpa
                  ON mpa.product_id = a.product_id AND mpa.merchant_id = ?
                JOIN product_schema.products p ON p.product_id = a.product_id
                WHERE a.category_id = ?
                """,
                (rs, rowNum) -> new MerchantCategoryProductCounts(
                        rs.getLong("active_count"), rs.getLong("inactive_count")),
                merchantId.trim(), categoryId.trim());
    }

    @Override
    @Transactional
    public int reassignSelectedProducts(String merchantId, String fromCategoryId,
                                        String toCategoryId,
                                        Collection<String> selectedProductIds) {
        List<String> productIds = normalizeIds(selectedProductIds);
        if (productIds.isEmpty()) {
            // Phương án C cho phép không chọn sản phẩm nào: tạo bản sao,
            // không chuyển gì, không lỗi.
            return 0;
        }
        requireMerchantAndCategory(merchantId, fromCategoryId);
        requireCategoryId(toCategoryId);
        if (fromCategoryId.trim().equals(toCategoryId.trim())) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        // Khóa Product tăng dần trước, xác minh 100% thuộc Merchant;
        // thiếu một productId là lẫn tenant/không tồn tại, rollback hết
        // và không lộ Product của Merchant khác (404 như không thấy).
        List<String> locked = lockMerchantProducts(merchantId.trim(), productIds);
        if (locked.size() != productIds.size()) {
            throw new BusinessException("PRODUCT_NOT_FOUND", HttpStatus.NOT_FOUND);
        }
        // Rồi khóa dòng assignment nguồn tăng dần và xác minh 100% đang
        // gắn Category nguồn trước khi cập nhật bất kỳ dòng nào.
        List<Object> params = new ArrayList<>();
        params.add(fromCategoryId.trim());
        params.addAll(productIds);
        List<String> assigned = jdbcTemplate.queryForList("""
                SELECT a.product_id
                FROM category_schema.merchant_categories_assignment a
                WHERE a.category_id = ? AND a.product_id IN (%s)
                ORDER BY a.product_id ASC
                FOR UPDATE
                """.formatted(placeholders(productIds.size())),
                String.class, params.toArray());
        if (assigned.size() != productIds.size()) {
            throw new BusinessException("PRODUCT_NOT_FOUND", HttpStatus.NOT_FOUND);
        }
        List<Object> updateParams = new ArrayList<>();
        updateParams.add(toCategoryId.trim());
        updateParams.add(fromCategoryId.trim());
        updateParams.addAll(productIds);
        int updated = jdbcTemplate.update("""
                UPDATE category_schema.merchant_categories_assignment
                SET category_id = ?, updated_at = LOCALTIMESTAMP
                WHERE category_id = ? AND product_id IN (%s)
                """.formatted(placeholders(productIds.size())),
                updateParams.toArray());
        if (updated != productIds.size()) {
            throw new BusinessException("PRODUCT_CATEGORY_REASSIGN_CONFLICT",
                    HttpStatus.CONFLICT);
        }
        return productIds.size();
    }

    @Override
    @Transactional
    public int reassignAllMerchantProducts(String merchantId, String fromCategoryId,
                                           String toCategoryId) {
        requireMerchantAndCategory(merchantId, fromCategoryId);
        requireCategoryId(toCategoryId);
        if (fromCategoryId.trim().equals(toCategoryId.trim())) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        // Khóa toàn bộ Product của Merchant đang gắn nguồn (ACTIVE +
        // INACTIVE) theo productId tăng dần. Caller đang giữ FOR UPDATE
        // Category nguồn/đích nên Product mới không gán vào nguồn xen
        // giữa được (đường gán khóa FOR SHARE Category trước).
        List<String> locked = jdbcTemplate.queryForList("""
                SELECT p.product_id
                FROM product_schema.products p
                JOIN product_schema.merchant_product_assignment mpa
                  ON mpa.product_id = p.product_id AND mpa.merchant_id = ?
                WHERE EXISTS (SELECT 1
                              FROM category_schema.merchant_categories_assignment a
                              WHERE a.product_id = p.product_id
                                AND a.category_id = ?)
                ORDER BY p.product_id ASC
                FOR UPDATE OF p
                """, String.class, merchantId.trim(), fromCategoryId.trim());
        if (locked.isEmpty()) {
            return 0;
        }
        jdbcTemplate.update("""
                UPDATE category_schema.merchant_categories_assignment a
                SET category_id = ?, updated_at = LOCALTIMESTAMP
                WHERE a.category_id = ?
                  AND EXISTS (SELECT 1
                              FROM product_schema.merchant_product_assignment mpa
                              WHERE mpa.product_id = a.product_id
                                AND mpa.merchant_id = ?)
                """, toCategoryId.trim(), fromCategoryId.trim(), merchantId.trim());
        // movedProductCount đếm Product duy nhất, không đếm dòng
        // assignment trùng lịch sử nếu có.
        return locked.size();
    }

    private List<String> lockMerchantProducts(String merchantId, List<String> productIds) {
        List<Object> params = new ArrayList<>();
        params.add(merchantId);
        params.addAll(productIds);
        return jdbcTemplate.queryForList("""
                SELECT p.product_id
                FROM product_schema.products p
                JOIN product_schema.merchant_product_assignment mpa
                  ON mpa.product_id = p.product_id AND mpa.merchant_id = ?
                WHERE p.product_id IN (%s)
                ORDER BY p.product_id ASC
                FOR UPDATE OF p
                """.formatted(placeholders(productIds.size())),
                String.class, params.toArray());
    }

    private List<String> normalizeIds(Collection<String> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        return ids.stream()
                .filter(id -> id != null && !id.isBlank())
                .map(String::trim)
                .distinct()
                .sorted()
                .toList();
    }

    private String placeholders(int size) {
        return String.join(", ", java.util.Collections.nCopies(size, "?"));
    }

    private void requireMerchantAndCategory(String merchantId, String categoryId) {
        if (isNullOrBlank(merchantId)) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        requireCategoryId(categoryId);
    }

    private void requireCategoryId(String categoryId) {
        if (isNullOrBlank(categoryId)) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
    }

    private boolean isNullOrBlank(String value) {
        return value == null || value.isBlank();
    }
}
