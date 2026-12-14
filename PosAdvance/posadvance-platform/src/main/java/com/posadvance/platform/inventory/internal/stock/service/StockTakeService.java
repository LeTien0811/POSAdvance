package com.posadvance.platform.inventory.internal.stock.service;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.exception.ResourceNotFoundException;
import com.posadvance.platform.inventory.internal.inventory.entity.InventoryBalance;
import com.posadvance.platform.inventory.internal.inventory.entity.InventoryMovement;
import com.posadvance.platform.inventory.internal.inventory.enums.MovementType;
import com.posadvance.platform.inventory.internal.inventory.repository.InventoryBalanceRepository;
import com.posadvance.platform.inventory.internal.inventory.repository.InventoryMovementRepository;
import com.posadvance.platform.inventory.internal.inventory.service.InventoryBalanceService;
import com.posadvance.platform.catalog.api.dto.ProductSummaryDto;
import com.posadvance.platform.common.security.SecurityUtils;
import com.posadvance.platform.catalog.api.CatalogPermissions;
import com.posadvance.platform.product.api.enums.InventoryTrackingMode;
import com.posadvance.platform.inventory.internal.stock.dto.request.StockTakeItemRequest;
import com.posadvance.platform.inventory.internal.stock.dto.request.StockTakeRequest;
import com.posadvance.platform.inventory.internal.stock.dto.response.StockTakeItemResponse;
import com.posadvance.platform.inventory.internal.stock.dto.response.StockTakeResponse;
import com.posadvance.platform.inventory.internal.stock.entity.StockTakeAdjustment;
import com.posadvance.platform.inventory.internal.stock.entity.StockTakeAdjustmentItem;
import com.posadvance.platform.inventory.internal.stock.enums.StockDocumentStatus;
import com.posadvance.platform.inventory.internal.stock.repository.StockTakeAdjustmentRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class StockTakeService {
    private org.springframework.beans.factory.ObjectProvider<com.posadvance.platform.product.api.ProductConfigurationApi> configurationsProvider;
    @org.springframework.beans.factory.annotation.Autowired public void configurations(org.springframework.beans.factory.ObjectProvider<com.posadvance.platform.product.api.ProductConfigurationApi> configurations){this.configurationsProvider=configurations;}


    private final StockTakeAdjustmentRepository adjustmentRepository;
    private final StockReceiptAccessPolicy accessPolicy;
    private final InventoryBalanceRepository balanceRepository;
    private final InventoryMovementRepository movementRepository;
    private final InventoryBalanceService balanceService;
    private final org.springframework.beans.factory.ObjectProvider<com.posadvance.platform.catalog.api.CatalogApi> catalogApiProvider;

    /**
     * Lấy bean CatalogApi thật do module sở hữu cung cấp.
     *
     * <p>BLOCKED_DECISION: contract này chưa có implementation đã chốt nguồn
     * dữ liệu/tenant scope, nên consumer chỉ giữ ObjectProvider để Spring
     * context khởi động được. Thiếu bean (hoặc có nhiều bean) thì dừng ngay
     * tại điểm dùng với lỗi 503 CATALOG_PROVIDER_UNAVAILABLE: không trả dữ liệu giả, không bỏ qua
     * kiểm tra tenant/permission và không để NullPointerException che lỗi.
     * Khi module sở hữu có implementation thật, helper này tự nhận bean đó.</p>
     */
    private com.posadvance.platform.catalog.api.CatalogApi catalogApi() {
        com.posadvance.platform.catalog.api.CatalogApi provider = catalogApiProvider == null ? null : catalogApiProvider.getIfUnique();
        if (provider == null) {
            throw new BusinessException("CATALOG_PROVIDER_UNAVAILABLE", HttpStatus.SERVICE_UNAVAILABLE);
        }
        return provider;
    }

    /**
     * Lấy bean ProductConfigurationApi thật do module sở hữu cung cấp.
     *
     * <p>BLOCKED_DECISION: contract này chưa có implementation đã chốt nguồn
     * dữ liệu/tenant scope, nên consumer chỉ giữ ObjectProvider để Spring
     * context khởi động được. Thiếu bean (hoặc có nhiều bean) thì dừng ngay
     * tại điểm dùng với lỗi 503 PRODUCT_CONFIGURATION_PROVIDER_UNAVAILABLE: không trả dữ liệu giả, không bỏ qua
     * kiểm tra tenant/permission và không để NullPointerException che lỗi.
     * Khi module sở hữu có implementation thật, helper này tự nhận bean đó.</p>
     */
    private com.posadvance.platform.product.api.ProductConfigurationApi configurations() {
        com.posadvance.platform.product.api.ProductConfigurationApi provider = configurationsProvider == null ? null : configurationsProvider.getIfUnique();
        if (provider == null) {
            throw new BusinessException("PRODUCT_CONFIGURATION_PROVIDER_UNAVAILABLE", HttpStatus.SERVICE_UNAVAILABLE);
        }
        return provider;
    }


    @Transactional
    public StockTakeResponse createStockTake(StockTakeRequest request) {
        String merchantId = SecurityUtils.getCurrentMerchantId();
        String storeId = request.getStoreId();
        accessPolicy.requireStore(merchantId, storeId, CatalogPermissions.STOCKTAKE_MANAGEMENT);
        String adjustmentNo = request.getAdjustmentNo();

        if (adjustmentRepository.existsByMerchantIdAndStoreIdAndAdjustmentNo(merchantId, storeId, adjustmentNo)) {
            throw new BusinessException("Số phiếu kiểm kê '" + adjustmentNo + "' đã tồn tại tại chi nhánh này", HttpStatus.CONFLICT);
        }

        StockTakeAdjustment adjustment = StockTakeAdjustment.builder()
                .merchantId(merchantId)
                .storeId(storeId)
                .adjustmentNo(adjustmentNo)
                .status(StockDocumentStatus.DRAFT)
                .notes(request.getNotes())
                .createdByMembershipId(SecurityUtils.getCurrentMembershipId())
                .build();

        var pinned=new java.util.TreeMap<String,com.posadvance.platform.product.api.ProductConfigurationApi.Snapshot>();
        for(var product:request.getItems().stream().map(StockTakeItemRequest::getMerchantProductId).distinct().sorted().toList())pinned.put(product,configurations().pinCurrent(merchantId,storeId,product));
        for (StockTakeItemRequest itemReq : request.getItems()) {
            String productId = itemReq.getMerchantProductId();
            BigDecimal systemQty = balanceRepository.findByMerchantIdAndStoreIdAndMerchantProductId(merchantId, storeId, productId)
                    .map(InventoryBalance::getOnHandQty)
                    .orElse(BigDecimal.ZERO);

            BigDecimal actualQty = itemReq.getActualQuantity();
            BigDecimal diff = actualQty.subtract(systemQty);

            StockTakeAdjustmentItem item = StockTakeAdjustmentItem.builder()
                    .merchantProductId(productId)
                    .systemQuantity(systemQty)
                    .actualQuantity(actualQty)
                    .differenceQuantity(diff)
                    .reason(itemReq.getReason())
                    .build();
            item.setConfigurationId(pinned.get(item.getMerchantProductId()).id());
            adjustment.addItem(item);
        }

        StockTakeAdjustment saved = adjustmentRepository.save(adjustment);
        log.info("Merchant {} tạo phiếu kiểm kê DRAFT {}", merchantId, saved.getAdjustmentNo());
        return mapToResponse(saved);
    }

    @Transactional
    public StockTakeResponse postStockTake(String id) {
        String merchantId = SecurityUtils.getCurrentMerchantId();
        StockTakeAdjustment adjustment = adjustmentRepository.findByIdAndMerchantIdWithLock(id, merchantId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy phiếu kiểm kê với ID: " + id));
        accessPolicy.requireStore(merchantId, adjustment.getStoreId(), CatalogPermissions.STOCKTAKE_MANAGEMENT);

        if (adjustment.getStatus() == StockDocumentStatus.POSTED) {
            throw new BusinessException("Phiếu kiểm kê đã được ghi sổ trước đó", HttpStatus.BAD_REQUEST);
        }

        if (adjustment.getStatus() == StockDocumentStatus.CANCELLED) {
            throw new BusinessException("Không thể ghi sổ phiếu kiểm kê đã bị hủy", HttpStatus.BAD_REQUEST);
        }

        LocalDateTime occurredAt = LocalDateTime.now();

        // Luồng này chỉ cập nhật số dư tổng; sản phẩm theo lô cần allocator riêng.
        var items = adjustment.getItems().stream()
                .sorted(java.util.Comparator.comparing(StockTakeAdjustmentItem::getMerchantProductId)).toList();
        if (items.stream().map(StockTakeAdjustmentItem::getMerchantProductId).distinct().count() != items.size()) {
            throw new BusinessException("STOCK_TAKE_DUPLICATE_PRODUCT", HttpStatus.CONFLICT);
        }
        for (var item : items) {
            if (item.getConfigurationId() == null
                    || configurations().requirePinned(merchantId, adjustment.getStoreId(),
                            item.getMerchantProductId(), item.getConfigurationId()).trackingMode()
                            != InventoryTrackingMode.TRACKED) {
                throw new BusinessException("STOCK_AGGREGATE_POSTING_CONFIGURATION_UNSUPPORTED", HttpStatus.CONFLICT);
            }
        }
        for (StockTakeAdjustmentItem item : items) {
            String productId = item.getMerchantProductId();
            BigDecimal diff = item.getDifferenceQuantity();

            String storeId = adjustment.getStoreId();
            InventoryBalance balance = diff.signum() == 0 ? null
                    : balanceService.getOrCreateBalance(merchantId, storeId, productId);
            // Khóa số dư trước khi kiểm snapshot; không ghi chênh lệch từ phiếu đã cũ.
            BigDecimal currentQuantity = balanceRepository.lockOnHandQuantity(merchantId, storeId, productId)
                    .orElse(BigDecimal.ZERO);
            if (currentQuantity.compareTo(item.getSystemQuantity()) != 0) {
                throw new BusinessException("STOCK_TAKE_BALANCE_CHANGED", HttpStatus.CONFLICT);
            }
            if (balance == null) {
                continue;
            }

            if (diff.compareTo(BigDecimal.ZERO) > 0) {
                // Điều chỉnh tăng (ADJUSTMENT_IN)
                balanceRepository.atomicAddStock(balance.getId(), diff);

                String idempotencyKey = "STOCKTAKE_IN_" + adjustment.getId() + "_" + item.getId();
                InventoryMovement movement = InventoryMovement.builder()
                        .merchantId(merchantId)
                        .storeId(adjustment.getStoreId())
                        .merchantProductId(productId)
                        .movementType(MovementType.ADJUSTMENT_IN)
                        .quantityDelta(diff)
                        .sourceType("STOCK_TAKE")
                        .sourceId(adjustment.getId())
                        .sourceLineId(item.getId()).configurationId(item.getConfigurationId())
                        .unitCost(balance.getAverageUnitCost())
                        .occurredAt(occurredAt)
                        .createdByMembershipId(SecurityUtils.getCurrentMembershipId())
                        .idempotencyKey(idempotencyKey)
                        .build();

                movementRepository.save(movement);
            } else {
                // Điều chỉnh giảm (ADJUSTMENT_OUT)
                BigDecimal absDiff = diff.abs();
                if (currentQuantity.compareTo(absDiff) < 0) {
                    throw new BusinessException("INSUFFICIENT_STOCK: Sản phẩm " + productId + " không đủ tồn kho để giảm chênh lệch kiểm kê", HttpStatus.BAD_REQUEST);
                }

                int updated = balanceRepository.atomicDeductStock(balance.getId(), absDiff);
                if (updated == 0) {
                    throw new BusinessException("INSUFFICIENT_STOCK: Xung đột đồng thời khi điều chỉnh kiểm kê sản phẩm " + productId, HttpStatus.BAD_REQUEST);
                }

                String idempotencyKey = "STOCKTAKE_OUT_" + adjustment.getId() + "_" + item.getId();
                InventoryMovement movement = InventoryMovement.builder()
                        .merchantId(merchantId)
                        .storeId(adjustment.getStoreId())
                        .merchantProductId(productId)
                        .movementType(MovementType.ADJUSTMENT_OUT)
                        .quantityDelta(diff)
                        .sourceType("STOCK_TAKE")
                        .sourceId(adjustment.getId())
                        .sourceLineId(item.getId()).configurationId(item.getConfigurationId())
                        .unitCost(balance.getAverageUnitCost())
                        .occurredAt(occurredAt)
                        .createdByMembershipId(SecurityUtils.getCurrentMembershipId())
                        .idempotencyKey(idempotencyKey)
                        .build();

                movementRepository.save(movement);
            }
        }

        adjustment.setStatus(StockDocumentStatus.POSTED);
        adjustment.setPostedByMembershipId(SecurityUtils.getCurrentMembershipId());
        adjustment.setPostedAt(occurredAt);
        StockTakeAdjustment saved = adjustmentRepository.save(adjustment);

        log.info("Phiếu kiểm kê {} đã POSTED thành công", saved.getAdjustmentNo());
        return mapToResponse(saved);
    }

    @Transactional
    public StockTakeResponse cancelStockTake(String id) {
        String merchantId = SecurityUtils.getCurrentMerchantId();
        StockTakeAdjustment adjustment = adjustmentRepository.findByIdAndMerchantIdWithLock(id, merchantId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy phiếu kiểm kê với ID: " + id));
        accessPolicy.requireStore(merchantId, adjustment.getStoreId(), CatalogPermissions.STOCKTAKE_MANAGEMENT);

        if (adjustment.getStatus() == StockDocumentStatus.POSTED) {
            throw new BusinessException("Không thể hủy phiếu kiểm kê đã POSTED", HttpStatus.BAD_REQUEST);
        }

        adjustment.setStatus(StockDocumentStatus.CANCELLED);
        StockTakeAdjustment saved = adjustmentRepository.save(adjustment);
        return mapToResponse(saved);
    }

    @Transactional(readOnly = true)
    public StockTakeResponse getStockTakeById(String id) {
        String merchantId = SecurityUtils.getCurrentMerchantId();
        StockTakeAdjustment adjustment = adjustmentRepository.findByIdAndMerchantId(id, merchantId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy phiếu kiểm kê với ID: " + id));
        accessPolicy.requireStore(merchantId, adjustment.getStoreId(), CatalogPermissions.STOCK_DOCUMENT_HISTORY);
        return mapToResponse(adjustment);
    }

    @Transactional(readOnly = true)
    public Page<StockTakeResponse> getStockTakes(String storeId, Pageable pageable) {
        String merchantId = SecurityUtils.getCurrentMerchantId();
        storeId = accessPolicy.resolveReadStore(merchantId, storeId);
        Page<StockTakeAdjustment> page;
        if (storeId != null && !storeId.isBlank()) {
            page = adjustmentRepository.findByMerchantIdAndStoreId(merchantId, storeId, pageable);
        } else {
            page = adjustmentRepository.findByMerchantId(merchantId, pageable);
        }

        List<StockTakeResponse> responses = page.getContent().stream()
                .map(this::mapToResponse)
                .collect(Collectors.toList());

        return new PageImpl<>(responses, pageable, page.getTotalElements());
    }

    private StockTakeResponse mapToResponse(StockTakeAdjustment adjustment) {
        List<String> productIds = adjustment.getItems().stream()
                .map(StockTakeAdjustmentItem::getMerchantProductId)
                .distinct()
                .collect(Collectors.toList());

        Map<String, ProductSummaryDto> productMap = catalogApi().getProductSummariesByIds(productIds);

        List<StockTakeItemResponse> itemResponses = adjustment.getItems().stream()
                .map(item -> {
                    ProductSummaryDto product = productMap.get(item.getMerchantProductId());
                    return StockTakeItemResponse.builder()
                            .id(item.getId())
                            .merchantProductId(item.getMerchantProductId())
                            .productName(product != null ? product.name() : null)
                            .sku(product != null ? product.sku() : null)
                            .unitCode(product != null ? product.unitCode() : null)
                            .systemQuantity(item.getSystemQuantity())
                            .actualQuantity(item.getActualQuantity())
                            .differenceQuantity(item.getDifferenceQuantity())
                            .reason(item.getReason())
                            .createdAt(item.getCreatedAt())
                            .build();
                })
                .collect(Collectors.toList());

        return StockTakeResponse.builder()
                .id(adjustment.getId())
                .merchantId(adjustment.getMerchantId())
                .storeId(adjustment.getStoreId())
                .adjustmentNo(adjustment.getAdjustmentNo())
                .status(adjustment.getStatus())
                .notes(adjustment.getNotes())
                .createdByMembershipId(adjustment.getCreatedByMembershipId())
                .postedByMembershipId(adjustment.getPostedByMembershipId())
                .postedAt(adjustment.getPostedAt())
                .createdAt(adjustment.getCreatedAt())
                .items(itemResponses)
                .build();
    }
}
