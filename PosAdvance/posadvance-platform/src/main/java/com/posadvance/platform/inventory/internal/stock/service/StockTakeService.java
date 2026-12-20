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
import com.posadvance.platform.inventory.internal.stock.entity.LotBalance;
import com.posadvance.platform.inventory.internal.stock.entity.StockLot;
import com.posadvance.platform.inventory.internal.stock.entity.StockTakeAdjustment;
import com.posadvance.platform.inventory.internal.stock.entity.StockTakeAdjustmentItem;
import com.posadvance.platform.inventory.internal.stock.enums.StockDocumentStatus;
import com.posadvance.platform.inventory.internal.stock.repository.LotBalanceRepository;
import com.posadvance.platform.inventory.internal.stock.repository.StockLotRepository;
import com.posadvance.platform.inventory.internal.stock.repository.StockTakeAdjustmentRepository;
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
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class StockTakeService {
    private org.springframework.beans.factory.ObjectProvider<com.posadvance.platform.product.api.ProductConfigurationApi> configurationsProvider;
    @org.springframework.beans.factory.annotation.Autowired public void configurations(org.springframework.beans.factory.ObjectProvider<com.posadvance.platform.product.api.ProductConfigurationApi> configurations){this.configurationsProvider=configurations;}


    // 6A-6c: setter injection de khong doi constructor hien huu (test cu).
    private ProductUomQueryApi productUom;
    private StockLotRepository lotRepository;
    private LotBalanceRepository lotBalanceRepository;
    @org.springframework.beans.factory.annotation.Autowired
    public void stockIssueTakeBeans(ProductUomQueryApi productUom,
                                    StockLotRepository lotRepository,
                                    LotBalanceRepository lotBalanceRepository) {
        this.productUom = productUom;
        this.lotRepository = lotRepository;
        this.lotBalanceRepository = lotBalanceRepository;
    }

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
        // 6A-6c: actualQuantity khai theo don vi giao dich; ba cot quantity
        // luu so co so. Chi dinh lotCode thi so he thong la ton cua dung lo.
        var summaries = productUom.findSummariesByIds(merchantId, pinned.keySet());
        var unitKeys = new java.util.LinkedHashSet<ProductCatalogQueryApi.ProductUomKey>();
        for (StockTakeItemRequest itemReq : request.getItems()) {
            unitKeys.add(new ProductCatalogQueryApi.ProductUomKey(
                    itemReq.getMerchantProductId(), takeUnitCode(itemReq, summaries)));
        }
        var unitViews = productUom.validateProductUomForTransaction(merchantId, unitKeys);
        var seenLines = new java.util.HashSet<String>();
        for (StockTakeItemRequest itemReq : request.getItems()) {
            String productId = itemReq.getMerchantProductId();
            String unitCode = takeUnitCode(itemReq, summaries);
            var view = unitViews.get(new ProductCatalogQueryApi.ProductUomKey(productId, unitCode));
            if (view == null) {
                throw new BusinessException("STOCK_TAKE_UNIT_INVALID", HttpStatus.BAD_REQUEST);
            }
            var snapshot = pinned.get(productId);
            var plan = StockIssueTakePlanner.planTake(snapshot.trackingMode(),
                    itemReq.getActualQuantity(), view.conversionFactor(), itemReq.getLotCode());
            if (plan.lotTracked()) {
                StockIssueTakePlanner.requirePickingPolicy("STOCK_TAKE", snapshot.pickingPolicy());
            }
            String lotCode = plan.lotTracked() && itemReq.getLotCode() != null
                    && !itemReq.getLotCode().isBlank() ? itemReq.getLotCode().trim() : null;
            if (!seenLines.add(productId + "|" + (lotCode == null ? "" : lotCode))) {
                throw new BusinessException("STOCK_TAKE_DUPLICATE_LINE", HttpStatus.CONFLICT);
            }
            String lotId = null;
            BigDecimal systemQty;
            if (lotCode != null) {
                StockLot lot = lotRepository
                        .findByStoreIdAndMerchantProductIdAndLotCode(storeId, productId, lotCode)
                        .filter(candidate -> merchantId.equals(candidate.getMerchantId()))
                        .orElseThrow(() -> new BusinessException(
                                "STOCK_TAKE_LOT_NOT_FOUND", HttpStatus.NOT_FOUND));
                lotId = lot.getLotId();
                systemQty = lotBalanceRepository.findByLotId(lotId)
                        .map(LotBalance::getOnHandQty).orElse(BigDecimal.ZERO);
            } else {
                systemQty = balanceRepository
                        .findByMerchantIdAndStoreIdAndMerchantProductId(merchantId, storeId, productId)
                        .map(InventoryBalance::getOnHandQty).orElse(BigDecimal.ZERO);
            }
            BigDecimal actualBaseQty = plan.baseQuantity();
            StockTakeAdjustmentItem item = StockTakeAdjustmentItem.builder()
                    .merchantProductId(productId)
                    .systemQuantity(systemQty)
                    .actualQuantity(actualBaseQty)
                    .differenceQuantity(actualBaseQty.subtract(systemQty))
                    .reason(itemReq.getReason())
                    .unitCode(view.uomCode())
                    .conversionRate(view.conversionFactor())
                    .baseUnitCode(view.baseUomCode())
                    .lotId(lotId)
                    .lotCode(lotCode)
                    .build();
            item.setConfigurationId(snapshot.id());
            adjustment.addItem(item);
        }

        StockTakeAdjustment saved = adjustmentRepository.save(adjustment);
        log.info("Merchant {} tạo phiếu kiểm kê DRAFT {}", merchantId, saved.getAdjustmentNo());
        return mapToResponse(saved);
    }

    /** Duyet 1 cap (Owner decision Dot 6): DRAFT -> APPROVED, chua ghi ton. */
    @Transactional
    public StockTakeResponse approveStockTake(String id) {
        String merchantId = SecurityUtils.getCurrentMerchantId();
        StockTakeAdjustment adjustment = adjustmentRepository.findByIdAndMerchantIdWithLock(id, merchantId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy phiếu kiểm kê với ID: " + id));
        accessPolicy.requireStore(merchantId, adjustment.getStoreId(), CatalogPermissions.STOCKTAKE_MANAGEMENT);
        if (adjustment.getStatus() != StockDocumentStatus.DRAFT) {
            throw new BusinessException("STOCK_TAKE_NOT_DRAFT", HttpStatus.CONFLICT);
        }
        adjustment.setStatus(StockDocumentStatus.APPROVED);
        adjustment.setApprovedByMembershipId(SecurityUtils.getCurrentMembershipId());
        adjustment.setApprovedAt(LocalDateTime.now());
        return mapToResponse(adjustmentRepository.save(adjustment));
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
        if (adjustment.getStatus() != StockDocumentStatus.APPROVED) {
            throw new BusinessException("STOCK_TAKE_APPROVAL_REQUIRED", HttpStatus.CONFLICT);
        }
        LocalDateTime occurredAt = LocalDateTime.now();
        var items = adjustment.getItems().stream()
                .sorted(java.util.Comparator.comparing(StockTakeAdjustmentItem::getMerchantProductId)).toList();
        if (items.stream().map(item -> item.getMerchantProductId() + "|"
                        + (item.getLotCode() == null ? "" : item.getLotCode())).distinct().count()
                != items.size()) {
            throw new BusinessException("STOCK_TAKE_DUPLICATE_LINE", HttpStatus.CONFLICT);
        }

        // Xac minh snapshot + ke hoach truoc khi ghi ton.
        Map<String, LinePlan> plans = new HashMap<>();
        for (var item : items) {
            if (item.getUnitCode() == null || item.getConversionRate() == null
                    || item.getBaseUnitCode() == null || item.getConfigurationId() == null) {
                throw new BusinessException("STOCK_TAKE_SNAPSHOT_MISSING", HttpStatus.CONFLICT);
            }
            var config = configurations().requirePinned(merchantId, adjustment.getStoreId(),
                    item.getMerchantProductId(), item.getConfigurationId());
            if (!config.unitCode().equals(item.getBaseUnitCode())) {
                throw new BusinessException("STOCK_TAKE_CONFIGURATION_CONVERSION_REQUIRED", HttpStatus.CONFLICT);
            }
            // actualQuantity da la so co so: quy doi nguoc chi de kiem tra
            // che do theo doi/lo, khong nhan he so lan hai.
            var plan = StockIssueTakePlanner.planTake(config.trackingMode(),
                    item.getActualQuantity(), BigDecimal.ONE, item.getLotCode());
            if (plan.lotTracked()) {
                StockIssueTakePlanner.requirePickingPolicy("STOCK_TAKE", config.pickingPolicy());
                if (item.getDifferenceQuantity().signum() > 0 && item.getLotCode() == null) {
                    throw new BusinessException("STOCK_TAKE_LOT_REQUIRED_FOR_INCREASE", HttpStatus.CONFLICT);
                }
            }
            plans.put(item.getId(), new LinePlan(plan, config));
        }

        // Khoa ton tong theo product, sau do ton lo theo lotId.
        Map<String, InventoryBalance> balances = new TreeMap<>();
        for (String productId : items.stream().map(StockTakeAdjustmentItem::getMerchantProductId)
                .collect(Collectors.toCollection(TreeSet::new))) {
            balanceService.getOrCreateBalance(merchantId, adjustment.getStoreId(), productId);
            InventoryBalance balance = balanceRepository
                    .findForSaleUpdate(adjustment.getStoreId(), productId)
                    .orElseThrow(() -> new BusinessException("STOCK_TAKE_BALANCE_MISSING", HttpStatus.CONFLICT));
            if (!merchantId.equals(balance.getMerchantId())
                    || !adjustment.getStoreId().equals(balance.getStoreId())) {
                throw new BusinessException("STOCK_RECEIPT_ACCESS_DENIED", HttpStatus.FORBIDDEN);
            }
            balances.put(productId, balance);
        }
        Map<String, List<StockLot>> lotsByProduct = new HashMap<>();
        Map<String, StockLot> lotsById = new TreeMap<>();
        for (var item : items) {
            if (!plans.get(item.getId()).plan().lotTracked()
                    || lotsByProduct.containsKey(item.getMerchantProductId())) continue;
            List<StockLot> lots = lotRepository.findByStoreIdAndMerchantProductId(
                    adjustment.getStoreId(), item.getMerchantProductId()).stream()
                    .filter(lot -> merchantId.equals(lot.getMerchantId())).toList();
            lotsByProduct.put(item.getMerchantProductId(), lots);
            lots.forEach(lot -> lotsById.put(lot.getLotId(), lot));
        }
        Map<String, LotBalance> lotBalances = new TreeMap<>();
        Map<String, BigDecimal> availableByLot = new HashMap<>();
        for (String lotId : lotsById.keySet()) {
            LotBalance lotBalance = lotBalanceRepository.findByLotIdWithLock(lotId).orElse(null);
            if (lotBalance == null) continue;
            if (!merchantId.equals(lotBalance.getMerchantId())
                    || !adjustment.getStoreId().equals(lotBalance.getStoreId())
                    || lotBalance.getOnHandQty() == null || lotBalance.getReservedQty() == null
                    || lotBalance.getOnHandQty().compareTo(lotBalance.getReservedQty()) < 0) {
                throw new BusinessException("STOCK_TAKE_LOT_BALANCE_INVALID", HttpStatus.CONFLICT);
            }
            lotBalances.put(lotId, lotBalance);
            availableByLot.put(lotId, lotBalance.getOnHandQty().subtract(lotBalance.getReservedQty()));
        }

        // Ton hien tai phai khop so he thong luc lap phieu (theo lo hoac tong),
        // neu khong phieu da cu: huy va kiem lai, khong ghi chenh lech sai.
        for (var item : items) {
            BigDecimal current;
            if (item.getLotCode() != null) {
                StockLot lot = lotsByProduct.getOrDefault(item.getMerchantProductId(), List.of())
                        .stream().filter(candidate -> item.getLotCode().equals(candidate.getLotCode()))
                        .findFirst().orElseThrow(() -> new BusinessException(
                                "STOCK_TAKE_LOT_NOT_FOUND", HttpStatus.NOT_FOUND));
                item.setLotId(lot.getLotId());
                LotBalance lotBalance = lotBalances.get(lot.getLotId());
                current = lotBalance == null ? BigDecimal.ZERO : lotBalance.getOnHandQty();
            } else {
                current = balances.get(item.getMerchantProductId()).getOnHandQty();
            }
            if (current.compareTo(item.getSystemQuantity()) != 0) {
                throw new BusinessException("STOCK_TAKE_BALANCE_CHANGED", HttpStatus.CONFLICT);
            }
        }

        // Ke hoach phan bo giam theo lo truoc khi ghi.
        Map<String, List<StockIssueTakePlanner.LotAllocation>> allocationsByItem = new HashMap<>();
        for (var item : items) {
            LinePlan line = plans.get(item.getId());
            BigDecimal diff = item.getDifferenceQuantity();
            if (!line.plan().lotTracked() || diff.signum() >= 0) {
                allocationsByItem.put(item.getId(), List.of());
                continue;
            }
            List<StockIssueTakePlanner.LotCandidate> candidates = new ArrayList<>();
            for (StockLot lot : lotsByProduct.getOrDefault(item.getMerchantProductId(), List.of())) {
                if (lot.getConfigurationId() != null) {
                    var origin = configurations().historical(merchantId, adjustment.getStoreId(),
                            item.getMerchantProductId(), lot.getConfigurationId());
                    if (origin.trackingMode() != line.config().trackingMode()
                            || !origin.unitCode().equals(line.config().unitCode())) continue;
                }
                candidates.add(new StockIssueTakePlanner.LotCandidate(
                        lot.getLotId(), lot.getLotCode(), lot.getStatus(),
                        availableByLot.getOrDefault(lot.getLotId(), BigDecimal.ZERO),
                        lot.getUnitCost(), lot.getExpiryAt(), lot.getReceivedAt()));
            }
            var allocations = StockIssueTakePlanner.allocateDecrease("STOCK_TAKE", candidates,
                    line.config().pickingPolicy(), diff.abs(), item.getLotCode());
            allocations.forEach(a -> availableByLot.merge(
                    a.lot().lotId(), a.baseQuantity(), BigDecimal::subtract));
            allocationsByItem.put(item.getId(), allocations);
        }
        // Hang TRACKED giam khong lay phan POS dang giu HELD.
        for (var item : items) {
            if (plans.get(item.getId()).plan().lotTracked()
                    || item.getDifferenceQuantity().signum() >= 0) continue;
            BigDecimal reserved = balanceRepository.activeReservedQuantity(
                    merchantId, adjustment.getStoreId(), item.getMerchantProductId());
            if (reserved == null || reserved.signum() < 0
                    || balances.get(item.getMerchantProductId()).getOnHandQty()
                            .subtract(reserved).compareTo(item.getDifferenceQuantity().abs()) < 0) {
                throw new BusinessException("STOCK_TAKE_INSUFFICIENT_AVAILABLE", HttpStatus.CONFLICT);
            }
        }

        for (var item : items) {
            BigDecimal diff = item.getDifferenceQuantity();
            if (diff.signum() == 0) continue;
            InventoryBalance balance = balances.get(item.getMerchantProductId());
            LinePlan line = plans.get(item.getId());
            if (diff.signum() > 0) {
                BigDecimal cost = balance.getAverageUnitCost();
                String lotId = null;
                if (line.plan().lotTracked()) {
                    StockLot lot = lotsById.get(item.getLotId());
                    LotBalance lotBalance = lotBalances.get(item.getLotId());
                    if (lot == null || lotBalance == null) {
                        throw new BusinessException("STOCK_TAKE_LOT_BALANCE_MISSING", HttpStatus.CONFLICT);
                    }
                    lotBalance.setOnHandQty(lotBalance.getOnHandQty().add(diff));
                    lotBalanceRepository.save(lotBalance);
                    cost = lot.getUnitCost();
                    lotId = lot.getLotId();
                }
                BigDecimal oldQty = balance.getOnHandQty();
                BigDecimal total = oldQty.add(diff);
                if (total.signum() > 0 && cost != null) {
                    balance.setAverageUnitCost(oldQty.multiply(balance.getAverageUnitCost())
                            .add(diff.multiply(cost)).divide(total, 4, RoundingMode.HALF_UP));
                }
                balance.setOnHandQty(total);
                balanceRepository.save(balance);
                movementRepository.save(InventoryMovement.builder()
                        .merchantId(merchantId).storeId(adjustment.getStoreId())
                        .merchantProductId(item.getMerchantProductId())
                        .configurationId(item.getConfigurationId())
                        .movementType(MovementType.ADJUSTMENT_IN)
                        .quantityDelta(diff)
                        .sourceType("STOCK_TAKE").sourceId(adjustment.getId())
                        .sourceLineId(item.getId()).unitCost(cost)
                        .occurredAt(occurredAt)
                        .createdByMembershipId(SecurityUtils.getCurrentMembershipId())
                        .idempotencyKey("STOCKTAKE_IN_" + adjustment.getId() + "_" + item.getId())
                        .unitCode(item.getUnitCode())
                        .transactionQuantity(diff.divide(item.getConversionRate(), 4, RoundingMode.HALF_UP))
                        .conversionRate(item.getConversionRate())
                        .baseUnitCode(item.getBaseUnitCode()).lotId(lotId)
                        .build());
            } else if (line.plan().lotTracked()) {
                balance.setOnHandQty(balance.getOnHandQty().add(diff));
                balanceRepository.save(balance);
                for (var allocation : allocationsByItem.get(item.getId())) {
                    LotBalance lotBalance = lotBalances.get(allocation.lot().lotId());
                    lotBalance.setOnHandQty(lotBalance.getOnHandQty().subtract(allocation.baseQuantity()));
                    lotBalanceRepository.save(lotBalance);
                    movementRepository.save(InventoryMovement.builder()
                            .merchantId(merchantId).storeId(adjustment.getStoreId())
                            .merchantProductId(item.getMerchantProductId())
                            .configurationId(item.getConfigurationId())
                            .movementType(MovementType.ADJUSTMENT_OUT)
                            .quantityDelta(allocation.baseQuantity().negate())
                            .sourceType("STOCK_TAKE").sourceId(adjustment.getId())
                            .sourceLineId(item.getId()).unitCost(allocation.lot().unitCost())
                            .occurredAt(occurredAt)
                            .createdByMembershipId(SecurityUtils.getCurrentMembershipId())
                            .idempotencyKey("STOCKTAKE_OUT_" + adjustment.getId() + "_" + item.getId()
                                    + "_" + allocation.lot().lotId())
                            .unitCode(item.getUnitCode())
                            .transactionQuantity(allocation.baseQuantity()
                                    .divide(item.getConversionRate(), 4, RoundingMode.HALF_UP).negate())
                            .conversionRate(item.getConversionRate())
                            .baseUnitCode(item.getBaseUnitCode())
                            .lotId(allocation.lot().lotId())
                            .build());
                }
            } else {
                balance.setOnHandQty(balance.getOnHandQty().add(diff));
                balanceRepository.save(balance);
                movementRepository.save(InventoryMovement.builder()
                        .merchantId(merchantId).storeId(adjustment.getStoreId())
                        .merchantProductId(item.getMerchantProductId())
                        .configurationId(item.getConfigurationId())
                        .movementType(MovementType.ADJUSTMENT_OUT)
                        .quantityDelta(diff)
                        .sourceType("STOCK_TAKE").sourceId(adjustment.getId())
                        .sourceLineId(item.getId()).unitCost(balance.getAverageUnitCost())
                        .occurredAt(occurredAt)
                        .createdByMembershipId(SecurityUtils.getCurrentMembershipId())
                        .idempotencyKey("STOCKTAKE_OUT_" + adjustment.getId() + "_" + item.getId())
                        .unitCode(item.getUnitCode())
                        .transactionQuantity(diff.divide(item.getConversionRate(), 4, RoundingMode.HALF_UP))
                        .conversionRate(item.getConversionRate())
                        .baseUnitCode(item.getBaseUnitCode())
                        .build());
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

    private record LinePlan(StockIssueTakePlanner.Plan plan,
                            com.posadvance.platform.product.api.ProductConfigurationApi.Snapshot config) {
    }

    private String takeUnitCode(StockTakeItemRequest itemReq,
                                Map<String, ProductCatalogQueryApi.ProductSummaryView> summaries) {
        if (itemReq.getUnitCode() != null && !itemReq.getUnitCode().isBlank()) {
            return itemReq.getUnitCode().trim();
        }
        var summary = summaries.get(itemReq.getMerchantProductId());
        if (summary == null || summary.baseUomCode() == null || summary.baseUomCode().isBlank()) {
            throw new BusinessException("STOCK_TAKE_PRODUCT_NOT_FOUND", HttpStatus.NOT_FOUND);
        }
        return summary.baseUomCode();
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
                            .unitCode(item.getUnitCode() != null ? item.getUnitCode()
                                    : product != null ? product.unitCode() : null)
                            .systemQuantity(item.getSystemQuantity())
                            .actualQuantity(item.getActualQuantity())
                            .differenceQuantity(item.getDifferenceQuantity())
                            .reason(item.getReason())
                            .conversionRate(item.getConversionRate())
                            .baseUnitCode(item.getBaseUnitCode())
                            .lotId(item.getLotId())
                            .lotCode(item.getLotCode())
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
                .approvedByMembershipId(adjustment.getApprovedByMembershipId())
                .approvedAt(adjustment.getApprovedAt())
                .postedByMembershipId(adjustment.getPostedByMembershipId())
                .postedAt(adjustment.getPostedAt())
                .createdAt(adjustment.getCreatedAt())
                .items(itemResponses)
                .build();
    }
}
