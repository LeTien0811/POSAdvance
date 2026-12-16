package com.posadvance.platform.product.internal.service;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.product.api.AtomicProductCreateApi;
import com.posadvance.platform.product.api.dto.AdoptProductTemplateRequest;
import com.posadvance.platform.product.api.dto.ProductTemplateDto;
import com.posadvance.platform.product.api.enums.ProductKind;
import com.posadvance.platform.product.internal.repository.ProductTemplateRepository;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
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

    @Transactional(readOnly = true)
    public List<ProductTemplateDto> listPublished(String keyword, String categoryId, int page, int size) {
        int safeSize = Math.max(1, Math.min(size, 100));
        int safePage = Math.max(0, page);
        return templates.searchPublished(
                        keyword == null || keyword.isBlank() ? null : keyword.trim(),
                        categoryId == null || categoryId.isBlank() ? null : categoryId.trim(),
                        PageRequest.of(safePage, safeSize))
                .stream()
                .map(t -> new ProductTemplateDto(t.getTemplateId(), t.getTemplateCode(), t.getName(),
                        t.getCategoryId(), t.getDefaultTaxProfileCode(), t.getImageUrl(), t.getStatus()))
                .toList();
    }

    @Transactional(rollbackFor = Exception.class)
    public AtomicProductCreateApi.Result adopt(String templateId, AdoptProductTemplateRequest request) {
        if (templateId == null || templateId.isBlank() || request == null) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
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

        // SKU để trống nếu Merchant không khai: templateCode không phải SKU
        // của Merchant, tránh trùng SKU khi adopt nhiều lần.
        return atomicProductCreateApi.create(new AtomicProductCreateApi.Command(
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
                request.productKind()));
    }
}
