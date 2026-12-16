package com.posadvance.platform.product.internal.service;

import com.posadvance.platform.catalog.api.CatalogApi;
import com.posadvance.platform.catalog.api.dto.ProductSummaryDto;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;
import com.posadvance.platform.product.api.MerchantProductQueryApi;
import com.posadvance.platform.product.api.ProductApi;
import com.posadvance.platform.product.api.ProductConfigurationApi;
import com.posadvance.platform.product.api.ProductTrackingLeaseApi;
import com.posadvance.platform.product.api.enums.InventoryTrackingMode;
import com.posadvance.platform.product.internal.entity.MerchantProductAssignment;
import com.posadvance.platform.product.internal.entity.ProductConfigurationSnapshot;
import com.posadvance.platform.product.internal.repository.MerchantProductAssignmentRepository;
import com.posadvance.platform.product.internal.repository.ProductConfigurationSnapshotRepository;
import com.posadvance.platform.product.internal.repository.ProductRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Adapter thật cho CatalogApi/ProductApi/ProductTrackingLeaseApi/
 * ProductConfigurationApi (BUG-001 phía catalog/product, DEC-07).
 *
 * <p>Nguồn sự thật: ownership Merchant–Product + cờ trackInventory trong
 * MerchantProductAssignment, đúng một Category hiện hành (qua projection
 * MerchantProductQueryApi), trạng thái Product, Store thuộc Merchant và
 * đang ACTIVE qua MerchantQueryApi. Catalog thuộc phạm vi Merchant dùng
 * chung các Store nên Product ACTIVE thuộc Merchant và Store hợp lệ là
 * điều kiện kích hoạt tại Store; không có bảng StoreProductSetting đã xác
 * minh trong candidate nên không bịa cờ riêng theo Store.</p>
 *
 * <p>Tracking mode suy từ trackInventory: true → TRACKED, false →
 * UNTRACKED. Chế độ theo lô (BATCH/LOT_TRACKED) chưa có nguồn cấu hình
 * trong candidate nên không tự suy diễn; khi CORE-04 bổ sung nguồn lot,
 * adapter này là điểm nối duy nhất cần mở rộng.</p>
 */
