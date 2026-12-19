package com.posadvance.platform.product.internal.service;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.security.SecurityUtils;
import com.posadvance.platform.product.api.AtomicProductCreateApi;
import com.posadvance.platform.product.api.dto.AdoptProductTemplateRequest;
import com.posadvance.platform.product.api.dto.ProductTemplateDto;
import com.posadvance.platform.product.api.enums.ProductKind;
import com.posadvance.platform.product.internal.repository.ProductTemplateRepository;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * WP-04: đọc catalog mẫu sản phẩm seed (V4_0) và adopt thành Product của
 * Merchant qua AtomicProductCreateApi (Product + đúng một Category + giá
 * khởi tạo + VAT nguyên tử, Merchant từ WorkingContext). Không tạo tồn kho,
 * không sửa bản ghi mẫu. Lưu ý: khác với template SYSTEM trong bảng products
 * (ProductManagementService.listSystemTemplates) — hai catalog cần Owner
 * quyết định hợp nhất, xem báo cáo WP-04.
 */
@Service
@RequiredArgsConstructor
public class ProductTemplateService {
    private final ProductTemplateRepository templates;
    private final AtomicProductCreateApi atomicProductCreateApi;
    private final JdbcTemplate jdbcTemplate;

    @Transactional(readOnly = true)
    public List<ProductTemplateDto> listPublished(String keyword, String categoryId,
            String businessActivityCode, int page, int size) {
        int safeSize = Math.max(1, Math.min(size, 100));
        int safePage = Math.max(0, page);
        return templates.searchPublished(
                        keyword == null || keyword.isBlank() ? "" : keyword.trim(),
                        categoryId == null || categoryId.isBlank() ? "" : categoryId.trim(),
                        businessActivityCode == null || businessActivityCode.isBlank()
                                ? "" : businessActivityCode.trim().toUpperCase(java.util.Locale.ROOT),
                        PageRequest.of(safePage, safeSize))
                .stream()
                .map(t -> new ProductTemplateDto(t.getTemplateId(), t.getTemplateCode(), t.getName(),
                        t.getCategoryId(), t.getDefaultTaxProfileCode(), t.getImageUrl(), t.getStatus(),
                        t.getBusinessActivityCode()))
                .toList();
    }

    @Transactional(rollbackFor = Exception.class)
    public AtomicProductCreateApi.Result adopt(String templateId, AdoptProductTemplateRequest request) {
        if (templateId == null || templateId.isBlank() || request == null) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        // COLLAB-02: dịch vụ không phát sinh tồn kho cho chính nó. Client
        // khai tường minh SERVICE + trackInventory=true là tổ hợp không hợp
        // lệ — từ chối rõ ràng thay vì âm thầm sửa, để lỗi tích hợp lộ ra.
        // Không khai trackInventory thì mặc định false cho SERVICE (dưới).
        if (request.productKind() == ProductKind.SERVICE
                && Boolean.TRUE.equals(request.trackInventory())) {
            throw new BusinessException("SERVICE_INVENTORY_TRACKING_NOT_ALLOWED",
                    HttpStatus.BAD_REQUEST);
        }
        var template = templates.findById(templateId.trim())
                .filter(t -> "PUBLISHED".equals(t.getStatus()))
                .orElseThrow(() -> new BusinessException("TEMPLATE_NOT_FOUND", HttpStatus.NOT_FOUND));

        String categoryId = request.categoryId() != null && !request.categoryId().isBlank()
                ? request.categoryId().trim()
                : template.getCategoryId();
        boolean trackInventory = request.trackInventory() != null
                ? request.trackInventory()
                : request.productKind() != ProductKind.SERVICE;

        // DEC-GRAD-08: Merchant từ WorkingContext đã xác minh, không tin
        // client khai. Kiểm tra adopt trùng trước để trả 409 rõ ràng;
        // ràng buộc UNIQUE (merchant_id, template_id) là lớp bảo vệ cuối
        // cho retry/đồng thời.
        String merchantId = SecurityUtils.getCurrentMerchantId();
        // Dot 3B: mau da hop nhat vao products (template_code), ban thang
        // la source_product_id; adopt trung kiem ca bang cu lan assignment.
        java.util.List<String> winning = jdbcTemplate.queryForList(
                "SELECT product_id FROM product_schema.products "
                        + "WHERE initial_product = true AND lower(template_code) = lower(?)",
                String.class, template.getTemplateCode());
        String sourceProductId = winning.isEmpty() ? template.getTemplateId() : winning.getFirst();
        Integer adopted = jdbcTemplate.queryForObject(
                "SELECT (SELECT COUNT(*) FROM product_schema.product_template_adoptions "
                        + "WHERE merchant_id = ? AND template_id = ?) "
                        + "+ (SELECT COUNT(*) FROM product_schema.merchant_product_assignment "
                        + "WHERE merchant_id = ? AND source_product_id = ?)",
                Integer.class, merchantId, template.getTemplateId(),
                merchantId, sourceProductId);
        if (adopted != null && adopted > 0) {
            throw new BusinessException("TEMPLATE_ALREADY_ADOPTED", HttpStatus.CONFLICT);
        }

        // SKU để trống nếu Merchant không khai: templateCode không phải SKU
        // của Merchant. Muốn thêm biến thể độc lập thì tạo Product thường.
        var result = atomicProductCreateApi.create(new AtomicProductCreateApi.Command(
                template.getName(),
                null,
                request.sku(),
                request.barcode(),
                request.unitCode(),
                categoryId,
                trackInventory,
                request.vatClassification(),
                request.initialPrice(),
                request.priceTaxBasis(),
                request.currencyCode(),
                request.productKind(),
                request.productType(),
                sourceProductId));

        // Ghi quan hệ adopt trong cùng transaction với việc tạo Product:
        // nếu request đồng thời đã adopt trước, UNIQUE sẽ chặn và toàn bộ
        // transaction (gồm Product vừa tạo) rollback, không để lại dữ liệu thừa.
        try {
            jdbcTemplate.update(
                    "INSERT INTO product_schema.product_template_adoptions "
                            + "(id, merchant_id, template_id, product_id) VALUES (?, ?, ?, ?)",
                    UUID.randomUUID().toString(), merchantId,
                    template.getTemplateId(), result.productId());
        } catch (DuplicateKeyException e) {
            throw new BusinessException("TEMPLATE_ALREADY_ADOPTED", HttpStatus.CONFLICT);
        }
        return result;
    }
}
