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
import com.posadvance.platform.inventory.internal.stock.dto.request.StockTransferItemRequest;
import com.posadvance.platform.inventory.internal.stock.dto.request.StockTransferReceiveRequest;
import com.posadvance.platform.inventory.internal.stock.dto.request.StockTransferRequest;
import com.posadvance.platform.inventory.internal.stock.dto.response.StockTransferItemResponse;
import com.posadvance.platform.inventory.internal.stock.dto.response.StockTransferLotAllocationResponse;
import com.posadvance.platform.inventory.internal.stock.dto.response.StockTransferResponse;
import com.posadvance.platform.inventory.internal.stock.entity.LotBalance;
import com.posadvance.platform.inventory.internal.stock.entity.StockLot;
import com.posadvance.platform.inventory.internal.stock.entity.StockTransfer;
import com.posadvance.platform.inventory.internal.stock.entity.StockTransferItemLotAllocation;
import com.posadvance.platform.inventory.internal.stock.entity.StockTransferItem;
import com.posadvance.platform.inventory.internal.stock.enums.StockTransferStatus;
import com.posadvance.platform.inventory.internal.stock.repository.LotBalanceRepository;
import com.posadvance.platform.inventory.internal.stock.repository.StockLotRepository;
import com.posadvance.platform.inventory.internal.stock.repository.StockTransferItemLotAllocationRepository;
import com.posadvance.platform.inventory.internal.stock.repository.StockTransferRepository;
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
public class StockTransferService {
    private org.springframework.beans.factory.ObjectProvider<com.posadvance.platform.product.api.ProductConfigurationApi> configurationsProvider;
    @org.springframework.beans.factory.annotation.Autowired public void configurations(org.springframework.beans.factory.ObjectProvider<com.posadvance.platform.product.api.ProductConfigurationApi> configurations){this.configurationsProvider=configurations;}


    private final StockTransferRepository transferRepository;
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

    private final com.posadvance.platform.common.context.CurrentActorContextProvider actors;
    private final com.posadvance.platform.authorization.api.AuthorizationApi authorization;
    private final com.posadvance.platform.merchant.api.merchant.MerchantQueryApi merchants;
    private final ProductUomQueryApi productUom;
    private final StockLotRepository lotRepository;
    private final LotBalanceRepository lotBalanceRepository;
    private final StockTransferItemLotAllocationRepository allocationRepository;


    @Transactional
    public StockTransferResponse createTransfer(StockTransferRequest request) {
        String merchantId = requireMerchantActor().merchantId();
        if (request.getFromStoreId().equals(request.getToStoreId())) {
            throw new BusinessException("Chi nhánh xuất và chi nhánh nhận không được trùng nhau", HttpStatus.BAD_REQUEST);
        }

        requireAction(merchantId, request.getFromStoreId(), request.getToStoreId(),
                CatalogPermissions.STOCK_TRANSFER_MANAGEMENT, request.getFromStoreId(), null);
        if (transferRepository.existsByMerchantIdAndTransferNo(merchantId, request.getTransferNo())) {
            throw new BusinessException("Số phiếu chuyển '" + request.getTransferNo() + "' đã tồn tại", HttpStatus.CONFLICT);
        }

        StockTransfer transfer = StockTransfer.builder()
                .merchantId(merchantId)
                .fromStoreId(request.getFromStoreId())
                .toStoreId(request.getToStoreId())
                .transferNo(request.getTransferNo())
                .status(StockTransferStatus.DRAFT)
                .notes(request.getNotes())
                .createdByMembershipId(requireMerchantActor().membershipId())
                .build();

        var sourceConfig = new java.util.TreeMap<String, com.posadvance.platform.product.api.ProductConfigurationApi.Snapshot>();
        var targetConfig = new java.util.TreeMap<String, com.posadvance.platform.product.api.ProductConfigurationApi.Snapshot>();
        for (var product : request.getItems().stream().map(StockTransferItemRequest::getMerchantProductId).distinct().sorted().toList()) {
            var source = configurations().pinCurrent(merchantId, request.getFromStoreId(), product);
            var target = configurations().pinCurrent(merchantId, request.getToStoreId(), product);
            if (!source.unitCode().equals(target.unitCode()) || source.trackingMode() != target.trackingMode()) {
                throw new BusinessException("TRANSFER_CONFIGURATION_CONVERSION_REQUIRED", HttpStatus.CONFLICT);
            }
            sourceConfig.put(product, source);
            targetConfig.put(product, target);
        }

        // 6A-6b: snapshot don vi giao dich ngay khi tao phieu; don vi trong
        // = don vi co so, cap (san pham, don vi) khoa FOR SHARE qua Product.
        var summaries = productUom.findSummariesByIds(merchantId, sourceConfig.keySet());
        var unitKeys = new java.util.LinkedHashSet<ProductCatalogQueryApi.ProductUomKey>();
        for (StockTransferItemRequest itemReq : request.getItems()) {
            unitKeys.add(new ProductCatalogQueryApi.ProductUomKey(
                    itemReq.getMerchantProductId(), transferUnitCode(itemReq, summaries)));
        }
        var unitViews = productUom.validateProductUomForTransaction(merchantId, unitKeys);

        for (StockTransferItemRequest itemReq : request.getItems()) {
            String unitCode = transferUnitCode(itemReq, summaries);
            var view = unitViews.get(new ProductCatalogQueryApi.ProductUomKey(
                    itemReq.getMerchantProductId(), unitCode));
            if (view == null) {
                throw new BusinessException("TRANSFER_UNIT_INVALID", HttpStatus.BAD_REQUEST);
            }
            var source = sourceConfig.get(itemReq.getMerchantProductId());
            var plan = StockTransferPlanner.plan(source.trackingMode(), itemReq.getQuantity(),
                    view.conversionFactor(), itemReq.getLotCode());
            if (plan.lotTracked()) {
                StockTransferPlanner.requirePickingPolicy(source.pickingPolicy());
            }
            StockTransferItem item = StockTransferItem.builder()
                    .merchantProductId(itemReq.getMerchantProductId())
                    .quantity(itemReq.getQuantity())
                    .notes(itemReq.getNotes())
                    .unitCode(view.uomCode())
                    .conversionRate(view.conversionFactor())
                    .baseUnitCode(view.baseUomCode())
                    .baseQuantity(plan.baseQuantity())
                    .lotCode(plan.lotTracked() && itemReq.getLotCode() != null
                            && !itemReq.getLotCode().isBlank() ? itemReq.getLotCode().trim() : null)
                    .build();
            item.setConfigurationId(source.id());
            item.setTargetConfigurationId(targetConfig.get(item.getMerchantProductId()).id());
            transfer.addItem(item);
        }

        StockTransfer saved = transferRepository.save(transfer);
        log.info("Merchant {} tạo phiếu chuyển kho DRAFT {} từ {} sang {}",
                merchantId, saved.getTransferNo(), saved.getFromStoreId(), saved.getToStoreId());
        return mapToResponse(saved);
    }

