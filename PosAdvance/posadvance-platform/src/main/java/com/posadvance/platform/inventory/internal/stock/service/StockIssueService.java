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
import com.posadvance.platform.inventory.internal.stock.entity.LotBalance;
import com.posadvance.platform.inventory.internal.stock.entity.StockIssueVoucher;
import com.posadvance.platform.inventory.internal.stock.entity.StockLot;
import com.posadvance.platform.inventory.internal.stock.enums.StockDocumentStatus;
import com.posadvance.platform.inventory.internal.stock.enums.StockIssueType;
import com.posadvance.platform.inventory.internal.stock.repository.LotBalanceRepository;
import com.posadvance.platform.inventory.internal.stock.repository.StockIssueVoucherRepository;
import com.posadvance.platform.inventory.internal.stock.repository.StockLotRepository;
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
public class StockIssueService {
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
        // 6A-6c: snapshot don vi giao dich ngay khi tao phieu (trong = co so),
        // cap (san pham, don vi) khoa FOR SHARE qua ProductUomQueryApi.
        var summaries = productUom.findSummariesByIds(merchantId, pinned.keySet());
        var unitKeys = new java.util.LinkedHashSet<ProductCatalogQueryApi.ProductUomKey>();
        for (StockIssueItemRequest itemReq : request.getItems()) {
            unitKeys.add(new ProductCatalogQueryApi.ProductUomKey(
                    itemReq.getMerchantProductId(), issueUnitCode(itemReq, summaries)));
        }
        var unitViews = productUom.validateProductUomForTransaction(merchantId, unitKeys);
        for (StockIssueItemRequest itemReq : request.getItems()) {
            String unitCode = issueUnitCode(itemReq, summaries);
            var view = unitViews.get(new ProductCatalogQueryApi.ProductUomKey(
                    itemReq.getMerchantProductId(), unitCode));
            if (view == null) {
                throw new BusinessException("ISSUE_UNIT_INVALID", HttpStatus.BAD_REQUEST);
            }
            var snapshot = pinned.get(itemReq.getMerchantProductId());
            var plan = StockIssueTakePlanner.planIssue(snapshot.trackingMode(),
                    itemReq.getQuantityIssued(), view.conversionFactor(), itemReq.getLotCode());
            if (plan.lotTracked()) {
                StockIssueTakePlanner.requirePickingPolicy("ISSUE", snapshot.pickingPolicy());
            }
            StockIssueItem item = StockIssueItem.builder()
                    .merchantProductId(itemReq.getMerchantProductId())
                    .quantityIssued(itemReq.getQuantityIssued())
                    .reason(itemReq.getReason())
                    .unitCode(view.uomCode())
                    .conversionRate(view.conversionFactor())
                    .baseUnitCode(view.baseUomCode())
                    .baseQuantity(plan.baseQuantity())
                    .lotCode(plan.lotTracked() && itemReq.getLotCode() != null
                            && !itemReq.getLotCode().isBlank() ? itemReq.getLotCode().trim() : null)
                    .build();
            item.setConfigurationId(snapshot.id());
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
        var items = voucher.getItems().stream()
                .sorted(java.util.Comparator.comparing(StockIssueItem::getMerchantProductId)).toList();

        // 6A-6c: xac minh snapshot + lap ke hoach toan phieu truoc khi tru ton.
        Map<String, LinePlan> plans = new HashMap<>();
        Map<String, BigDecimal> demandByProduct = new TreeMap<>();
        for (var item : items) {
            if (item.getUnitCode() == null || item.getConversionRate() == null
                    || item.getBaseUnitCode() == null || item.getBaseQuantity() == null
                    || item.getConfigurationId() == null) {
                throw new BusinessException("ISSUE_SNAPSHOT_MISSING", HttpStatus.CONFLICT);
            }
            var config = configurations().requirePinned(merchantId, voucher.getStoreId(),
                    item.getMerchantProductId(), item.getConfigurationId());
            if (!config.unitCode().equals(item.getBaseUnitCode())) {
                throw new BusinessException("ISSUE_CONFIGURATION_CONVERSION_REQUIRED", HttpStatus.CONFLICT);
            }
            var plan = StockIssueTakePlanner.planIssue(config.trackingMode(),
                    item.getQuantityIssued(), item.getConversionRate(), item.getLotCode());
            if (plan.baseQuantity().compareTo(item.getBaseQuantity()) != 0) {
                throw new BusinessException("ISSUE_SNAPSHOT_MISMATCH", HttpStatus.CONFLICT);
            }
            if (plan.lotTracked()) {
                StockIssueTakePlanner.requirePickingPolicy("ISSUE", config.pickingPolicy());
            }
            plans.put(item.getId(), new LinePlan(plan, config));
            demandByProduct.merge(item.getMerchantProductId(), plan.baseQuantity(), BigDecimal::add);
        }

        // Khoa ton tong theo product, sau do ton lo theo lotId (thu tu toan cuc).
        Map<String, InventoryBalance> balances = new TreeMap<>();
        for (String productId : demandByProduct.keySet()) {
            InventoryBalance balance = balanceRepository.findForSaleUpdate(voucher.getStoreId(), productId)
                    .orElseThrow(() -> new BusinessException(
                            "INSUFFICIENT_STOCK: Sản phẩm " + productId + " không có tồn kho",
                            HttpStatus.BAD_REQUEST));
            if (!merchantId.equals(balance.getMerchantId())
                    || !voucher.getStoreId().equals(balance.getStoreId())) {
                throw new BusinessException("STOCK_RECEIPT_ACCESS_DENIED", HttpStatus.FORBIDDEN);
            }
            if (balance.getOnHandQty().compareTo(demandByProduct.get(productId)) < 0) {
                throw new BusinessException("INSUFFICIENT_STOCK: Sản phẩm " + productId
                        + " không đủ tồn kho để xuất (tồn: " + balance.getOnHandQty()
                        + ", xuất cơ sở: " + demandByProduct.get(productId) + ")", HttpStatus.BAD_REQUEST);
            }
            balances.put(productId, balance);
        }
        // Hang TRACKED khong lay phan POS dang giu HELD.
        for (String productId : demandByProduct.keySet()) {
            boolean tracked = items.stream().anyMatch(item ->
                    item.getMerchantProductId().equals(productId)
                            && !plans.get(item.getId()).plan().lotTracked());
            if (!tracked) continue;
            BigDecimal reserved = balanceRepository.activeReservedQuantity(
                    merchantId, voucher.getStoreId(), productId);
            if (reserved == null || reserved.signum() < 0
                    || balances.get(productId).getOnHandQty()
                            .compareTo(demandByProduct.get(productId).add(reserved)) < 0) {
                throw new BusinessException("ISSUE_INSUFFICIENT_AVAILABLE", HttpStatus.CONFLICT);
            }
        }

        Map<String, List<StockLot>> lotsByProduct = new HashMap<>();
        Map<String, StockLot> lotsById = new TreeMap<>();
        for (var item : items) {
            if (!plans.get(item.getId()).plan().lotTracked()
                    || lotsByProduct.containsKey(item.getMerchantProductId())) continue;
            List<StockLot> lots = lotRepository.findByStoreIdAndMerchantProductId(
                    voucher.getStoreId(), item.getMerchantProductId()).stream()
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
                    || !voucher.getStoreId().equals(lotBalance.getStoreId())
                    || lotBalance.getOnHandQty() == null || lotBalance.getReservedQty() == null
                    || lotBalance.getOnHandQty().compareTo(lotBalance.getReservedQty()) < 0) {
                throw new BusinessException("ISSUE_LOT_BALANCE_INVALID", HttpStatus.CONFLICT);
            }
            lotBalances.put(lotId, lotBalance);
            availableByLot.put(lotId, lotBalance.getOnHandQty().subtract(lotBalance.getReservedQty()));
        }

