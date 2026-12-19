package com.posadvance.platform.product.internal.service;

import com.posadvance.platform.category.api.ProductCategoryAssignmentQueryApi;
import com.posadvance.platform.product.api.dto.ProductTemplateDto;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Doc tuong thich danh sach mau cho GET /api/v1/product-templates
 * (Dot 3B Commit 5, DEC-PROD-01). Nguon duy nhat la mot bang
 * products: mau SYSTEM la initial_product = true, ACTIVE; Category
 * qua ProductCategoryAssignment canonical (API module Category,
 * khong query cheo schema). Khong con doc bang product_templates
 * cu (giu lai toi commit don sau UAT, khong drop o Dot 3B) va
 * khong con duong ghi adopt o day: nhan mau di qua
 * POST /api/v1/products/adopt (CustomerProductService).
 *
 * Anh xa DTO cu: templateId = product_id cua mau thang,
 * status = ACTIVE (trang thai mot bang, thay PUBLISHED cua bang
 * cu), defaultTaxProfileCode = null (mau mot bang khai
 * vat_classification_code, khong con tax profile rieng).
 */
@Service
@RequiredArgsConstructor
public class ProductTemplateService {
    private final JdbcTemplate jdbcTemplate;
    private final ProductCategoryAssignmentQueryApi categoryAssignments;

    @Transactional(readOnly = true)
    public List<ProductTemplateDto> listPublished(String keyword, String categoryId,
            String businessActivityCode, int page, int size) {
        int safeSize = Math.max(1, Math.min(size, 100));
        int safePage = Math.max(0, page);
        String kw = keyword == null || keyword.isBlank()
                ? null : keyword.trim().toLowerCase(Locale.ROOT);
        String activity = businessActivityCode == null
                || businessActivityCode.isBlank()
                ? null : businessActivityCode.trim().toUpperCase(Locale.ROOT);
        String category = categoryId == null || categoryId.isBlank()
                ? null : categoryId.trim();

        // Loc Category truoc phan trang qua API module Category:
        // lay product_id thuoc Category roi loc IN trong SQL chinh.
        List<String> categoryProductIds = null;
        if (category != null) {
            categoryProductIds = categoryAssignments.getByCategoryId(category)
                    .stream().map(a -> a.productId()).distinct().toList();
            if (categoryProductIds.isEmpty()) {
                return List.of();
            }
        }

        StringBuilder sql = new StringBuilder("""
                SELECT p.product_id, p.template_code, p.name, p.image_url,
                       p.status, p.business_activity_code
                FROM product_schema.products p
                WHERE p.initial_product = true AND p.status = 'ACTIVE'
                """);
        List<Object> params = new ArrayList<>();
        if (activity != null) {
            // Mau dung chung (business_activity_code NULL) van hien,
            // giu semantics loc nganh cua duong doc cu.
            sql.append(" AND (p.business_activity_code IS NULL"
                    + " OR upper(p.business_activity_code) = ?)");
            params.add(activity);
        }
        if (kw != null) {
            sql.append(" AND (position(cast(? as varchar) in lower(p.name)) > 0"
                    + " OR position(cast(? as varchar) in lower(coalesce(p.template_code, ''))) > 0)");
            params.add(kw);
            params.add(kw);
        }
        if (categoryProductIds != null) {
            sql.append(" AND p.product_id IN (")
                    .append("?,".repeat(categoryProductIds.size())
                            .replaceAll(",$", ""))
                    .append(")");
            params.addAll(categoryProductIds);
        }
        sql.append(" ORDER BY p.name ASC, p.product_id ASC LIMIT ? OFFSET ?");
        params.add(safeSize);
        params.add(safePage * safeSize);

        List<ProductTemplateDto> rows = jdbcTemplate.query(sql.toString(),
                (rs, rowNum) -> new ProductTemplateDto(
                        rs.getString("product_id"),
                        rs.getString("template_code"),
                        rs.getString("name"),
                        null,
                        null,
                        rs.getString("image_url"),
                        rs.getString("status"),
                        rs.getString("business_activity_code")),
                params.toArray());
        if (rows.isEmpty()) {
            return rows;
        }
        Map<String, String> categoryByProduct = categoryAssignments
                .getByProductIds(rows.stream()
                        .map(ProductTemplateDto::templateId).toList())
                .stream().collect(Collectors.toMap(a -> a.productId(),
                        a -> a.categoryId(), (a, b) -> a));
        return rows.stream().map(t -> new ProductTemplateDto(t.templateId(),
                t.templateCode(), t.name(),
                categoryByProduct.get(t.templateId()),
                t.defaultTaxProfileCode(), t.imageUrl(), t.status(),
                t.businessActivityCode())).toList();
    }
}