@Service
@RequiredArgsConstructor
public class ProductCatalogAdapterImpl implements CatalogApi, ProductApi,
        ProductTrackingLeaseApi, ProductConfigurationApi {

    private final MerchantProductQueryApi merchantProductQueryApi;
    private final MerchantProductAssignmentRepository assignmentRepository;
    private final ProductRepository productRepository;
    private final ProductConfigurationSnapshotRepository snapshotRepository;
    private final MerchantQueryApi merchantQueryApi;

    // --- Hàm phụ trợ ---

    private boolean isNullOrBlank(String value) {
        return value == null || value.isBlank();
    }

    private InventoryTrackingMode modeOf(MerchantProductAssignment assignment) {
        return Boolean.TRUE.equals(assignment.getTrackInventory())
                ? InventoryTrackingMode.TRACKED : InventoryTrackingMode.UNTRACKED;
    }

    private void requireStoreInMerchant(String merchantId, String storeId) {
        if (isNullOrBlank(merchantId) || isNullOrBlank(storeId)
                || !merchantQueryApi.isStoreActive(merchantId.trim(), storeId.trim())) {
            throw new BusinessException("PRODUCT_STORE_SCOPE_DENIED", HttpStatus.FORBIDDEN);
        }
    }

    // --- CatalogApi / ProductApi ---

    @Override
    @Transactional(readOnly = true)
    public Optional<ProductSummaryDto> getProductSummary(String merchantId, String productId) {
        return merchantProductQueryApi.getProductSummary(merchantId, productId);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<ProductSummaryDto> getProductSummaryById(String productId) {
        return merchantProductQueryApi.getProductSummaryById(productId);
    }

    @Override
    @Transactional(readOnly = true)
    public Map<String, ProductSummaryDto> getProductSummariesByIds(Collection<String> productIds) {
        return merchantProductQueryApi.getProductSummariesByIds(productIds);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean existsProduct(String merchantId, String productId) {
        return merchantProductQueryApi.existsProduct(merchantId, productId);
    }

    @Override
    @Transactional(readOnly = true)
    public Map<String, Boolean> checkProductsEnabledAtStore(
            String storeId, Collection<String> productIds) {
        Map<String, Boolean> result = new LinkedHashMap<>();
        if (productIds == null || productIds.isEmpty() || isNullOrBlank(storeId)) {
            return result;
        }
        // Store phải thuộc Merchant của actor; suy Merchant từ Store đã xác minh.
        String merchantId = merchantQueryApi.findStoreById(storeId.trim())
                .map(store -> store.merchantId()).orElse(null);
        boolean storeValid = merchantId != null
                && merchantQueryApi.isStoreActive(merchantId, storeId.trim());
        for (String productId : productIds) {
            boolean enabled = storeValid && !isNullOrBlank(productId)
                    && merchantProductQueryApi.getProductSummary(merchantId, productId.trim())
                            .map(ProductSummaryDto::isActive).orElse(false);
            result.put(productId, enabled);
        }
        return result;
    }

    @Override
    @Transactional(readOnly = true)
    public InventoryTrackingMode resolveTrackingMode(
            String merchantId, String storeId, String productId) {
        requireStoreInMerchant(merchantId, storeId);
        return assignmentRepository.findByMerchantIdAndProductId(merchantId.trim(), productId.trim())
                .map(this::modeOf)
                .orElseThrow(() -> new BusinessException("PRODUCT_NOT_FOUND", HttpStatus.NOT_FOUND));
    }

    // --- ProductTrackingLeaseApi ---

    @Override
    @Transactional
    public Map<String, InventoryTrackingMode> lockTracking(
            String merchantId, String storeId, Collection<String> productIds) {
        requireStoreInMerchant(merchantId, storeId);
        if (productIds == null || productIds.isEmpty()) {
            return Map.of();
        }
        List<String> ids = productIds.stream()
                .filter(id -> !isNullOrBlank(id)).map(String::trim).distinct().toList();
        Map<String, InventoryTrackingMode> result = new LinkedHashMap<>();
        for (MerchantProductAssignment assignment
                : assignmentRepository.lockByMerchantIdAndProductIdIn(merchantId.trim(), ids)) {
            result.put(assignment.getProductId(), modeOf(assignment));
        }
        return result;
    }

    // --- ProductConfigurationApi ---

    @Override
    @Transactional
    public Snapshot pinCurrent(String merchantId, String storeId, String productId) {
        requireStoreInMerchant(merchantId, storeId);
        MerchantProductAssignment assignment = assignmentRepository
                .lockByMerchantIdAndProductIdIn(merchantId.trim(), List.of(productId.trim()))
                .stream().findFirst()
                .orElseThrow(() -> new BusinessException("PRODUCT_NOT_FOUND", HttpStatus.NOT_FOUND));
        var product = productRepository.findByProductId(productId.trim())
                .orElseThrow(() -> new BusinessException("PRODUCT_NOT_FOUND", HttpStatus.NOT_FOUND));
        String unitCode = Optional.ofNullable(product.getUnitCode())
                .filter(unit -> !isNullOrBlank(unit))
                .orElseThrow(() -> new BusinessException("PRODUCT_UNIT_NOT_CONFIGURED", HttpStatus.CONFLICT));
        ProductConfigurationSnapshot saved = snapshotRepository.save(
                ProductConfigurationSnapshot.builder()
                        .configurationId(UUID.randomUUID())
                        .merchantId(merchantId.trim())
                        .storeId(storeId.trim())
                        .productId(productId.trim())
                        .trackingMode(modeOf(assignment).name())
                        .unitCode(unitCode)
                        .pickingPolicy(null)
                        .productKind(product.getProductKind())
                        .build());
        return toSnapshot(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public Snapshot requirePinned(String merchantId, String storeId, String productId,
                                  UUID configurationId) {
        return historical(merchantId, storeId, productId, configurationId);
    }

    @Override
    @Transactional(readOnly = true)
    public Snapshot historical(String merchantId, String storeId, String productId,
                               UUID configurationId) {
        if (configurationId == null) {
            throw new BusinessException("PRODUCT_CONFIGURATION_NOT_FOUND", HttpStatus.NOT_FOUND);
        }
        ProductConfigurationSnapshot snapshot = snapshotRepository.findById(configurationId)
                .filter(s -> s.getMerchantId().equals(merchantId == null ? "" : merchantId.trim())
                        && s.getStoreId().equals(storeId == null ? "" : storeId.trim())
                        && s.getProductId().equals(productId == null ? "" : productId.trim()))
                .orElseThrow(() -> new BusinessException(
                        "PRODUCT_CONFIGURATION_NOT_FOUND", HttpStatus.NOT_FOUND));
        return toSnapshot(snapshot);
    }

    private Snapshot toSnapshot(ProductConfigurationSnapshot entity) {
        return new Snapshot(entity.getConfigurationId(),
                InventoryTrackingMode.valueOf(entity.getTrackingMode()),
                entity.getUnitCode(), entity.getPickingPolicy(), entity.getProductKind());
    }
}
