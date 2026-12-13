package com.posadvance.platform.product.internal.service;

import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.utils.CleanNewEntityUtils;
import com.posadvance.platform.product.api.ProductWriteApi;
import com.posadvance.platform.product.api.dto.CreateProductRequest;
import com.posadvance.platform.product.api.dto.ProductSummaryResponse;
import com.posadvance.platform.product.api.dto.UpdateProductRequest;
import com.posadvance.platform.product.internal.entity.Product;
import com.posadvance.platform.product.internal.repository.MerchantProductAssignmentRepository;
import com.posadvance.platform.product.internal.repository.ProductRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class ProductWriteApiImpl implements ProductWriteApi {

    private final ProductRepository productRepository;
    private final MerchantProductAssignmentRepository assignmentRepository;
    private final CurrentActorContextProvider actorProvider;

    @Override
    @Transactional
    public ProductSummaryResponse createProduct(CreateProductRequest request) {
        if (request == null || isNullOrBlank(request.name()) || isNullOrBlank(request.unitCode())) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }

        String sku = CleanNewEntityUtils.cleanField(request.sku());
        String barcode = CleanNewEntityUtils.cleanField(request.barcode());

        if (sku != null && productRepository.existsBySkuIgnoreCase(sku)) {
            throw new BusinessException("SKU_ALREADY_EXISTS", HttpStatus.CONFLICT);
        }
        if (barcode != null && productRepository.existsByBarcodeIgnoreCase(barcode)) {
            throw new BusinessException("BARCODE_ALREADY_EXISTS", HttpStatus.CONFLICT);
        }

        Product saved = productRepository.save(Product.builder()
                .name(CleanNewEntityUtils.cleanField(request.name()))
                .description(CleanNewEntityUtils.cleanField(request.description()))
                .sku(sku)
                .barcode(barcode)
                .unitCode(CleanNewEntityUtils.cleanField(request.unitCode()))
                .status(ProductCatalogPolicy.normalizeStatusForWrite(request.status(), "ACTIVE"))
                .build());

        return toSummaryResponse(saved);
    }

    @Override
    @Transactional
    public ProductSummaryResponse updateProduct(String productId, UpdateProductRequest request) {
        if (isNullOrBlank(productId) || request == null) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }

        Product product = productRepository.findByProductId(productId)
                .orElseThrow(() -> new BusinessException("PRODUCT_NOT_FOUND", HttpStatus.NOT_FOUND));
        CurrentActorContext actor = requireOwned(productId);

        // Base UOM cố định tại thời điểm tạo (DEC-07): gửi khác giá trị
        // hiện hành là lỗi client, không âm thầm đổi đơn vị gốc.
        String requestedUnit = CleanNewEntityUtils.cleanField(request.unitCode());
        if (requestedUnit != null && !requestedUnit.equalsIgnoreCase(product.getUnitCode())) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        String newSku = CleanNewEntityUtils.checkFieldUpdate(request.sku(), product.getSku());
        String newBarcode = CleanNewEntityUtils.checkFieldUpdate(request.barcode(), product.getBarcode());
        requireSkuBarcodeUnique(actor.merchantId(), productId, newSku, newBarcode);

        product.setName(CleanNewEntityUtils.checkFieldUpdate(request.name(), product.getName()));
        product.setDescription(CleanNewEntityUtils.checkFieldUpdate(request.description(), product.getDescription()));
        product.setSku(newSku);
        product.setBarcode(newBarcode);
        product.setStatus(ProductCatalogPolicy.normalizeStatusForWrite(request.status(), product.getStatus()));

        return toSummaryResponse(product);
    }

    @Override
    @Transactional
    public void inActiveProduct(String productId) {
        updateStatus(productId, "INACTIVE");
    }

    @Override
    @Transactional
    public void activeProduct(String productId) {
        updateStatus(productId, "ACTIVE");
    }

    private void updateStatus(String productId, String status) {
        if (isNullOrBlank(productId)) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        Product product = productRepository.findByProductId(productId)
                .orElseThrow(() -> new BusinessException("PRODUCT_NOT_FOUND", HttpStatus.NOT_FOUND));
        requireOwned(productId);
        product.setStatus(status);
    }

    /** Merchant suy từ actor đã xác minh; ngoài phạm vi coi như không tồn tại. */
    private CurrentActorContext requireOwned(String productId) {
        CurrentActorContext actor = actorProvider.current();
        if (actor == null || isNullOrBlank(actor.merchantId())
                || !assignmentRepository.existsByMerchantIdAndProductId(actor.merchantId(), productId)) {
            throw new BusinessException("PRODUCT_NOT_FOUND", HttpStatus.NOT_FOUND);
        }
        return actor;
    }

    /** SKU/barcode duy nhất theo Merchant khi sửa, trừ chính Product đang sửa. */
    private void requireSkuBarcodeUnique(String merchantId, String productId, String sku, String barcode) {
        List<String> ownedIds = assignmentRepository.findByMerchantId(merchantId).stream()
                .map(a -> a.getProductId()).filter(id -> !id.equals(productId)).toList();
        if (ownedIds.isEmpty()) {
            return;
        }
        for (Product owned : productRepository.findAllById(ownedIds)) {
            if (sku != null && sku.equalsIgnoreCase(owned.getSku())) {
                throw new BusinessException("SKU_ALREADY_EXISTS", HttpStatus.CONFLICT);
            }
            if (barcode != null && barcode.equals(owned.getBarcode())) {
                throw new BusinessException("BARCODE_ALREADY_EXISTS", HttpStatus.CONFLICT);
            }
        }
    }

    private boolean isNullOrBlank(String value) {
        return value == null || value.isBlank();
    }

    private ProductSummaryResponse toSummaryResponse(Product product) {
        return ProductSummaryResponse.builder()
                .productId(product.getProductId())
                .name(product.getName())
                .description(product.getDescription())
                .sku(product.getSku())
                .barcode(product.getBarcode())
                .unitCode(product.getUnitCode())
                .status(product.getStatus())
                .createdAt(product.getCreatedAt())
                .updatedAt(product.getUpdatedAt())
                .version(product.getVersion())
                .build();
    }
}