        Map<String, List<StockIssueTakePlanner.LotAllocation>> allocationsByItem = new HashMap<>();
        for (var item : items) {
            LinePlan line = plans.get(item.getId());
            if (!line.plan().lotTracked()) {
                allocationsByItem.put(item.getId(), List.of());
                continue;
            }
            List<StockIssueTakePlanner.LotCandidate> candidates = new ArrayList<>();
            for (StockLot lot : lotsByProduct.getOrDefault(item.getMerchantProductId(), List.of())) {
                if (lot.getConfigurationId() != null) {
                    var origin = configurations().historical(merchantId, voucher.getStoreId(),
                            item.getMerchantProductId(), lot.getConfigurationId());
                    if (origin.trackingMode() != line.config().trackingMode()
                            || !origin.unitCode().equals(line.config().unitCode())) continue;
                }
                candidates.add(new StockIssueTakePlanner.LotCandidate(
                        lot.getLotId(), lot.getLotCode(), lot.getStatus(),
                        availableByLot.getOrDefault(lot.getLotId(), BigDecimal.ZERO),
                        lot.getUnitCost(), lot.getExpiryAt(), lot.getReceivedAt()));
            }
            var allocations = StockIssueTakePlanner.allocateDecrease("ISSUE", candidates,
                    line.config().pickingPolicy(), line.plan().baseQuantity(), item.getLotCode());
            allocations.forEach(a -> availableByLot.merge(
                    a.lot().lotId(), a.baseQuantity(), BigDecimal::subtract));
            allocationsByItem.put(item.getId(), allocations);
        }