    @Transactional
    public StockTransferResponse dispatchTransfer(String id) {
        String merchantId = requireMerchantActor().merchantId();
        StockTransfer transfer = transferRepository.findForUpdate(id, merchantId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy phiếu chuyển với ID: " + id));
        requireAction(transfer.getMerchantId(), transfer.getFromStoreId(), transfer.getToStoreId(),
                CatalogPermissions.STOCK_TRANSFER_DISPATCH, transfer.getFromStoreId(), transfer.getId());
        if (transfer.getStatus() != StockTransferStatus.DRAFT) {
            throw new BusinessException("TRANSFER_ALREADY_DISPATCHED: Phiếu chuyển không ở trạng thái DRAFT", HttpStatus.BAD_REQUEST);
        }

        List<StockTransferItem> items = orderedItems(transfer);
        Map<String, LinePlan> plans = snapshotPlans(transfer, items, true);
        LocalDateTime dispatchedAt = LocalDateTime.now();

        // Khoa ton tong theo product, sau do ton lo theo lotId: thu tu khoa
        // toan cuc giong reservation de hai phieu khong deadlock.
        Map<String, InventoryBalance> balances = new TreeMap<>();
        Map<String, BigDecimal> demandByProduct = new TreeMap<>();
        for (StockTransferItem item : items) {
            demandByProduct.merge(item.getMerchantProductId(),
                    plans.get(item.getId()).plan().baseQuantity(), BigDecimal::add);
        }
        for (String productId : demandByProduct.keySet()) {
            InventoryBalance balance = balanceRepository.findForSaleUpdate(transfer.getFromStoreId(), productId)
                    .orElseThrow(() -> new BusinessException(
                            "INSUFFICIENT_STOCK: Sản phẩm " + productId + " không có tại kho xuất",
                            HttpStatus.BAD_REQUEST));
            validateBalance(balance, merchantId, transfer.getFromStoreId(), productId);
            if (balance.getOnHandQty().compareTo(demandByProduct.get(productId)) < 0) {
                throw new BusinessException("INSUFFICIENT_STOCK: Sản phẩm " + productId
                        + " không đủ tồn kho tại kho xuất (còn: " + balance.getOnHandQty()
                        + ", cần: " + demandByProduct.get(productId) + ")", HttpStatus.BAD_REQUEST);
            }
            balances.put(productId, balance);
        }

        // Hang TRACKED khong co ton lo: khong lay phan POS dang giu HELD.
        for (String productId : demandByProduct.keySet()) {
            boolean tracked = items.stream().anyMatch(item ->
                    item.getMerchantProductId().equals(productId)
                            && !plans.get(item.getId()).plan().lotTracked());
            if (!tracked) continue;
            BigDecimal reserved = balanceRepository.activeReservedQuantity(
                    merchantId, transfer.getFromStoreId(), productId);
            if (reserved == null || reserved.signum() < 0) {
                throw new BusinessException("TRANSFER_RESERVED_DRIFT", HttpStatus.CONFLICT);
            }
            if (balances.get(productId).getOnHandQty()
                    .compareTo(demandByProduct.get(productId).add(reserved)) < 0) {
                throw new BusinessException("TRANSFER_INSUFFICIENT_AVAILABLE", HttpStatus.CONFLICT);
            }
        }

        // Ung vien lo + khoa LotBalance truoc khi ghi bat ky ton nao.
        Map<String, StockLot> lotsById = new TreeMap<>();
        Map<String, List<StockLot>> lotsByProduct = new HashMap<>();
        for (StockTransferItem item : items) {
            if (!plans.get(item.getId()).plan().lotTracked()
                    || lotsByProduct.containsKey(item.getMerchantProductId())) continue;
            List<StockLot> lots = lotRepository.findByStoreIdAndMerchantProductId(
                    transfer.getFromStoreId(), item.getMerchantProductId()).stream()
                    .filter(lot -> merchantId.equals(lot.getMerchantId()))
                    .toList();
            lotsByProduct.put(item.getMerchantProductId(), lots);
            lots.forEach(lot -> lotsById.put(lot.getLotId(), lot));
        }
        Map<String, LotBalance> lotBalances = lockLotBalances(lotsById.keySet(), merchantId,
                transfer.getFromStoreId());
        Map<String, BigDecimal> availableByLot = new HashMap<>();
        for (StockLot lot : lotsById.values()) {
            LotBalance lotBalance = lotBalances.get(lot.getLotId());
            if (lotBalance == null) continue;
            if (!lot.getMerchantProductId().equals(lotBalance.getMerchantProductId())
                    || lotBalance.getOnHandQty() == null || lotBalance.getReservedQty() == null
                    || lotBalance.getOnHandQty().signum() < 0
                    || lotBalance.getReservedQty().signum() < 0) {
                throw new BusinessException("TRANSFER_LOT_BALANCE_INVALID", HttpStatus.CONFLICT);
            }
            BigDecimal available = lotBalance.getOnHandQty().subtract(lotBalance.getReservedQty());
            if (available.signum() < 0) {
                throw new BusinessException("TRANSFER_LOT_CAPACITY_DRIFT", HttpStatus.CONFLICT);
            }
            availableByLot.put(lot.getLotId(), available);
        }

        // Lap ke hoach phan bo toan bo phieu truoc khi tru ton.
        Map<String, List<StockTransferPlanner.LotAllocation>> allocationsByItem = new HashMap<>();
        for (StockTransferItem item : items) {
            LinePlan line = plans.get(item.getId());
            if (!line.plan().lotTracked()) {
                allocationsByItem.put(item.getId(), List.of());
                continue;
            }
            List<StockTransferPlanner.LotCandidate> candidates = new ArrayList<>();
            for (StockLot lot : lotsByProduct.getOrDefault(item.getMerchantProductId(), List.of())) {
                if (!lotConfigurationCompatible(transfer, item, line.sourceConfig(), lot)) continue;
                candidates.add(new StockTransferPlanner.LotCandidate(
                        lot.getLotId(), lot.getLotCode(), lot.getStatus(),
                        availableByLot.getOrDefault(lot.getLotId(), BigDecimal.ZERO),
                        lot.getUnitCost(), lot.getManufacturedAt(), lot.getExpiryAt(),
                        lot.getReceivedAt()));
            }
            var allocations = StockTransferPlanner.allocateLots(candidates,
                    line.sourceConfig().pickingPolicy(), line.plan().baseQuantity(),
                    item.getLotCode(), dispatchedAt);
            allocations.forEach(allocation -> availableByLot.merge(
                    allocation.lot().lotId(), allocation.baseQuantity(), BigDecimal::subtract));
            allocationsByItem.put(item.getId(), allocations);
        }

        // Tru ton tong theo baseQuantity duoi khoa. Khong dung
        // atomicDeductStock legacy vi writer do tu choi moi san pham co
        // hold lo; o day da co chung cu phan bo lo va chi lay phan
        // onHand - reserved cua tung lo.
        for (var entry : demandByProduct.entrySet()) {
            InventoryBalance balance = balances.get(entry.getKey());
            balance.setOnHandQty(balance.getOnHandQty().subtract(entry.getValue()));
            balanceRepository.save(balance);
        }

        for (StockTransferItem item : items) {
            LinePlan line = plans.get(item.getId());
            List<StockTransferPlanner.LotAllocation> allocations = allocationsByItem.get(item.getId());
            BigDecimal movementCost;
            if (line.plan().lotTracked()) {
                int sequence = 1;
                BigDecimal weighted = BigDecimal.ZERO;
                for (var allocation : allocations) {
                    LotBalance lotBalance = lotBalances.get(allocation.lot().lotId());
                    lotBalance.setOnHandQty(lotBalance.getOnHandQty().subtract(allocation.baseQuantity()));
                    lotBalanceRepository.save(lotBalance);
                    allocationRepository.save(StockTransferItemLotAllocation.builder()
                            .transferItem(item)
                            .sequenceNo(sequence++)
                            .sourceLotId(allocation.lot().lotId())
                            .sourceLotCode(allocation.lot().lotCode())
                            .baseQuantity(allocation.baseQuantity())
                            .unitCost(allocation.lot().unitCost())
                            .pickingPolicy(line.sourceConfig().pickingPolicy())
                            .build());
                    weighted = weighted.add(allocation.baseQuantity()
                            .multiply(allocation.lot().unitCost()));
                }
                movementCost = weighted.divide(line.plan().baseQuantity(), 4, RoundingMode.HALF_UP);
                item.setLotId(allocations.size() == 1 ? allocations.get(0).lot().lotId() : null);
            } else {
                movementCost = balances.get(item.getMerchantProductId()).getAverageUnitCost();
                allocationRepository.save(StockTransferItemLotAllocation.builder()
                        .transferItem(item)
                        .sequenceNo(1)
                        .baseQuantity(line.plan().baseQuantity())
                        .unitCost(movementCost)
                        .build());
            }
            movementRepository.save(InventoryMovement.builder()
                    .merchantId(merchantId)
                    .storeId(transfer.getFromStoreId())
                    .merchantProductId(item.getMerchantProductId())
                    .configurationId(item.getConfigurationId())
                    .movementType(MovementType.TRANSFER_OUT)
                    .quantityDelta(line.plan().baseQuantity().negate())
                    .sourceType("STOCK_TRANSFER")
                    .sourceId(transfer.getId())
                    .sourceLineId(item.getId())
                    .unitCost(movementCost)
                    .occurredAt(dispatchedAt)
                    .createdByMembershipId(requireMerchantActor().membershipId())
                    .idempotencyKey("TRANSFER_OUT_" + transfer.getId() + "_" + item.getId())
                    .unitCode(item.getUnitCode())
                    .transactionQuantity(item.getQuantity().negate())
                    .conversionRate(item.getConversionRate())
                    .baseUnitCode(item.getBaseUnitCode())
                    .lotId(item.getLotId())
                    .build());
        }

        transfer.setStatus(StockTransferStatus.IN_TRANSIT);
        transfer.setDispatchedByMembershipId(requireMerchantActor().membershipId());
        transfer.setDispatchedAt(dispatchedAt);
        StockTransfer saved = transferRepository.save(transfer);
        log.info("Phiếu chuyển kho {} đã xuất hàng (IN_TRANSIT)", saved.getTransferNo());
        return mapToResponse(saved);
    }

    @Transactional
    public StockTransferResponse receiveTransfer(String id) {
        return receiveTransfer(id, null);
    }

    @Transactional
    public StockTransferResponse receiveTransfer(String id, StockTransferReceiveRequest request) {
        String merchantId = requireMerchantActor().merchantId();
        StockTransfer transfer = transferRepository.findForUpdate(id, merchantId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy phiếu chuyển với ID: " + id));
        requireAction(transfer.getMerchantId(), transfer.getFromStoreId(), transfer.getToStoreId(),
                CatalogPermissions.STOCK_TRANSFER_RECEIVING, transfer.getToStoreId(), transfer.getId());

        String clientRequestId = request == null ? null : trimToNull(request.getClientRequestId());
        if (clientRequestId != null) {
            if (!clientRequestId.matches("[A-Za-z0-9_-]{1,64}")) {
                throw new BusinessException("TRANSFER_RECEIVE_REQUEST_ID_INVALID", HttpStatus.BAD_REQUEST);
            }
            boolean alreadyReceived = transfer.getItems().stream().anyMatch(item ->
                    movementRepository.existsByIdempotencyKey(receiveKey(transfer, clientRequestId, item)));
            if (alreadyReceived) return mapToResponse(transfer);
        }
        if (transfer.getStatus() != StockTransferStatus.IN_TRANSIT) {
            throw new BusinessException("TRANSFER_ALREADY_RECEIVED: Phiếu chuyển không ở trạng thái IN_TRANSIT", HttpStatus.BAD_REQUEST);
        }

        List<StockTransferItem> items = orderedItems(transfer);
        if (items.stream().anyMatch(item -> item.getUnitCode() == null)) {
            return receiveLegacyTransfer(transfer, items, request);
        }
        Map<String, LinePlan> plans = snapshotPlans(transfer, items, false);
        Map<String, InventoryMovement> originals = originalDispatches(transfer, items);
        Map<String, List<StockTransferItemLotAllocation>> allocationsByItem =
                lockedAllocations(items);
        validateAllocations(items, plans, allocationsByItem);

        Map<String, BigDecimal> requested = requestedReceiveQuantities(request, items, allocationsByItem);
        LocalDateTime receivedAt = LocalDateTime.now();

        // Chia chunk va doi chieu lo dich truoc khi ghi ton.
        Map<String, List<ReceiveChunkPlan>> chunksByItem = new HashMap<>();
        Map<String, StockLot> sourceLots = new HashMap<>();
        Map<String, StockLot> destinationLots = new HashMap<>();
        for (StockTransferItem item : items) {
            BigDecimal quantity = requested.get(item.getId());
            if (quantity == null || quantity.signum() == 0) continue;
            var allocations = allocationsByItem.get(item.getId());
            var chunks = StockTransferPlanner.receiveChunks(allocations.stream()
                    .map(a -> new StockTransferPlanner.RemainingAllocation(
                            a.getId().toString(), a.remainingQuantity())).toList(), quantity);
            Map<String, StockTransferItemLotAllocation> byId = allocations.stream()
                    .collect(Collectors.toMap(a -> a.getId().toString(), Function.identity()));
            List<ReceiveChunkPlan> chunkPlans = new ArrayList<>();
            for (var chunk : chunks) {
                var allocation = byId.get(chunk.allocationId());
                StockLot sourceLot = null;
                StockLot destinationLot = null;
                if (plans.get(item.getId()).plan().lotTracked()) {
                    sourceLot = sourceLots.computeIfAbsent(allocation.getSourceLotId(), lotId ->
                            lotRepository.findById(lotId).orElseThrow(() -> new BusinessException(
                                    "TRANSFER_SOURCE_LOT_MISSING", HttpStatus.CONFLICT)));
                    validateSourceLot(transfer, item, allocation, sourceLot);
                    String cacheKey = item.getMerchantProductId() + "\n" + sourceLot.getLotCode();
                    destinationLot = destinationLots.get(cacheKey);
                    if (destinationLot == null) {
                        destinationLot = lotRepository.findByStoreIdAndMerchantProductIdAndLotCode(
                                transfer.getToStoreId(), item.getMerchantProductId(),
                                sourceLot.getLotCode()).orElse(null);
                        if (destinationLot != null) destinationLots.put(cacheKey, destinationLot);
                    }
                    if (destinationLot != null) {
                        validateDestinationLot(transfer, item, sourceLot, destinationLot);
                    }
                }
                chunkPlans.add(new ReceiveChunkPlan(allocation, chunk.baseQuantity(),
                        sourceLot, destinationLot));
            }
            chunksByItem.put(item.getId(), chunkPlans);
        }

        Map<String, InventoryBalance> balances = lockDestinationBalances(transfer, chunksByItem.keySet(), items);
        Map<String, LotBalance> destinationLotBalances = lockLotBalances(
                destinationLots.values().stream().map(StockLot::getLotId).toList(),
                merchantId, transfer.getToStoreId());

        for (StockTransferItem item : items) {
            List<ReceiveChunkPlan> chunks = chunksByItem.get(item.getId());
            if (chunks == null || chunks.isEmpty()) continue;
            BigDecimal received = BigDecimal.ZERO;
            BigDecimal weighted = BigDecimal.ZERO;
            String singleDestinationLotId = null;
            for (ReceiveChunkPlan chunk : chunks) {
                var allocation = chunk.allocation();
                if (plans.get(item.getId()).plan().lotTracked()) {
                    StockLot destinationLot = chunk.destinationLot();
                    if (destinationLot == null) {
                        String cacheKey = item.getMerchantProductId() + "\n" + chunk.sourceLot().getLotCode();
                        destinationLot = destinationLots.get(cacheKey);
                    }
                    if (destinationLot == null) {
                        destinationLot = createDestinationLot(transfer, item, chunk);
                        destinationLots.put(item.getMerchantProductId() + "\n"
                                + chunk.sourceLot().getLotCode(), destinationLot);
                        LotBalance lotBalance = LotBalance.builder()
                                .lotBalanceId(UUID.randomUUID().toString())
                                .merchantId(merchantId)
                                .storeId(transfer.getToStoreId())
                                .lotId(destinationLot.getLotId())
                                .merchantProductId(item.getMerchantProductId())
                                .onHandQty(chunk.baseQuantity())
                                .reservedQty(BigDecimal.ZERO)
                                .build();
                        lotBalance.setConfigurationId(item.getTargetConfigurationId());
                        lotBalanceRepository.save(lotBalance);
                        destinationLotBalances.put(destinationLot.getLotId(), lotBalance);
                    } else {
                        LotBalance lotBalance = destinationLotBalances.get(destinationLot.getLotId());
                        if (lotBalance == null) {
                            throw new BusinessException("TRANSFER_LOT_BALANCE_MISSING", HttpStatus.CONFLICT);
                        }
                        lotBalance.setOnHandQty(lotBalance.getOnHandQty().add(chunk.baseQuantity()));
                        lotBalanceRepository.save(lotBalance);
                        destinationLot.setInitialQty(destinationLot.getInitialQty().add(chunk.baseQuantity()));
                        lotRepository.save(destinationLot);
                    }
                    allocation.setDestinationLotId(destinationLot.getLotId());
                    allocation.setDestinationLotCode(destinationLot.getLotCode());
                    singleDestinationLotId = destinationLot.getLotId();
                }
                allocation.setReceivedQuantity(allocation.getReceivedQuantity().add(chunk.baseQuantity()));
                allocationRepository.save(allocation);
                addAtCost(balances.get(item.getMerchantProductId()), chunk.baseQuantity(),
                        allocation.getUnitCost());
                received = received.add(chunk.baseQuantity());
                weighted = weighted.add(chunk.baseQuantity().multiply(allocation.getUnitCost()));
            }
            BigDecimal movementCost = weighted.divide(received, 4, RoundingMode.HALF_UP);
            movementRepository.save(InventoryMovement.builder()
                    .merchantId(merchantId)
                    .storeId(transfer.getToStoreId())
                    .merchantProductId(item.getMerchantProductId())
                    .configurationId(item.getTargetConfigurationId())
                    .movementType(MovementType.TRANSFER_IN)
                    .quantityDelta(received)
                    .sourceType("STOCK_TRANSFER")
                    .sourceId(transfer.getId())
                    .sourceLineId(item.getId())
                    .unitCost(movementCost)
                    .occurredAt(receivedAt)
                    .createdByMembershipId(requireMerchantActor().membershipId())
                    .idempotencyKey(clientRequestId == null
                            ? "TRANSFER_IN_" + transfer.getId() + "_" + item.getId() + "_"
                                    + totalReceived(allocationsByItem.get(item.getId())).stripTrailingZeros().toPlainString()
                            : receiveKey(transfer, clientRequestId, item))
                    .unitCode(item.getUnitCode())
                    .transactionQuantity(received.divide(item.getConversionRate(), 4, RoundingMode.HALF_UP))
                    .conversionRate(item.getConversionRate())
                    .baseUnitCode(item.getBaseUnitCode())
                    .lotId(chunks.size() == 1 ? singleDestinationLotId : null)
                    .build());
        }

        boolean fullyReceived = allocationsByItem.values().stream().flatMap(List::stream)
                .allMatch(a -> a.remainingQuantity().signum() == 0);
        transfer.setStatus(fullyReceived ? StockTransferStatus.RECEIVED : StockTransferStatus.IN_TRANSIT);
        transfer.setReceivedByMembershipId(requireMerchantActor().membershipId());
        transfer.setReceivedAt(receivedAt);
        StockTransfer saved = transferRepository.save(transfer);
        log.info("Phiếu chuyển kho {} đã nhận hàng tại {} (fullyReceived={})",
                saved.getTransferNo(), saved.getToStoreId(), fullyReceived);
        return mapToResponse(saved);
    }

    @Transactional
    public StockTransferResponse cancelTransfer(String id) {
        String merchantId = requireMerchantActor().merchantId();
        StockTransfer transfer = transferRepository.findForUpdate(id, merchantId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy phiếu chuyển với ID: " + id));
        String action = transfer.getStatus() == StockTransferStatus.DRAFT
                || (transfer.getStatus() == StockTransferStatus.CANCELLED && transfer.getDispatchedAt() == null)
                ? CatalogPermissions.STOCK_TRANSFER_MANAGEMENT : CatalogPermissions.STOCK_TRANSFER_REVERSAL;
        requireAction(transfer.getMerchantId(), transfer.getFromStoreId(), transfer.getToStoreId(),
                action, transfer.getFromStoreId(), transfer.getId());
        if (transfer.getStatus() == StockTransferStatus.CANCELLED)
            throw new BusinessException("TRANSFER_ALREADY_CANCELLED", HttpStatus.BAD_REQUEST);
        if (transfer.getStatus() == StockTransferStatus.RECEIVED) {
            throw new BusinessException("Không thể hủy phiếu chuyển đã RECEIVED. Vui lòng tạo phiếu điều chuyển ngược lại", HttpStatus.BAD_REQUEST);
        }
        if (transfer.getStatus() != StockTransferStatus.DRAFT && transfer.getStatus() != StockTransferStatus.IN_TRANSIT)
            throw new BusinessException("TRANSFER_INVALID_STATE", HttpStatus.BAD_REQUEST);

        if (transfer.getStatus() == StockTransferStatus.IN_TRANSIT) {
            List<StockTransferItem> items = orderedItems(transfer);
            if (items.stream().anyMatch(item -> item.getUnitCode() == null)) {
                cancelLegacyTransfer(transfer, items);
            } else {
                cancelSnapshotTransfer(transfer, items);
            }
        }

        transfer.setStatus(StockTransferStatus.CANCELLED);
        StockTransfer saved = transferRepository.save(transfer);
        return mapToResponse(saved);
    }


    @Transactional(readOnly = true)
    public StockTransferResponse getTransferById(String id) {
        String merchantId = requireMerchantActor().merchantId();
        StockTransfer transfer = transferRepository.findByIdAndMerchantId(id, merchantId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy phiếu chuyển với ID: " + id));
        requireTransferDocumentRead(transfer.getMerchantId(), transfer.getFromStoreId(), transfer.getToStoreId());
        return mapToResponse(transfer);
    }

    @Transactional(readOnly = true)
    public Page<StockTransferResponse> getTransfers(Pageable pageable) {
        Page<StockTransfer> page = getReadableTransfers(null, null, null, pageable);
        return new PageImpl<>(mapToResponses(page.getContent()), pageable, page.getTotalElements());
    }

    @Transactional(readOnly = true)
    public Page<StockTransfer> getReadableTransfers(String fromStoreId, String toStoreId,
            StockTransferStatus status, Pageable pageable) {
        return searchReadableTransfers(fromStoreId, toStoreId, null, status, pageable);
    }

    @Transactional(readOnly = true)
    public Page<StockTransfer> getReadableTransfersRelatedTo(String storeId, Pageable pageable) {
        return searchReadableTransfers(null, null, storeId, null, pageable);
    }

    private Page<StockTransfer> searchReadableTransfers(String fromStoreId, String toStoreId, String relatedStoreId,
            StockTransferStatus status, Pageable pageable) {
        String merchantId = requireTransferReadScope();
        List<String> stores = readableTransferStoreIds();
        String from = filterStore(merchantId, fromStoreId), to = filterStore(merchantId, toStoreId);
        String related = filterStore(merchantId, relatedStoreId);
        Page<StockTransfer> page = transferRepository.findReadableTransfers(merchantId, stores, from, to, related, status, pageable);
        page.forEach(t -> requireTransferDocumentRead(t.getMerchantId(), t.getFromStoreId(), t.getToStoreId()));
        return page;
    }

    public String requireTransferReadScope() {
        var actor = requireMerchantActor();
        requirePermission(actor.merchantId(), CatalogPermissions.STOCK_DOCUMENT_HISTORY);
        return actor.merchantId();
    }

    public List<String> readableTransferStoreIds() {
        String merchantId = requireTransferReadScope();
        List<String> allowed = merchants.findStoresByMerchantId(merchantId).stream()
                .filter(s -> merchantId.equals(s.merchantId()) && "ACTIVE".equals(s.status()))
                .map(s -> s.storeId()).distinct()
                .filter(id -> allowedAt(merchantId, id, CatalogPermissions.STOCK_DOCUMENT_HISTORY, null)).sorted().toList();
        if (allowed.isEmpty()) throw transferDenied();
        return allowed;
    }

    public void requireTransferDocumentRead(String merchantId, String fromStoreId, String toStoreId) {
        requireOwnedStores(merchantId, fromStoreId, toStoreId);
        requirePermission(merchantId, CatalogPermissions.STOCK_DOCUMENT_HISTORY);
        if (!allowedAt(merchantId, fromStoreId, CatalogPermissions.STOCK_DOCUMENT_HISTORY, null)
                && !allowedAt(merchantId, toStoreId, CatalogPermissions.STOCK_DOCUMENT_HISTORY, null)) throw transferDenied();
    }

    private com.posadvance.platform.common.context.CurrentActorContext requireMerchantActor() {
        var actor = actors.current();
        if (actor == null || actor.keycloakUserId() == null || actor.keycloakUserId().isBlank()
                || actor.merchantId() == null || actor.merchantId().isBlank()
                || actor.membershipId() == null || actor.membershipId().isBlank()) throw transferDenied();
        return actor;
    }

    private boolean matches(com.posadvance.platform.authorization.api.dto.authorization.AuthorizationDecisionDto decision,
            com.posadvance.platform.common.context.CurrentActorContext actor) {
        return decision != null && decision.allowed() && actor.merchantId().equals(decision.merchantId())
                && actor.membershipId().equals(decision.membershipId());
    }

    private void requirePermission(String merchantId, String action) {
        var actor = requireMerchantActor();
        if (!actor.merchantId().equals(merchantId)
                || !matches(authorization.checkPermission(merchantId, actor.keycloakUserId(), action), actor)) throw transferDenied();
    }

    private boolean allowedAt(String merchantId, String storeId, String action, String documentId) {
        var actor = requireMerchantActor();
        if (!actor.merchantId().equals(merchantId) || storeId == null || storeId.isBlank()
                || !merchants.isStoreActive(merchantId, storeId)) return false;
        return matches(authorization.authorize(action, "INVENTORY", documentId, merchantId, storeId), actor)
                && matches(authorization.checkStoreAccess(actor.keycloakUserId(), storeId), actor);
    }

    private void requireAction(String merchantId, String fromStoreId, String toStoreId,
            String action, String resourceStoreId, String documentId) {
        requireOwnedStores(merchantId, fromStoreId, toStoreId);
        requirePermission(merchantId, action);
        if (!allowedAt(merchantId, resourceStoreId, action, documentId)) throw transferDenied();
    }

    private void requireOwnedStores(String merchantId, String fromStoreId, String toStoreId) {
        if (!requireMerchantActor().merchantId().equals(merchantId)
                || fromStoreId == null || fromStoreId.isBlank() || toStoreId == null || toStoreId.isBlank()
                || !merchants.isStoreActive(merchantId, fromStoreId)
                || !merchants.isStoreActive(merchantId, toStoreId)) throw transferDenied();
    }

    private String filterStore(String merchantId, String value) {
        if (value == null || value.isBlank()) return null;
        if (!merchants.isStoreActive(merchantId, value)) throw transferDenied();
        return value;
    }

    private BusinessException transferDenied() {
        return new BusinessException("STOCK_TRANSFER_ACCESS_DENIED", HttpStatus.FORBIDDEN);
    }


    private record LinePlan(StockTransferPlanner.Plan plan,
                            com.posadvance.platform.product.api.ProductConfigurationApi.Snapshot sourceConfig,
                            com.posadvance.platform.product.api.ProductConfigurationApi.Snapshot targetConfig) {
    }

    private record ReceiveChunkPlan(StockTransferItemLotAllocation allocation,
                                    BigDecimal baseQuantity,
                                    StockLot sourceLot,
                                    StockLot destinationLot) {
    }

    private String transferUnitCode(StockTransferItemRequest itemReq,
                                    Map<String, ProductCatalogQueryApi.ProductSummaryView> summaries) {
        if (itemReq.getUnitCode() != null && !itemReq.getUnitCode().isBlank()) {
            return itemReq.getUnitCode().trim();
        }
        var summary = summaries.get(itemReq.getMerchantProductId());
        if (summary == null || summary.baseUomCode() == null || summary.baseUomCode().isBlank()) {
            throw new BusinessException("TRANSFER_PRODUCT_NOT_FOUND", HttpStatus.NOT_FOUND);
        }
        return summary.baseUomCode();
    }

    private Map<String, LinePlan> snapshotPlans(StockTransfer transfer,
                                                List<StockTransferItem> items,
                                                boolean dispatch) {
        Map<String, LinePlan> result = new HashMap<>();
        for (StockTransferItem item : items) {
            if (item.getUnitCode() == null || item.getConversionRate() == null
                    || item.getBaseUnitCode() == null || item.getBaseQuantity() == null
                    || item.getConfigurationId() == null || item.getTargetConfigurationId() == null) {
                throw new BusinessException("TRANSFER_SNAPSHOT_MISSING", HttpStatus.CONFLICT);
            }
            var source = configurations().requirePinned(transfer.getMerchantId(),
                    transfer.getFromStoreId(), item.getMerchantProductId(), item.getConfigurationId());
            var target = configurations().requirePinned(transfer.getMerchantId(),
                    transfer.getToStoreId(), item.getMerchantProductId(), item.getTargetConfigurationId());
            if (!source.unitCode().equals(target.unitCode())
                    || source.trackingMode() != target.trackingMode()
                    || !source.unitCode().equals(item.getBaseUnitCode())) {
                throw new BusinessException("TRANSFER_CONFIGURATION_CONVERSION_REQUIRED", HttpStatus.CONFLICT);
            }
            var plan = StockTransferPlanner.plan(source.trackingMode(), item.getQuantity(),
                    item.getConversionRate(), item.getLotCode());
            if (plan.baseQuantity().compareTo(item.getBaseQuantity()) != 0) {
                throw new BusinessException("TRANSFER_SNAPSHOT_MISMATCH", HttpStatus.CONFLICT);
            }
            if (dispatch && plan.lotTracked()) {
                StockTransferPlanner.requirePickingPolicy(source.pickingPolicy());
            }
            result.put(item.getId(), new LinePlan(plan, source, target));
        }
        return result;
    }

    private boolean lotConfigurationCompatible(StockTransfer transfer, StockTransferItem item,
                                               com.posadvance.platform.product.api.ProductConfigurationApi.Snapshot source,
                                               StockLot lot) {
        if (lot.getConfigurationId() == null) return true;
        var origin = configurations().historical(transfer.getMerchantId(), transfer.getFromStoreId(),
                item.getMerchantProductId(), lot.getConfigurationId());
        return origin.trackingMode() == source.trackingMode()
                && origin.unitCode().equals(source.unitCode());
    }

    private Map<String, LotBalance> lockLotBalances(Collection<String> lotIds,
                                                    String merchantId, String storeId) {
        Map<String, LotBalance> result = new TreeMap<>();
        for (String lotId : new TreeSet<>(lotIds)) {
            LotBalance balance = lotBalanceRepository.findByLotIdWithLock(lotId).orElse(null);
            if (balance == null) continue;
            if (!merchantId.equals(balance.getMerchantId()) || !storeId.equals(balance.getStoreId())) {
                throw transferDenied();
            }
            result.put(lotId, balance);
        }
        return result;
    }

    private Map<String, List<StockTransferItemLotAllocation>> lockedAllocations(
            List<StockTransferItem> items) {
        Map<String, List<StockTransferItemLotAllocation>> result = new HashMap<>();
        items.forEach(item -> result.put(item.getId(), new ArrayList<>()));
        for (var allocation : allocationRepository.findByTransferItemIdInForUpdate(
                items.stream().map(StockTransferItem::getId).toList())) {
            result.get(allocation.getTransferItem().getId()).add(allocation);
        }
        return result;
    }

    private void validateAllocations(List<StockTransferItem> items,
                                     Map<String, LinePlan> plans,
                                     Map<String, List<StockTransferItemLotAllocation>> byItem) {
        for (StockTransferItem item : items) {
            var allocations = byItem.get(item.getId());
            BigDecimal total = allocations.stream()
                    .map(StockTransferItemLotAllocation::getBaseQuantity)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            if (allocations.isEmpty() || total.compareTo(item.getBaseQuantity()) != 0) {
                throw new BusinessException("TRANSFER_ALLOCATION_EVIDENCE_INVALID", HttpStatus.CONFLICT);
            }
            for (var allocation : allocations) {
                if (allocation.getBaseQuantity() == null || allocation.getBaseQuantity().signum() <= 0
                        || allocation.getReceivedQuantity() == null
                        || allocation.getReceivedQuantity().signum() < 0
                        || allocation.getReturnedQuantity() == null
                        || allocation.getReturnedQuantity().signum() < 0
                        || allocation.remainingQuantity().signum() < 0
                        || allocation.getUnitCost() == null
                        || allocation.getUnitCost().signum() < 0
                        || (plans.get(item.getId()).plan().lotTracked()
                                && (allocation.getSourceLotId() == null
                                        || allocation.getSourceLotCode() == null))) {
                    throw new BusinessException("TRANSFER_ALLOCATION_EVIDENCE_INVALID", HttpStatus.CONFLICT);
                }
            }
        }
    }

    private Map<String, BigDecimal> requestedReceiveQuantities(
            StockTransferReceiveRequest request,
            List<StockTransferItem> items,
            Map<String, List<StockTransferItemLotAllocation>> allocationsByItem) {
        Map<String, BigDecimal> result = new HashMap<>();
        if (request == null || request.getItems() == null || request.getItems().isEmpty()) {
            for (StockTransferItem item : items) {
                result.put(item.getId(), allocationsByItem.get(item.getId()).stream()
                        .map(StockTransferItemLotAllocation::remainingQuantity)
                        .reduce(BigDecimal.ZERO, BigDecimal::add));
            }
            return result;
        }
        Set<String> itemIds = items.stream().map(StockTransferItem::getId).collect(Collectors.toSet());
        for (var line : request.getItems()) {
            if (line == null || !itemIds.contains(line.getTransferItemId())
                    || result.putIfAbsent(line.getTransferItemId(), line.getReceivedBaseQuantity()) != null) {
                throw new BusinessException("TRANSFER_RECEIVE_LINE_INVALID", HttpStatus.BAD_REQUEST);
            }
        }
        return result;
    }

    private void validateSourceLot(StockTransfer transfer, StockTransferItem item,
                                   StockTransferItemLotAllocation allocation, StockLot lot) {
        if (!transfer.getMerchantId().equals(lot.getMerchantId())
                || !transfer.getFromStoreId().equals(lot.getStoreId())
                || !item.getMerchantProductId().equals(lot.getMerchantProductId())
                || !allocation.getSourceLotCode().equals(lot.getLotCode())) {
            throw new BusinessException("TRANSFER_SOURCE_LOT_INVALID", HttpStatus.CONFLICT);
        }
    }

    private void validateDestinationLot(StockTransfer transfer, StockTransferItem item,
                                        StockLot sourceLot, StockLot destinationLot) {
        if (!transfer.getMerchantId().equals(destinationLot.getMerchantId())
                || !transfer.getToStoreId().equals(destinationLot.getStoreId())
                || !item.getMerchantProductId().equals(destinationLot.getMerchantProductId())
                || !sourceLot.getLotCode().equals(destinationLot.getLotCode())
                || (sourceLot.getExpiryAt() != null && destinationLot.getExpiryAt() != null
                        && !sourceLot.getExpiryAt().equals(destinationLot.getExpiryAt()))
                || (sourceLot.getManufacturedAt() != null && destinationLot.getManufacturedAt() != null
                        && !sourceLot.getManufacturedAt().equals(destinationLot.getManufacturedAt()))) {
            throw new BusinessException("TRANSFER_LOT_METADATA_CONFLICT", HttpStatus.CONFLICT);
        }
    }

    private StockLot createDestinationLot(StockTransfer transfer, StockTransferItem item,
                                          ReceiveChunkPlan chunk) {
        StockLot source = chunk.sourceLot();
        StockLot lot = StockLot.builder()
                .lotId(UUID.randomUUID().toString())
                .merchantId(transfer.getMerchantId())
                .storeId(transfer.getToStoreId())
                .merchantProductId(item.getMerchantProductId())
                .lotCode(source.getLotCode())
                .supplierName(source.getSupplierName())
                .receivedAt(LocalDateTime.now())
                .manufacturedAt(source.getManufacturedAt())
                .expiryAt(source.getExpiryAt())
                .initialQty(chunk.baseQuantity())
                .unitCost(chunk.allocation().getUnitCost())
                .status("ACTIVE")
                .build();
        lot.setConfigurationId(item.getTargetConfigurationId());
        return lotRepository.save(lot);
    }

    private Map<String, InventoryBalance> lockDestinationBalances(
            StockTransfer transfer, Collection<String> itemIds, List<StockTransferItem> items) {
        Set<String> products = items.stream()
                .filter(item -> itemIds.contains(item.getId()))
                .map(StockTransferItem::getMerchantProductId)
                .collect(Collectors.toCollection(TreeSet::new));
        Map<String, InventoryBalance> result = new TreeMap<>();
        for (String productId : products) {
            balanceService.getOrCreateBalance(transfer.getMerchantId(), transfer.getToStoreId(), productId);
            InventoryBalance balance = balanceRepository.findForSaleUpdate(transfer.getToStoreId(), productId)
                    .orElseThrow(() -> new BusinessException("TRANSFER_BALANCE_MISSING", HttpStatus.CONFLICT));
            validateBalance(balance, transfer.getMerchantId(), transfer.getToStoreId(), productId);
            result.put(productId, balance);
        }
        return result;
    }

    private void addAtCost(InventoryBalance balance, BigDecimal quantity, BigDecimal cost) {
        BigDecimal oldQty = balance.getOnHandQty();
        BigDecimal oldCost = balance.getAverageUnitCost();
        BigDecimal total = oldQty.add(quantity);
        if (total.signum() > 0) {
            balance.setAverageUnitCost(oldQty.multiply(oldCost).add(quantity.multiply(cost))
                    .divide(total, 4, RoundingMode.HALF_UP));
        }
        balance.setOnHandQty(total);
        balanceRepository.save(balance);
    }

    private BigDecimal totalReceived(List<StockTransferItemLotAllocation> allocations) {
        return allocations.stream().map(StockTransferItemLotAllocation::getReceivedQuantity)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private String receiveKey(StockTransfer transfer, String clientRequestId, StockTransferItem item) {
        return "TRANSFER_IN_" + transfer.getId() + "_" + clientRequestId + "_" + item.getId();
    }

    private String trimToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private StockTransferResponse receiveLegacyTransfer(StockTransfer transfer,
                                                        List<StockTransferItem> items,
                                                        StockTransferReceiveRequest request) {
        if (request != null && request.getItems() != null && !request.getItems().isEmpty()) {
            throw new BusinessException("TRANSFER_LEGACY_PARTIAL_RECEIVE_UNSUPPORTED", HttpStatus.CONFLICT);
        }
        for (StockTransferItem item : items) {
            if (item.getTargetConfigurationId() != null) {
                configurations().requirePinned(transfer.getMerchantId(), transfer.getToStoreId(),
                        item.getMerchantProductId(), item.getTargetConfigurationId());
            }
        }
        Map<String, InventoryMovement> originals = originalDispatches(transfer, items);
        LocalDateTime receivedAt = LocalDateTime.now();
        Map<String, InventoryBalance> balances = lockDestinationBalances(transfer,
                items.stream().map(StockTransferItem::getId).toList(), items);
        for (StockTransferItem item : items) {
            InventoryMovement original = originals.get(item.getId());
            addAtCost(balances.get(item.getMerchantProductId()), item.getQuantity(), original.getUnitCost());
            movementRepository.save(InventoryMovement.builder()
                    .merchantId(transfer.getMerchantId())
                    .storeId(transfer.getToStoreId())
                    .merchantProductId(item.getMerchantProductId())
                    .configurationId(item.getTargetConfigurationId())
                    .movementType(MovementType.TRANSFER_IN)
                    .quantityDelta(item.getQuantity())
                    .sourceType("STOCK_TRANSFER")
                    .sourceId(transfer.getId())
                    .sourceLineId(item.getId())
                    .unitCost(original.getUnitCost())
                    .occurredAt(receivedAt)
                    .createdByMembershipId(requireMerchantActor().membershipId())
                    .idempotencyKey("TRANSFER_IN_" + transfer.getId() + "_" + item.getId())
                    .build());
        }
        transfer.setStatus(StockTransferStatus.RECEIVED);
        transfer.setReceivedByMembershipId(requireMerchantActor().membershipId());
        transfer.setReceivedAt(receivedAt);
        return mapToResponse(transferRepository.save(transfer));
    }

    private void cancelSnapshotTransfer(StockTransfer transfer, List<StockTransferItem> items) {
        Map<String, LinePlan> plans = snapshotPlans(transfer, items, false);
        Map<String, InventoryMovement> originals = originalDispatches(transfer, items);
        Map<String, List<StockTransferItemLotAllocation>> allocationsByItem = lockedAllocations(items);
        validateAllocations(items, plans, allocationsByItem);

        Map<String, InventoryBalance> balances = new TreeMap<>();
        Set<String> products = items.stream()
                .filter(item -> allocationsByItem.get(item.getId()).stream()
                        .anyMatch(a -> a.remainingQuantity().signum() > 0))
                .map(StockTransferItem::getMerchantProductId)
                .collect(Collectors.toCollection(TreeSet::new));
        for (String productId : products) {
            balanceService.getOrCreateBalance(transfer.getMerchantId(), transfer.getFromStoreId(), productId);
            InventoryBalance balance = balanceRepository.findForSaleUpdate(transfer.getFromStoreId(), productId)
                    .orElseThrow(() -> new BusinessException("TRANSFER_BALANCE_MISSING", HttpStatus.CONFLICT));
            validateBalance(balance, transfer.getMerchantId(), transfer.getFromStoreId(), productId);
            balances.put(productId, balance);
        }
        Set<String> sourceLotIds = allocationsByItem.values().stream().flatMap(List::stream)
                .filter(a -> a.remainingQuantity().signum() > 0 && a.getSourceLotId() != null)
                .map(StockTransferItemLotAllocation::getSourceLotId)
                .collect(Collectors.toSet());
        Map<String, LotBalance> lotBalances = lockLotBalances(sourceLotIds,
                transfer.getMerchantId(), transfer.getFromStoreId());

        for (StockTransferItem item : items) {
            BigDecimal returned = BigDecimal.ZERO;
            BigDecimal weighted = BigDecimal.ZERO;
            String singleLotId = null;
            int chunkCount = 0;
            for (var allocation : allocationsByItem.get(item.getId())) {
                BigDecimal remaining = allocation.remainingQuantity();
                if (remaining.signum() == 0) continue;
                chunkCount++;
                if (plans.get(item.getId()).plan().lotTracked()) {
                    LotBalance lotBalance = lotBalances.get(allocation.getSourceLotId());
                    if (lotBalance == null) {
                        throw new BusinessException("TRANSFER_LOT_BALANCE_MISSING", HttpStatus.CONFLICT);
                    }
                    lotBalance.setOnHandQty(lotBalance.getOnHandQty().add(remaining));
                    lotBalanceRepository.save(lotBalance);
                    singleLotId = allocation.getSourceLotId();
                }
                allocation.setReturnedQuantity(allocation.getReturnedQuantity().add(remaining));
                allocationRepository.save(allocation);
                addAtCost(balances.get(item.getMerchantProductId()), remaining, allocation.getUnitCost());
                returned = returned.add(remaining);
                weighted = weighted.add(remaining.multiply(allocation.getUnitCost()));
            }
            if (returned.signum() == 0) continue;
            InventoryMovement original = originals.get(item.getId());
            movementRepository.save(InventoryMovement.builder()
                    .merchantId(transfer.getMerchantId())
                    .storeId(transfer.getFromStoreId())
                    .merchantProductId(item.getMerchantProductId())
                    .configurationId(original.getConfigurationId())
                    .movementType(MovementType.TRANSFER_IN)
                    .quantityDelta(returned)
                    .sourceType("STOCK_TRANSFER")
                    .sourceId(transfer.getId())
                    .sourceLineId(item.getId())
                    .unitCost(weighted.divide(returned, 4, RoundingMode.HALF_UP))
                    .reversalOfMovementId(original.getId())
                    .occurredAt(LocalDateTime.now())
                    .createdByMembershipId(requireMerchantActor().membershipId())
                    .idempotencyKey("TRANSFER_CANCEL_" + transfer.getId() + "_" + item.getId())
                    .unitCode(item.getUnitCode())
                    .transactionQuantity(returned.divide(item.getConversionRate(), 4, RoundingMode.HALF_UP))
                    .conversionRate(item.getConversionRate())
                    .baseUnitCode(item.getBaseUnitCode())
                    .lotId(chunkCount == 1 ? singleLotId : null)
                    .build());
        }
    }

    private void cancelLegacyTransfer(StockTransfer transfer, List<StockTransferItem> items) {
        Map<String, InventoryMovement> originals = originalDispatches(transfer, items);
        Map<String, InventoryBalance> balances = new TreeMap<>();
        for (String productId : items.stream().map(StockTransferItem::getMerchantProductId)
                .collect(Collectors.toCollection(TreeSet::new))) {
            balanceService.getOrCreateBalance(transfer.getMerchantId(), transfer.getFromStoreId(), productId);
            InventoryBalance balance = balanceRepository.findForSaleUpdate(transfer.getFromStoreId(), productId)
                    .orElseThrow(() -> new BusinessException("TRANSFER_BALANCE_MISSING", HttpStatus.CONFLICT));
            validateBalance(balance, transfer.getMerchantId(), transfer.getFromStoreId(), productId);
            balances.put(productId, balance);
        }
        for (StockTransferItem item : items) {
            InventoryMovement original = originals.get(item.getId());
            addAtCost(balances.get(item.getMerchantProductId()), item.getQuantity(), original.getUnitCost());
            movementRepository.save(InventoryMovement.builder()
                    .merchantId(transfer.getMerchantId())
                    .storeId(transfer.getFromStoreId())
                    .merchantProductId(item.getMerchantProductId())
                    .configurationId(original.getConfigurationId())
                    .movementType(MovementType.TRANSFER_IN)
                    .quantityDelta(item.getQuantity())
                    .sourceType("STOCK_TRANSFER")
                    .sourceId(transfer.getId())
                    .sourceLineId(item.getId())
                    .unitCost(original.getUnitCost())
                    .reversalOfMovementId(original.getId())
                    .occurredAt(LocalDateTime.now())
                    .createdByMembershipId(requireMerchantActor().membershipId())
                    .idempotencyKey("TRANSFER_CANCEL_" + transfer.getId() + "_" + item.getId())
                    .build());
        }
    }

    private List<StockTransferItem> orderedItems(StockTransfer transfer) {
        Set<String> lineIds = new HashSet<>();
        for (StockTransferItem item : transfer.getItems()) {
            if (item == null || item.getId() == null || !lineIds.add(item.getId())
                    || item.getMerchantProductId() == null || item.getMerchantProductId().isBlank()
                    || item.getQuantity() == null || item.getQuantity().signum() <= 0
                    || item.getQuantity().stripTrailingZeros().scale() > 4) {
                throw new BusinessException("TRANSFER_INVALID_LINE", HttpStatus.CONFLICT);
            }
        }
        return transfer.getItems().stream().sorted(Comparator.comparing(StockTransferItem::getMerchantProductId)
                .thenComparing(StockTransferItem::getId)).toList();
    }

    private Map<String, InventoryMovement> originalDispatches(StockTransfer transfer, List<StockTransferItem> items) {
        Map<String, InventoryMovement> result = new HashMap<>();
        for (StockTransferItem item : items) {
            InventoryMovement original = movementRepository.findByIdempotencyKey(
                    "TRANSFER_OUT_" + transfer.getId() + "_" + item.getId()).orElseThrow(() ->
                    new BusinessException("TRANSFER_DISPATCH_EVIDENCE_MISSING", HttpStatus.CONFLICT));
            BigDecimal expected = item.getBaseQuantity() == null
                    ? item.getQuantity().negate() : item.getBaseQuantity().negate();
            if (original.getId() == null || !Objects.equals(transfer.getMerchantId(), original.getMerchantId())
                    || !Objects.equals(transfer.getFromStoreId(), original.getStoreId())
                    || !Objects.equals(item.getMerchantProductId(), original.getMerchantProductId())
                    || !"STOCK_TRANSFER".equals(original.getSourceType())
                    || !Objects.equals(transfer.getId(), original.getSourceId())
                    || !Objects.equals(item.getId(), original.getSourceLineId())
                    || original.getMovementType() != MovementType.TRANSFER_OUT
                    || original.getQuantityDelta() == null
                    || original.getQuantityDelta().compareTo(expected) != 0
                    || original.getUnitCost() == null || original.getUnitCost().signum() < 0) {
                throw new BusinessException("TRANSFER_DISPATCH_EVIDENCE_INVALID", HttpStatus.CONFLICT);
            }
            result.put(item.getId(), original);
        }
        return result;
    }

    private void validateBalance(InventoryBalance balance, String merchantId, String storeId, String productId) {
        if (!Objects.equals(merchantId, balance.getMerchantId()) || !Objects.equals(storeId, balance.getStoreId())
                || !Objects.equals(productId, balance.getMerchantProductId())
                || balance.getOnHandQty() == null || balance.getOnHandQty().signum() < 0
                || balance.getAverageUnitCost() == null || balance.getAverageUnitCost().signum() < 0) {
            throw new BusinessException("TRANSFER_BALANCE_INVALID", HttpStatus.CONFLICT);
        }
    }

    private StockTransferResponse mapToResponse(StockTransfer transfer) {
        return mapToResponses(List.of(transfer)).get(0);
    }

    private List<StockTransferResponse> mapToResponses(List<StockTransfer> transfers) {
        List<String> productIds = transfers.stream().flatMap(t -> t.getItems().stream())
                .map(StockTransferItem::getMerchantProductId).distinct().toList();
        Map<String, ProductSummaryDto> productMap = productIds.isEmpty()
                ? Map.of() : catalogApi().getProductSummariesByIds(productIds);
        List<String> itemIds = transfers.stream().flatMap(t -> t.getItems().stream())
                .map(StockTransferItem::getId).filter(Objects::nonNull).toList();
        Map<String, List<StockTransferItemLotAllocation>> allocationsByItem = new HashMap<>();
        if (!itemIds.isEmpty()) {
            for (var allocation : allocationRepository
                    .findByTransferItemIdInOrderByTransferItemIdAscSequenceNoAsc(itemIds)) {
                allocationsByItem.computeIfAbsent(allocation.getTransferItem().getId(),
                        key -> new ArrayList<>()).add(allocation);
            }
        }
        return transfers.stream().map(transfer -> {
            List<StockTransferItemResponse> itemResponses = transfer.getItems().stream()
                    .map(item -> {
                        ProductSummaryDto product = productMap.get(item.getMerchantProductId());
                        var allocations = allocationsByItem.getOrDefault(item.getId(), List.of());
                        BigDecimal received = allocations.isEmpty() ? null : totalReceived(allocations);
                        BigDecimal inTransit = allocations.isEmpty() ? null : allocations.stream()
                                .map(StockTransferItemLotAllocation::remainingQuantity)
                                .reduce(BigDecimal.ZERO, BigDecimal::add);
                        return StockTransferItemResponse.builder()
                                .id(item.getId())
                                .merchantProductId(item.getMerchantProductId())
                                .productName(product != null ? product.name() : null)
                                .sku(product != null ? product.sku() : null)
                                .unitCode(item.getUnitCode() != null ? item.getUnitCode()
                                        : product != null ? product.unitCode() : null)
                                .quantity(item.getQuantity())
                                .conversionRate(item.getConversionRate())
                                .baseUnitCode(item.getBaseUnitCode())
                                .baseQuantity(item.getBaseQuantity())
                                .lotId(item.getLotId())
                                .lotCode(item.getLotCode())
                                .receivedBaseQuantity(received)
                                .inTransitBaseQuantity(inTransit)
                                .lotAllocations(allocations.stream().map(a ->
                                        StockTransferLotAllocationResponse.builder()
                                                .id(a.getId().toString())
                                                .sequenceNo(a.getSequenceNo())
                                                .sourceLotId(a.getSourceLotId())
                                                .sourceLotCode(a.getSourceLotCode())
                                                .destinationLotId(a.getDestinationLotId())
                                                .destinationLotCode(a.getDestinationLotCode())
                                                .baseQuantity(a.getBaseQuantity())
                                                .receivedQuantity(a.getReceivedQuantity())
                                                .returnedQuantity(a.getReturnedQuantity())
                                                .inTransitQuantity(a.remainingQuantity())
                                                .unitCost(a.getUnitCost())
                                                .pickingPolicy(a.getPickingPolicy())
                                                .build()).toList())
                                .notes(item.getNotes())
                                .createdAt(item.getCreatedAt())
                                .build();
                    }).toList();
            return StockTransferResponse.builder()
                    .id(transfer.getId())
                    .merchantId(transfer.getMerchantId())
                    .fromStoreId(transfer.getFromStoreId())
                    .toStoreId(transfer.getToStoreId())
                    .transferNo(transfer.getTransferNo())
                    .status(transfer.getStatus())
                    .notes(transfer.getNotes())
                    .createdByMembershipId(transfer.getCreatedByMembershipId())
                    .dispatchedByMembershipId(transfer.getDispatchedByMembershipId())
                    .receivedByMembershipId(transfer.getReceivedByMembershipId())
                    .dispatchedAt(transfer.getDispatchedAt())
                    .receivedAt(transfer.getReceivedAt())
                    .createdAt(transfer.getCreatedAt())
                    .items(itemResponses)
                    .build();
        }).toList();
    }
}
