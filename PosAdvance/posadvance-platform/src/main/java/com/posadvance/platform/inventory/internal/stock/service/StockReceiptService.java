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
import com.posadvance.platform.inventory.internal.stock.entity.LotBalance;
import com.posadvance.platform.inventory.internal.stock.entity.StockLot;
import com.posadvance.platform.inventory.internal.stock.entity.StockReceipt;
import com.posadvance.platform.inventory.internal.stock.entity.StockReceiptItem;
import com.posadvance.platform.inventory.internal.stock.enums.StockDocumentStatus;
import com.posadvance.platform.inventory.internal.stock.enums.StockReceiptType;
import com.posadvance.platform.inventory.internal.stock.repository.LotBalanceRepository;
import com.posadvance.platform.inventory.internal.stock.repository.StockLotRepository;
import com.posadvance.platform.inventory.internal.stock.repository.StockReceiptRepository;
import com.posadvance.platform.product.api.ProductCatalogQueryApi;
import com.posadvance.platform.product.api.ProductUomQueryApi;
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
    private final ProductUomQueryApi productUom;
    private final StockLotRepository lotRepository;
    private final LotBalanceRepository lotBalanceRepository;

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
        // 6A-6a: snapshot don vi giao dich ngay khi tao phieu. Don vi trong
        // = don vi co so; cap (san pham, don vi) xac minh + khoa FOR SHARE
        // qua ProductUomQueryApi cua module Product, khong tu suy he so.
        var summaries = productUom.findSummariesByIds(merchantId, pinned.keySet());
        var unitKeys = new java.util.LinkedHashSet<ProductCatalogQueryApi.ProductUomKey>();
        for (StockReceiptItemRequest itemReq : request.getItems()) {
            unitKeys.add(new ProductCatalogQueryApi.ProductUomKey(
                    itemReq.getMerchantProductId(), receiptUnitCode(itemReq, summaries)));
        }
        var unitViews = productUom.validateProductUomForTransaction(merchantId, unitKeys);
        BigDecimal totalAmount = BigDecimal.ZERO;
        for (StockReceiptItemRequest itemReq : request.getItems()) {
            String unitCode = receiptUnitCode(itemReq, summaries);
            var view = unitViews.get(new ProductCatalogQueryApi.ProductUomKey(
                    itemReq.getMerchantProductId(), unitCode));
            if (view == null) {
                throw new BusinessException("RECEIPT_UNIT_INVALID", HttpStatus.BAD_REQUEST);
            }
            var snapshot = pinned.get(itemReq.getMerchantProductId());
            StockReceiptPlanner.requireLotExpiry(snapshot.pickingPolicy(), itemReq.getExpiryAt());
            var plan = StockReceiptPlanner.plan(snapshot.trackingMode(),
                    itemReq.getQuantityReceived(), itemReq.getUnitCost(), view.conversionFactor(),
                    itemReq.getLotCode(), itemReq.getManufacturedAt(), itemReq.getExpiryAt(),
                    receipt.getReceivedAt());
            BigDecimal lineTotal = itemReq.getQuantityReceived().multiply(itemReq.getUnitCost()).setScale(4, RoundingMode.HALF_UP);
            totalAmount = totalAmount.add(lineTotal);

            StockReceiptItem item = StockReceiptItem.builder()
                    .merchantProductId(itemReq.getMerchantProductId())
                    .quantityReceived(itemReq.getQuantityReceived())
                    .unitCost(itemReq.getUnitCost())
                    .lineTotal(lineTotal)
                    .notes(itemReq.getNotes())
                    .unitCode(view.uomCode())
                    .conversionRate(view.conversionFactor())
                    .baseUnitCode(view.baseUomCode())
                    .baseQuantity(plan.baseQuantity())
                    .lotCode(plan.lotTracked() ? itemReq.getLotCode().trim() : null)
                    .manufacturedAt(plan.lotTracked() ? itemReq.getManufacturedAt() : null)
                    .expiryAt(plan.lotTracked() ? itemReq.getExpiryAt() : null)
                    .build();
            item.setConfigurationId(snapshot.id());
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

        // 6A-6a: xac minh toan bo dong truoc khi ghi bat ky ton nao.
        // Dong lich su thieu snapshot don vi thi fail-closed, khong suy dien
        // quantityReceived la so co so; huy phieu nhap lai de co snapshot.
        var sortedItems = receipt.getItems().stream()
                .sorted(java.util.Comparator.comparing(StockReceiptItem::getMerchantProductId)
                        .thenComparing(item -> item.getLotCode() == null ? "" : item.getLotCode()))
                .toList();
        var plans = new java.util.IdentityHashMap<StockReceiptItem, StockReceiptPlanner.Plan>();
        for (StockReceiptItem item : sortedItems) {
            if (item.getUnitCode() == null || item.getConversionRate() == null
                    || item.getBaseUnitCode() == null || item.getBaseQuantity() == null) {
                throw new BusinessException("RECEIPT_SNAPSHOT_MISSING", HttpStatus.CONFLICT);
            }
            var trackingMode = item.getConfigurationId() != null
                    ? configurations().requirePinned(merchantId, receipt.getStoreId(),
                            item.getMerchantProductId(), item.getConfigurationId()).trackingMode()
                    : balanceService.resolveTrackingMode(merchantId, receipt.getStoreId(),
                            item.getMerchantProductId());
            var plan = StockReceiptPlanner.plan(trackingMode, item.getQuantityReceived(),
                    item.getUnitCost(), item.getConversionRate(), item.getLotCode(),
                    item.getManufacturedAt(), item.getExpiryAt(), occurredAt);
            if (plan.baseQuantity().compareTo(item.getBaseQuantity()) != 0) {
                throw new BusinessException("RECEIPT_SNAPSHOT_MISMATCH", HttpStatus.CONFLICT);
            }
            plans.put(item, plan);
        }

        var lotsByCode = new java.util.HashMap<String, StockLot>();
        for (StockReceiptItem item : sortedItems) {
            String productId = item.getMerchantProductId();
            var plan = plans.get(item);
            BigDecimal baseQty = plan.baseQuantity();
            BigDecimal baseUnitCost = plan.baseUnitCost();

            InventoryBalance balance = balanceService.getOrCreateBalance(merchantId, receipt.getStoreId(), productId);
            balance=balanceRepository.findForSaleUpdate(receipt.getStoreId(),productId).orElseThrow();
            configurationEntityManager.refresh(balance,jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);
            BigDecimal oldOnHand = balance.getOnHandQty();
            BigDecimal oldCost = balance.getAverageUnitCost();

            BigDecimal totalQty = oldOnHand.add(baseQty);
            if (totalQty.compareTo(BigDecimal.ZERO) > 0) {
                BigDecimal totalVal = (oldOnHand.multiply(oldCost)).add(baseQty.multiply(baseUnitCost));
                balance.setAverageUnitCost(totalVal.divide(totalQty, 4, RoundingMode.HALF_UP));
            }
            balance.setOnHandQty(totalQty);
            balanceRepository.save(balance);

            // Hang theo lo ghi ton lo cung transaction: ton tong = tong ton lo.
            String lotId = null;
            if (plan.lotTracked()) {
                lotId = postReceiptLot(receipt, item, plan, occurredAt, lotsByCode);
                item.setLotId(lotId);
            }

            String idempotencyKey = "RECEIPT_" + receipt.getId() + "_" + item.getId();
            InventoryMovement movement = InventoryMovement.builder()
                    .merchantId(merchantId)
                    .storeId(receipt.getStoreId())
                    .merchantProductId(productId)
                    .movementType(movementType)
                    .quantityDelta(baseQty)
                    .configurationId(item.getConfigurationId())
                    .sourceType("STOCK_RECEIPT")
                    .sourceId(receipt.getId())
                    .sourceLineId(item.getId())
                    .unitCost(baseUnitCost)
                    .occurredAt(occurredAt)
                    .createdByMembershipId(SecurityUtils.getCurrentMembershipId())
                    .idempotencyKey(idempotencyKey)
                    .unitCode(item.getUnitCode())
                    .transactionQuantity(item.getQuantityReceived())
                    .conversionRate(item.getConversionRate())
                    .baseUnitCode(item.getBaseUnitCode())
                    .lotId(lotId)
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

    private String receiptUnitCode(StockReceiptItemRequest itemReq,
                                   Map<String, ProductCatalogQueryApi.ProductSummaryView> summaries) {
        if (itemReq.getUnitCode() != null && !itemReq.getUnitCode().isBlank()) {
            return itemReq.getUnitCode().trim();
        }
        var summary = summaries.get(itemReq.getMerchantProductId());
        if (summary == null || summary.baseUomCode() == null || summary.baseUomCode().isBlank()) {
            throw new BusinessException("RECEIPT_PRODUCT_NOT_FOUND", HttpStatus.NOT_FOUND);
        }
        return summary.baseUomCode();
    }

    /**
     * Tao lo moi hoac cong vao lo cung ma tai cung Diem/san pham.
     * Lo cung ma phai khop Chuoi va han dung/ngay san xuat da khai (neu co);
     * lech chung cu thi dung, khong tron hai lo khac nhau thanh mot.
     */
    private String postReceiptLot(StockReceipt receipt, StockReceiptItem item,
                                  StockReceiptPlanner.Plan plan, LocalDateTime occurredAt,
                                  Map<String, StockLot> lotsByCode) {
        String cacheKey = item.getMerchantProductId() + "\n" + item.getLotCode();
        StockLot lot = lotsByCode.get(cacheKey);
        if (lot == null) {
            lot = lotRepository.findByStoreIdAndMerchantProductIdAndLotCode(
                    receipt.getStoreId(), item.getMerchantProductId(), item.getLotCode()).orElse(null);
        }
        if (lot != null) {
            if (!receipt.getMerchantId().equals(lot.getMerchantId())
                    || (item.getExpiryAt() != null && lot.getExpiryAt() != null
                            && !item.getExpiryAt().equals(lot.getExpiryAt()))
                    || (item.getManufacturedAt() != null && lot.getManufacturedAt() != null
                            && !item.getManufacturedAt().equals(lot.getManufacturedAt()))) {
                throw new BusinessException("RECEIPT_LOT_METADATA_CONFLICT", HttpStatus.CONFLICT);
            }
            LotBalance lotBalance = lotBalanceRepository.findByLotIdWithLock(lot.getLotId())
                    .orElseThrow(() -> new BusinessException(
                            "RECEIPT_LOT_BALANCE_MISSING", HttpStatus.CONFLICT));
            lotBalance.setOnHandQty(lotBalance.getOnHandQty().add(plan.baseQuantity()));
            lotBalanceRepository.save(lotBalance);
        } else {
            lot = StockLot.builder()
                    .lotId(UUID.randomUUID().toString())
                    .merchantId(receipt.getMerchantId())
                    .storeId(receipt.getStoreId())
                    .merchantProductId(item.getMerchantProductId())
                    .lotCode(item.getLotCode())
                    .receiptId(receipt.getId())
                    .receiptItemId(item.getId())
                    .supplierName(receipt.getSupplierName())
                    .receivedAt(occurredAt)
                    .manufacturedAt(item.getManufacturedAt())
                    .expiryAt(item.getExpiryAt())
                    .initialQty(plan.baseQuantity())
                    .unitCost(plan.baseUnitCost())
                    .status("ACTIVE")
                    .build();
            lot.setConfigurationId(item.getConfigurationId());
            lot = lotRepository.save(lot);
            LotBalance lotBalance = LotBalance.builder()
                    .lotBalanceId(UUID.randomUUID().toString())
                    .merchantId(receipt.getMerchantId())
                    .storeId(receipt.getStoreId())
                    .lotId(lot.getLotId())
                    .merchantProductId(item.getMerchantProductId())
                    .onHandQty(plan.baseQuantity())
                    .reservedQty(BigDecimal.ZERO)
                    .build();
            lotBalance.setConfigurationId(item.getConfigurationId());
            lotBalanceRepository.save(lotBalance);
        }
        lotsByCode.put(cacheKey, lot);
        return lot.getLotId();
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
                            .unitCode(item.getUnitCode() != null ? item.getUnitCode()
                                    : product != null ? product.unitCode() : null)
                            .quantityReceived(item.getQuantityReceived())
                            .unitCost(item.getUnitCost())
                            .lineTotal(item.getLineTotal())
                            .notes(item.getNotes())
                            .conversionRate(item.getConversionRate())
                            .baseUnitCode(item.getBaseUnitCode())
                            .baseQuantity(item.getBaseQuantity())
                            .lotId(item.getLotId())
                            .lotCode(item.getLotCode())
                            .expiryAt(item.getExpiryAt())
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