        // Tru ton tong + ton lo cung transaction; movement theo tung lo.
        for (var entry : demandByProduct.entrySet()) {
            InventoryBalance balance = balances.get(entry.getKey());
            balance.setOnHandQty(balance.getOnHandQty().subtract(entry.getValue()));
            balanceRepository.save(balance);
        }
        for (var item : items) {
            LinePlan line = plans.get(item.getId());
            var allocations = allocationsByItem.get(item.getId());
            if (!line.plan().lotTracked()) {
                movementRepository.save(InventoryMovement.builder()
                        .merchantId(merchantId).storeId(voucher.getStoreId())
                        .merchantProductId(item.getMerchantProductId())
                        .configurationId(item.getConfigurationId())
                        .movementType(movementType)
                        .quantityDelta(line.plan().baseQuantity().negate())
                        .sourceType("STOCK_ISSUE").sourceId(voucher.getId())
                        .sourceLineId(item.getId())
                        .unitCost(balances.get(item.getMerchantProductId()).getAverageUnitCost())
                        .occurredAt(occurredAt)
                        .createdByMembershipId(SecurityUtils.getCurrentMembershipId())
                        .idempotencyKey("ISSUE_" + voucher.getId() + "_" + item.getId())
                        .unitCode(item.getUnitCode())
                        .transactionQuantity(item.getQuantityIssued().negate())
                        .conversionRate(item.getConversionRate())
                        .baseUnitCode(item.getBaseUnitCode())
                        .build());
                continue;
            }
            item.setLotId(allocations.size() == 1 ? allocations.get(0).lot().lotId() : null);
            for (var allocation : allocations) {
                LotBalance lotBalance = lotBalances.get(allocation.lot().lotId());
                lotBalance.setOnHandQty(lotBalance.getOnHandQty().subtract(allocation.baseQuantity()));
                lotBalanceRepository.save(lotBalance);
                movementRepository.save(InventoryMovement.builder()
                        .merchantId(merchantId).storeId(voucher.getStoreId())
                        .merchantProductId(item.getMerchantProductId())
                        .configurationId(item.getConfigurationId())
                        .movementType(movementType)
                        .quantityDelta(allocation.baseQuantity().negate())
                        .sourceType("STOCK_ISSUE").sourceId(voucher.getId())
                        .sourceLineId(item.getId())
                        .unitCost(allocation.lot().unitCost())
                        .occurredAt(occurredAt)
                        .createdByMembershipId(SecurityUtils.getCurrentMembershipId())
                        .idempotencyKey("ISSUE_" + voucher.getId() + "_" + item.getId()
                                + "_" + allocation.lot().lotId())
                        .unitCode(item.getUnitCode())
                        .transactionQuantity(allocation.baseQuantity()
                                .divide(item.getConversionRate(), 4, RoundingMode.HALF_UP).negate())
                        .conversionRate(item.getConversionRate())
                        .baseUnitCode(item.getBaseUnitCode())
                        .lotId(allocation.lot().lotId())
                        .build());
            }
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

    private record LinePlan(StockIssueTakePlanner.Plan plan,
                            com.posadvance.platform.product.api.ProductConfigurationApi.Snapshot config) {
    }

    private String issueUnitCode(StockIssueItemRequest itemReq,
                                 Map<String, ProductCatalogQueryApi.ProductSummaryView> summaries) {
        if (itemReq.getUnitCode() != null && !itemReq.getUnitCode().isBlank()) {
            return itemReq.getUnitCode().trim();
        }
        var summary = summaries.get(itemReq.getMerchantProductId());
        if (summary == null || summary.baseUomCode() == null || summary.baseUomCode().isBlank()) {
            throw new BusinessException("ISSUE_PRODUCT_NOT_FOUND", HttpStatus.NOT_FOUND);
        }
        return summary.baseUomCode();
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
                            .unitCode(item.getUnitCode() != null ? item.getUnitCode()
                                    : product != null ? product.unitCode() : null)
                            .quantityIssued(item.getQuantityIssued())
                            .reason(item.getReason())
                            .conversionRate(item.getConversionRate())
                            .baseUnitCode(item.getBaseUnitCode())
                            .baseQuantity(item.getBaseQuantity())
                            .lotId(item.getLotId())
                            .lotCode(item.getLotCode())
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
