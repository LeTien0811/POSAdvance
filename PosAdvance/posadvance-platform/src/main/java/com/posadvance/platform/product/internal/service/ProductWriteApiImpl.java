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
import com.posadvance.platform.product.internal.uom.UnitOfMeasureStore;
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

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private UnitOfMeasureStore unitStore;

    @Override
    @Transactional
    public ProductSummaryResponse createProduct(CreateProductRequest request) {
        if (request == null || isNullOrBlank(request.name()) || isNullOrBlank(request.unitCode())) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }

        // Dot 3B: san pham Merchant bat buoc base_uom/vat/kind + assignment;
        // duong tao mo coi nay khong con hop le, caller dung AtomicProductCreateApi.
        throw new BusinessException("PRODUCT_CREATE_REQUIRES_ATOMIC_API", HttpStatus.BAD_REQUEST);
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
        if (requestedUnit != null && !requestedUnit.equalsIgnoreCase(product.getBaseUomCode())) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        var assignment = assignmentRepository
                .findByMerchantIdAndProductId(actor.merchantId(), productId)
                .orElseThrow(() -> new BusinessException("PRODUCT_NOT_FOUND", HttpStatus.NOT_FOUND));
        String currentBarcode = unitStore == null ? null
                : unitStore.findBaseBarcode(actor.merchantId(), productId);
        String newSku = CleanNewEntityUtils.checkFieldUpdate(request.sku(), assignment.getSku());
        String newBarcode = CleanNewEntityUtils.checkFieldUpdate(request.barcode(), currentBarcode);
        requireSkuBarcodeUnique(actor.merchantId(), productId, newSku, newBarcode);

        product.setName(CleanNewEntityUtils.checkFieldUpdate(request.name(), product.getName()));
        product.setDescription(CleanNewEntityUtils.checkFieldUpdate(request.description(), product.getDescription()));
        assignment.setSku(newSku);
        assignment.setUpdatedBy(actor.membershipId());
        assignmentRepository.save(assignment);
        if (unitStore != null
                && (newBarcode == null ? currentBarcode != null
                        : !newBarcode.equals(currentBarcode))) {
            if (unitStore.updateBaseBarcode(actor.merchantId(), productId,
                    newBarcode, actor.membershipId()) == 0
                    && product.getBaseUomCode() != null) {
                unitStore.upsertBaseConversion(actor.merchantId(), productId,
                        product.getBaseUomCode(), newBarcode, actor.membershipId());
            }
        }
        product.setStatus(ProductCatalogPolicy.normalizeStatusForWrite(request.status(), product.getStatus()));

        return toSummaryResponse(product, assignment.getSku(), newBarcode);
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

    /** SKU tren assignment, barcode tren dong base ACTIVE cua Merchant. */
    private void requireSkuBarcodeUnique(String merchantId, String productId, String sku, String barcode) {
        if (sku != null && assignmentRepository.findByMerchantId(merchantId).stream()
                .filter(a -> !a.getProductId().equals(productId))
                .anyMatch(a -> sku.equalsIgnoreCase(a.getSku()))) {
            throw new BusinessException("PRODUCT_SKU_ALREADY_EXISTS", HttpStatus.CONFLICT);
        }
        if (barcode != null && unitStore != null
                && unitStore.existsActiveBarcode(merchantId, barcode, productId)) {
            throw new BusinessException("PRODUCT_BARCODE_ALREADY_EXISTS", HttpStatus.CONFLICT);
        }
    }

    private boolean isNullOrBlank(String value) {
        return value == null || value.isBlank();
    }

    private ProductSummaryResponse toSummaryResponse(Product product, String sku, String barcode) {
        return ProductSummaryResponse.builder()
                .productId(product.getProductId())
                .name(product.getName())
                .description(product.getDescription())
                .sku(sku)
                .barcode(barcode)
                .unitCode(product.getBaseUomCode())
                .status(product.getStatus())
                .createdAt(product.getCreatedAt())
                .updatedAt(product.getUpdatedAt())
                .version(product.getVersion())
                .build();
    }
}
