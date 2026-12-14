package com.posadvance.platform.inventory.internal.stock.service;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.exception.ResourceNotFoundException;
import com.posadvance.platform.inventory.internal.inventory.entity.InventoryBalance;
import com.posadvance.platform.inventory.internal.inventory.entity.InventoryMovement;
import com.posadvance.platform.inventory.internal.inventory.enums.MovementType;
import com.posadvance.platform.inventory.internal.inventory.repository.InventoryBalanceRepository;
import com.posadvance.platform.inventory.internal.inventory.repository.InventoryMovementRepository;
import com.posadvance.platform.catalog.api.dto.ProductSummaryDto;
import com.posadvance.platform.common.security.SecurityUtils;
import com.posadvance.platform.catalog.api.CatalogPermissions;
import com.posadvance.platform.product.api.enums.InventoryTrackingMode;
import com.posadvance.platform.inventory.internal.stock.dto.request.StockIssueItemRequest;
import com.posadvance.platform.inventory.internal.stock.dto.request.StockIssueRequest;
import com.posadvance.platform.inventory.internal.stock.dto.response.StockIssueItemResponse;
import com.posadvance.platform.inventory.internal.stock.dto.response.StockIssueResponse;
import com.posadvance.platform.inventory.internal.stock.entity.StockIssueItem;
import com.posadvance.platform.inventory.internal.stock.entity.StockIssueVoucher;
import com.posadvance.platform.inventory.internal.stock.enums.StockDocumentStatus;
import com.posadvance.platform.inventory.internal.stock.enums.StockIssueType;
import com.posadvance.platform.inventory.internal.stock.repository.StockIssueVoucherRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class StockIssueService {
    private org.springframework.beans.factory.ObjectProvider<com.posadvance.platform.product.api.ProductConfigurationApi> configurationsProvider;
    @org.springframework.beans.factory.annotation.Autowired public void configurations(org.springframework.beans.factory.ObjectProvider<com.posadvance.platform.product.api.ProductConfigurationApi> configurations){this.configurationsProvider=configurations;}


    private final StockIssueVoucherRepository voucherRepository;
    private final StockReceiptAccessPolicy accessPolicy;
    private final InventoryBalanceRepository balanceRepository;
    private final InventoryMovementRepository movementRepository;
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
    public StockIssueResponse createIssueVoucher(StockIssueRequest request) {
        String merchantId = SecurityUtils.getCurrentMerchantId();
        String storeId = request.getStoreId();
        accessPolicy.requireStore(merchantId, storeId, CatalogPermissions.STOCK_ISSUE_MANAGEMENT);
        String voucherNo = request.getVoucherNo();

        if (voucherRepository.existsByMerchantIdAndStoreIdAndVoucherNo(merchantId, storeId, voucherNo)) {
            throw new BusinessException("Số phiếu xuất '" + voucherNo + "' đã tồn tại tại chi nhánh này", HttpStatus.CONFLICT);
        }

        StockIssueVoucher voucher = StockIssueVoucher.builder()
                .merchantId(merchantId)
                .storeId(storeId)
                .voucherNo(voucherNo)
                .issueType(request.getIssueType())
                .status(StockDocumentStatus.DRAFT)
                .notes(request.getNotes())
                .createdByMembershipId(SecurityUtils.getCurrentMembershipId())
                .build();

        var pinned=new java.util.TreeMap<String,com.posadvance.platform.product.api.ProductConfigurationApi.Snapshot>();
        for(var product:request.getItems().stream().map(StockIssueItemRequest::getMerchantProductId).distinct().sorted().toList())pinned.put(product,configurations().pinCurrent(merchantId,storeId,product));
        for (StockIssueItemRequest itemReq : request.getItems()) {
            StockIssueItem item = StockIssueItem.builder()
                    .merchantProductId(itemReq.getMerchantProductId())
                    .quantityIssued(itemReq.getQuantityIssued())
                    .reason(itemReq.getReason())
                    .build();
            item.setConfigurationId(pinned.get(item.getMerchantProductId()).id());
            voucher.addItem(item);
        }

        StockIssueVoucher saved = voucherRepository.save(voucher);
        log.info("Merchant {} tạo phiếu xuất kho DRAFT {}", merchantId, saved.getVoucherNo());
        return mapToResponse(saved);
    }

    @Transactional
    public StockIssueResponse postIssueVoucher(String id) {
        String merchantId = SecurityUtils.getCurrentMerchantId();
        StockIssueVoucher voucher = voucherRepository.findByIdAndMerchantIdWithLock(id, merchantId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy phiếu xuất với ID: " + id));
        accessPolicy.requireStore(merchantId, voucher.getStoreId(), CatalogPermissions.STOCK_ISSUE_MANAGEMENT);

        if (voucher.getStatus() == StockDocumentStatus.POSTED) {
            throw new BusinessException("ISSUE_ALREADY_POSTED: Phiếu xuất đã được ghi sổ trước đó", HttpStatus.BAD_REQUEST);
        }

        if (voucher.getStatus() == StockDocumentStatus.CANCELLED) {
            throw new BusinessException("Không thể ghi sổ phiếu xuất đã bị hủy", HttpStatus.BAD_REQUEST);
        }

        MovementType movementType = mapIssueTypeToMovementType(voucher.getIssueType());
        LocalDateTime occurredAt = LocalDateTime.now();

        // Luồng này chỉ cập nhật số dư tổng; sản phẩm theo lô cần allocator riêng.
        var items = voucher.getItems().stream()
                .sorted(java.util.Comparator.comparing(StockIssueItem::getMerchantProductId)).toList();
        for (var item : items) {
            if (item.getConfigurationId() == null
                    || configurations().requirePinned(merchantId, voucher.getStoreId(),
                            item.getMerchantProductId(), item.getConfigurationId()).trackingMode()
                            != InventoryTrackingMode.TRACKED) {
                throw new BusinessException("STOCK_AGGREGATE_POSTING_CONFIGURATION_UNSUPPORTED", HttpStatus.CONFLICT);
            }
        }
        for (StockIssueItem item : items) {
            String productId = item.getMerchantProductId();
            InventoryBalance balance = balanceRepository.findByMerchantIdAndStoreIdAndMerchantProductId(merchantId, voucher.getStoreId(), productId)
                    .orElseThrow(() -> new BusinessException("INSUFFICIENT_STOCK: Sản phẩm " + productId + " không có tồn kho", HttpStatus.BAD_REQUEST));

            if (balance.getOnHandQty().compareTo(item.getQuantityIssued()) < 0) {
                throw new BusinessException("INSUFFICIENT_STOCK: Sản phẩm " + productId + " không đủ tồn kho để xuất (tồn: "
                        + balance.getOnHandQty() + ", xuất: " + item.getQuantityIssued() + ")", HttpStatus.BAD_REQUEST);
            }

            int rowsUpdated = balanceRepository.atomicDeductStock(balance.getId(), item.getQuantityIssued());
            if (rowsUpdated == 0) {
                throw new BusinessException("INSUFFICIENT_STOCK: Xung đột đồng thời khi xuất kho sản phẩm " + productId, HttpStatus.BAD_REQUEST);
            }

            String idempotencyKey = "ISSUE_" + voucher.getId() + "_" + item.getId();
            InventoryMovement movement = InventoryMovement.builder()
                    .merchantId(merchantId)
                    .storeId(voucher.getStoreId())
                    .merchantProductId(productId)
                    .movementType(movementType)
                    .quantityDelta(item.getQuantityIssued().negate())
                    .sourceType("STOCK_ISSUE")
                    .sourceId(voucher.getId())
                    .sourceLineId(item.getId()).configurationId(item.getConfigurationId())
                    .unitCost(balance.getAverageUnitCost())
                    .occurredAt(occurredAt)
                    .createdByMembershipId(SecurityUtils.getCurrentMembershipId())
                    .idempotencyKey(idempotencyKey)
                    .build();

            movementRepository.save(movement);
        }

        voucher.setStatus(StockDocumentStatus.POSTED);
        voucher.setPostedByMembershipId(SecurityUtils.getCurrentMembershipId());
        voucher.setPostedAt(occurredAt);
        StockIssueVoucher saved = voucherRepository.save(voucher);

        log.info("Phiếu xuất kho {} đã POSTED thành công", saved.getVoucherNo());
        return mapToResponse(saved);
    }

    @Transactional
    public StockIssueResponse cancelIssueVoucher(String id) {
        String merchantId = SecurityUtils.getCurrentMerchantId();
        StockIssueVoucher voucher = voucherRepository.findByIdAndMerchantIdWithLock(id, merchantId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy phiếu xuất với ID: " + id));
        accessPolicy.requireStore(merchantId, voucher.getStoreId(), CatalogPermissions.STOCK_ISSUE_MANAGEMENT);

        if (voucher.getStatus() == StockDocumentStatus.POSTED) {
            throw new BusinessException("Không thể hủy phiếu xuất đã POSTED. Vui lòng lập phiếu nhập điều chỉnh hoặc chứng từ đảo", HttpStatus.BAD_REQUEST);
        }

        voucher.setStatus(StockDocumentStatus.CANCELLED);
        StockIssueVoucher saved = voucherRepository.save(voucher);
        return mapToResponse(saved);
    }

    @Transactional(readOnly = true)
    public StockIssueResponse getVoucherById(String id) {
        String merchantId = SecurityUtils.getCurrentMerchantId();
        StockIssueVoucher voucher = voucherRepository.findByIdAndMerchantId(id, merchantId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy phiếu xuất với ID: " + id));
        accessPolicy.requireStore(merchantId, voucher.getStoreId(), CatalogPermissions.STOCK_DOCUMENT_HISTORY);
        return mapToResponse(voucher);
    }

    @Transactional(readOnly = true)
    public Page<StockIssueResponse> getVouchers(String storeId, Pageable pageable) {
        String merchantId = SecurityUtils.getCurrentMerchantId();
        storeId = accessPolicy.resolveReadStore(merchantId, storeId);
        Page<StockIssueVoucher> page;
        if (storeId != null && !storeId.isBlank()) {
            page = voucherRepository.findByMerchantIdAndStoreId(merchantId, storeId, pageable);
        } else {
            page = voucherRepository.findByMerchantId(merchantId, pageable);
        }

        List<StockIssueResponse> responses = page.getContent().stream()
                .map(this::mapToResponse)
                .collect(Collectors.toList());

        return new PageImpl<>(responses, pageable, page.getTotalElements());
    }

    private MovementType mapIssueTypeToMovementType(StockIssueType issueType) {
        return switch (issueType) {
            case DAMAGE -> MovementType.DAMAGE_OUT;
            case INTERNAL_USE -> MovementType.INTERNAL_USE;
            case SUPPLIER_RETURN -> MovementType.SUPPLIER_RETURN;
            case OTHER -> MovementType.OTHER_OUT;
        };
    }

    private StockIssueResponse mapToResponse(StockIssueVoucher voucher) {
        List<String> productIds = voucher.getItems().stream()
                .map(StockIssueItem::getMerchantProductId)
                .distinct()
                .collect(Collectors.toList());

        Map<String, ProductSummaryDto> productMap = catalogApi().getProductSummariesByIds(productIds);

        List<StockIssueItemResponse> itemResponses = voucher.getItems().stream()
                .map(item -> {
                    ProductSummaryDto product = productMap.get(item.getMerchantProductId());
                    return StockIssueItemResponse.builder()
                            .id(item.getId())
                            .merchantProductId(item.getMerchantProductId())
                            .productName(product != null ? product.name() : null)
                            .sku(product != null ? product.sku() : null)
                            .unitCode(product != null ? product.unitCode() : null)
                            .quantityIssued(item.getQuantityIssued())
                            .reason(item.getReason())
                            .createdAt(item.getCreatedAt())
                            .build();
                })
                .collect(Collectors.toList());

        return StockIssueResponse.builder()
                .id(voucher.getId())
                .merchantId(voucher.getMerchantId())
                .storeId(voucher.getStoreId())
                .voucherNo(voucher.getVoucherNo())
                .issueType(voucher.getIssueType())
                .status(voucher.getStatus())
                .notes(voucher.getNotes())
                .createdByMembershipId(voucher.getCreatedByMembershipId())
                .postedByMembershipId(voucher.getPostedByMembershipId())
                .postedAt(voucher.getPostedAt())
                .createdAt(voucher.getCreatedAt())
                .items(itemResponses)
                .build();
    }
}
