package com.posadvance.platform.inventory.internal.stock.service;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.exception.ResourceNotFoundException;
import com.posadvance.platform.inventory.internal.inventory.entity.InventoryBalance;
import com.posadvance.platform.inventory.internal.inventory.entity.InventoryMovement;
import com.posadvance.platform.inventory.internal.inventory.enums.MovementType;
import com.posadvance.platform.inventory.internal.inventory.repository.InventoryBalanceRepository;
import com.posadvance.platform.inventory.internal.inventory.repository.InventoryMovementRepository;
import com.posadvance.platform.inventory.internal.inventory.service.InventoryBalanceService;
import com.posadvance.platform.catalog.api.CatalogPermissions;
import com.posadvance.platform.catalog.api.dto.ProductSummaryDto;
import com.posadvance.platform.common.security.SecurityUtils;
import com.posadvance.platform.inventory.internal.stock.dto.request.StockReceiptItemRequest;
import com.posadvance.platform.inventory.internal.stock.dto.request.StockReceiptRequest;
import com.posadvance.platform.inventory.internal.stock.dto.response.StockReceiptItemResponse;
import com.posadvance.platform.inventory.internal.stock.dto.response.StockReceiptResponse;
import com.posadvance.platform.inventory.internal.stock.entity.StockReceipt;
import com.posadvance.platform.inventory.internal.stock.entity.StockReceiptItem;
import com.posadvance.platform.inventory.internal.stock.enums.StockDocumentStatus;
import com.posadvance.platform.inventory.internal.stock.enums.StockReceiptType;
import com.posadvance.platform.inventory.internal.stock.repository.StockReceiptRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class StockReceiptService {
    private jakarta.persistence.EntityManager configurationEntityManager;
    private org.springframework.beans.factory.ObjectProvider<com.posadvance.platform.product.api.ProductConfigurationApi> configurationsProvider;
    @org.springframework.beans.factory.annotation.Autowired
    public void configurations(org.springframework.beans.factory.ObjectProvider<com.posadvance.platform.product.api.ProductConfigurationApi> configurations,jakarta.persistence.EntityManager em){this.configurationsProvider=configurations;this.configurationEntityManager=em;}


    private final StockReceiptRepository receiptRepository;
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

    private final StockReceiptAccessPolicy accessPolicy;

    @Transactional
    public StockReceiptResponse createReceipt(StockReceiptRequest request) {
        String merchantId = accessPolicy.currentActor().merchantId();
        String storeId = request.getStoreId();
        accessPolicy.requireStore(merchantId, storeId, CatalogPermissions.STOCK_RECEIPT_MANAGEMENT);
        String receiptNo = request.getReceiptNo();

        if (receiptRepository.existsByMerchantIdAndStoreIdAndReceiptNo(merchantId, storeId, receiptNo)) {
            throw new BusinessException("Số phiếu nhập '" + receiptNo + "' đã tồn tại tại chi nhánh này", HttpStatus.CONFLICT);
        }

        StockReceipt receipt = StockReceipt.builder()
                .merchantId(merchantId)
                .storeId(storeId)
                .receiptNo(receiptNo)
                .receiptType(request.getReceiptType())
                .supplierName(request.getSupplierName())
                .supplierTaxCode(request.getSupplierTaxCode())
                .supplierInvoiceNumber(request.getSupplierInvoiceNumber())
                .supplierInvoiceDate(request.getSupplierInvoiceDate())
                .status(StockDocumentStatus.DRAFT)
                .notes(request.getNotes())
                .createdByMembershipId(SecurityUtils.getCurrentMembershipId())
                .receivedAt(request.getReceivedAt() != null ? request.getReceivedAt() : LocalDateTime.now())
                .build();

        var pinned=new java.util.TreeMap<String,com.posadvance.platform.product.api.ProductConfigurationApi.Snapshot>();
        for(var product:request.getItems().stream().map(StockReceiptItemRequest::getMerchantProductId).distinct().sorted().toList())pinned.put(product,configurations().pinCurrent(merchantId,storeId,product));
        BigDecimal totalAmount = BigDecimal.ZERO;
        for (StockReceiptItemRequest itemReq : request.getItems()) {
            BigDecimal lineTotal = itemReq.getQuantityReceived().multiply(itemReq.getUnitCost()).setScale(4, RoundingMode.HALF_UP);
            totalAmount = totalAmount.add(lineTotal);

            StockReceiptItem item = StockReceiptItem.builder()
                    .merchantProductId(itemReq.getMerchantProductId())
                    .quantityReceived(itemReq.getQuantityReceived())
                    .unitCost(itemReq.getUnitCost())
                    .lineTotal(lineTotal)
                    .notes(itemReq.getNotes())
                    .build();
            item.setConfigurationId(pinned.get(item.getMerchantProductId()).id());
            receipt.addItem(item);
        }

        receipt.setTotalAmount(totalAmount);
        StockReceipt saved = receiptRepository.save(receipt);
        log.info("Merchant {} tạo phiếu nhập kho DRAFT {} thành công", merchantId, saved.getReceiptNo());
        return mapToResponse(saved);
    }

    @Transactional
    public StockReceiptResponse postReceipt(String id) {
        String merchantId = accessPolicy.currentActor().merchantId();
        StockReceipt receipt = receiptRepository.findByIdAndMerchantIdWithLock(id, merchantId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy phiếu nhập với ID: " + id));
        accessPolicy.requireStore(receipt.getMerchantId(), receipt.getStoreId(), CatalogPermissions.STOCK_RECEIPT_MANAGEMENT);

        if (receipt.getStatus() == StockDocumentStatus.POSTED) {
            throw new BusinessException("RECEIPT_ALREADY_POSTED: Phiếu nhập đã được ghi sổ trước đó", HttpStatus.BAD_REQUEST);
        }

        if (receipt.getStatus() == StockDocumentStatus.CANCELLED) {
            throw new BusinessException("Không thể ghi sổ phiếu nhập đã bị hủy", HttpStatus.BAD_REQUEST);
        }

        MovementType movementType = (receipt.getReceiptType() == StockReceiptType.OPENING_BALANCE)
                ? MovementType.OPENING_BALANCE
                : MovementType.RECEIPT;

        LocalDateTime occurredAt = receipt.getReceivedAt() != null ? receipt.getReceivedAt() : LocalDateTime.now();

        for(var item:receipt.getItems().stream().sorted(java.util.Comparator.comparing(StockReceiptItem::getMerchantProductId)).toList()){
            if(item.getConfigurationId()!=null)configurations().requirePinned(merchantId,receipt.getStoreId(),item.getMerchantProductId(),item.getConfigurationId());
        }
        for (StockReceiptItem item : receipt.getItems().stream().sorted(java.util.Comparator.comparing(StockReceiptItem::getMerchantProductId)).toList()) {
            String productId = item.getMerchantProductId();
            BigDecimal newQty = item.getQuantityReceived();
            BigDecimal newCost = item.getUnitCost();

            InventoryBalance balance = balanceService.getOrCreateBalance(merchantId, receipt.getStoreId(), productId);
            balance=balanceRepository.findForSaleUpdate(receipt.getStoreId(),productId).orElseThrow();
            configurationEntityManager.refresh(balance,jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);
            BigDecimal oldOnHand = balance.getOnHandQty();
            BigDecimal oldCost = balance.getAverageUnitCost();

            BigDecimal totalQty = oldOnHand.add(newQty);
            if (totalQty.compareTo(BigDecimal.ZERO) > 0) {
                BigDecimal totalVal = (oldOnHand.multiply(oldCost)).add(newQty.multiply(newCost));
                balance.setAverageUnitCost(totalVal.divide(totalQty, 4, RoundingMode.HALF_UP));
            }
            balance.setOnHandQty(totalQty);
            balanceRepository.save(balance);

            String idempotencyKey = "RECEIPT_" + receipt.getId() + "_" + item.getId();
            InventoryMovement movement = InventoryMovement.builder()
                    .merchantId(merchantId)
                    .storeId(receipt.getStoreId())
                    .merchantProductId(productId)
                    .movementType(movementType)
                    .quantityDelta(newQty)
                    .configurationId(item.getConfigurationId())
                    .sourceType("STOCK_RECEIPT")
                    .sourceId(receipt.getId())
                    .sourceLineId(item.getId())
                    .unitCost(newCost)
                    .occurredAt(occurredAt)
                    .createdByMembershipId(SecurityUtils.getCurrentMembershipId())
                    .idempotencyKey(idempotencyKey)
                    .build();

            movementRepository.save(movement);
        }

        receipt.setStatus(StockDocumentStatus.POSTED);
        receipt.setPostedByMembershipId(SecurityUtils.getCurrentMembershipId());
        receipt.setPostedAt(LocalDateTime.now());
        StockReceipt saved = receiptRepository.save(receipt);

        log.info("Phiếu nhập kho {} đã POSTED thành công bởi membership {}", saved.getReceiptNo(), saved.getPostedByMembershipId());
        return mapToResponse(saved);
    }

    @Transactional
    public StockReceiptResponse cancelReceipt(String id) {
        String merchantId = accessPolicy.currentActor().merchantId();
        StockReceipt receipt = receiptRepository.findByIdAndMerchantIdWithLock(id, merchantId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy phiếu nhập với ID: " + id));
        accessPolicy.requireStore(receipt.getMerchantId(), receipt.getStoreId(), CatalogPermissions.STOCK_RECEIPT_MANAGEMENT);

        if (receipt.getStatus() == StockDocumentStatus.POSTED) {
            throw new BusinessException("Không thể hủy phiếu nhập đã POSTED. Vui lòng lập phiếu xuất điều chỉnh hoặc chứng từ đảo", HttpStatus.BAD_REQUEST);
        }

        receipt.setStatus(StockDocumentStatus.CANCELLED);
        StockReceipt saved = receiptRepository.save(receipt);
        log.info("Phiếu nhập kho {} đã được hủy", saved.getReceiptNo());
        return mapToResponse(saved);
    }

    @Transactional(readOnly = true)
    public StockReceiptResponse getReceiptByNumber(String storeId, String receiptNo) {
        String merchantId = accessPolicy.currentActor().merchantId();
        accessPolicy.requireStore(merchantId, storeId, CatalogPermissions.STOCK_DOCUMENT_HISTORY);
        StockReceipt receipt = receiptRepository.findByMerchantIdAndStoreIdAndReceiptNo(merchantId, storeId, receiptNo)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy phiếu nhập"));
        return mapToResponse(receipt);
    }

    @Transactional(readOnly = true)
    public StockReceiptResponse getReceiptById(String id) {
        String merchantId = accessPolicy.currentActor().merchantId();
        StockReceipt receipt = receiptRepository.findByIdAndMerchantId(id, merchantId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy phiếu nhập với ID: " + id));
        accessPolicy.requireStore(receipt.getMerchantId(), receipt.getStoreId(), CatalogPermissions.STOCK_DOCUMENT_HISTORY);
        return mapToResponse(receipt);
    }

    @Transactional(readOnly = true)
    public Page<StockReceiptResponse> getReceipts(String storeId, Pageable pageable) {
        String merchantId = accessPolicy.currentActor().merchantId();
        storeId = accessPolicy.resolveReadStore(merchantId, storeId);
        Page<StockReceipt> page;
        if (storeId != null && !storeId.isBlank()) {
            page = receiptRepository.findByMerchantIdAndStoreId(merchantId, storeId, pageable);
        } else {
            page = receiptRepository.findByMerchantId(merchantId, pageable);
        }

        List<StockReceiptResponse> responses = page.getContent().stream()
                .map(this::mapToResponse)
                .collect(Collectors.toList());

        return new PageImpl<>(responses, pageable, page.getTotalElements());
    }

    private StockReceiptResponse mapToResponse(StockReceipt receipt) {
        List<String> productIds = receipt.getItems().stream()
                .map(StockReceiptItem::getMerchantProductId)
                .distinct()
                .collect(Collectors.toList());

        Map<String, ProductSummaryDto> productMap = catalogApi().getProductSummariesByIds(productIds);

        List<StockReceiptItemResponse> itemResponses = receipt.getItems().stream()
                .map(item -> {
                    ProductSummaryDto product = productMap.get(item.getMerchantProductId());
                    return StockReceiptItemResponse.builder()
                            .id(item.getId())
                            .merchantProductId(item.getMerchantProductId())
                            .productName(product != null ? product.name() : null)
                            .sku(product != null ? product.sku() : null)
                            .unitCode(product != null ? product.unitCode() : null)
                            .quantityReceived(item.getQuantityReceived())
                            .unitCost(item.getUnitCost())
                            .lineTotal(item.getLineTotal())
                            .notes(item.getNotes())
                            .createdAt(item.getCreatedAt())
                            .build();
                })
                .collect(Collectors.toList());

        return StockReceiptResponse.builder()
                .id(receipt.getId())
                .merchantId(receipt.getMerchantId())
                .storeId(receipt.getStoreId())
                .receiptNo(receipt.getReceiptNo())
                .receiptType(receipt.getReceiptType())
                .supplierName(receipt.getSupplierName())
                .supplierTaxCode(receipt.getSupplierTaxCode())
                .supplierInvoiceNumber(receipt.getSupplierInvoiceNumber())
                .supplierInvoiceDate(receipt.getSupplierInvoiceDate())
                .status(receipt.getStatus())
                .totalAmount(receipt.getTotalAmount())
                .notes(receipt.getNotes())
                .createdByMembershipId(receipt.getCreatedByMembershipId())
                .postedByMembershipId(receipt.getPostedByMembershipId())
                .receivedAt(receipt.getReceivedAt())
                .postedAt(receipt.getPostedAt())
                .createdAt(receipt.getCreatedAt())
                .items(itemResponses)
                .build();
    }
}
