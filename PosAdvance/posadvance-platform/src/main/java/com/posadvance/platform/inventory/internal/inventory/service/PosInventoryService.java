package com.posadvance.platform.inventory.internal.inventory.service;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.inventory.api.dto.PosSaleDeductItemRequest;
import com.posadvance.platform.inventory.api.dto.PosSaleDeductRequest;
import com.posadvance.platform.inventory.api.dto.PosSaleRevertRequest;
import com.posadvance.platform.inventory.api.dto.PosSaleDeductResponse;
import com.posadvance.platform.inventory.api.dto.PosSaleItemCostSnapshot;
import com.posadvance.platform.inventory.internal.inventory.entity.InventoryBalance;
import com.posadvance.platform.inventory.internal.inventory.entity.InventoryMovement;
import com.posadvance.platform.inventory.internal.inventory.enums.MovementType;
import com.posadvance.platform.inventory.internal.inventory.repository.InventoryBalanceRepository;
import com.posadvance.platform.inventory.internal.inventory.repository.InventoryMovementRepository;
import com.posadvance.platform.common.security.SecurityUtils;
import com.posadvance.platform.product.api.enums.InventoryTrackingMode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@Service
public class PosInventoryService {

    private final InventoryBalanceRepository balanceRepository;
    private final InventoryMovementRepository movementRepository;
    private final InventoryBalanceService balanceService;
    private final com.posadvance.platform.inventory.internal.stock.service.SmartPickingService smartPickingService;

    @org.springframework.beans.factory.annotation.Autowired
    public PosInventoryService(
            InventoryBalanceRepository balanceRepository,
            InventoryMovementRepository movementRepository,
            InventoryBalanceService balanceService,
            @org.springframework.beans.factory.annotation.Autowired(required = false) com.posadvance.platform.inventory.internal.stock.service.SmartPickingService smartPickingService) {
        this.balanceRepository = balanceRepository;
        this.movementRepository = movementRepository;
        this.balanceService = balanceService;
        this.smartPickingService = smartPickingService;
    }

    // Compatibility constructor for existing legacy-only unit test fixtures
    public PosInventoryService(
            InventoryBalanceRepository balanceRepository,
            InventoryMovementRepository movementRepository,
            InventoryBalanceService balanceService) {
        this(balanceRepository, movementRepository, balanceService, null);
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public PosSaleDeductResponse deductForSale(PosSaleDeductRequest request) {
        String storeId = request.getStoreId();
        String orderId = request.getOrderId();
        String rootKey = request.getIdempotencyKey();
        List<PosSaleDeductItemRequest> items = request.getItems() != null ? request.getItems()
                : Collections.emptyList();

        String merchantId = SecurityUtils.getCurrentMerchantIdOptional();
        if (merchantId == null || merchantId.isBlank()) {
            if (!items.isEmpty()) {
                Optional<InventoryBalance> sampleBalance = balanceRepository.findByStoreIdAndMerchantProductId(storeId,
                        items.get(0).getMerchantProductId());
                if (sampleBalance.isPresent()) {
                    merchantId = sampleBalance.get().getMerchantId();
                }
            }
        }
        if (merchantId == null) {
            merchantId = SecurityUtils.getCurrentMerchantId();
        }

        String membershipId = SecurityUtils.getCurrentMembershipId();
        if (membershipId == null || membershipId.isBlank()) {
            membershipId = "SYSTEM_POS";
        }

        // 1. Kiểm tra idempotency tổng thể
        List<InventoryMovement> existingMovements = movementRepository.findBySourceTypeAndSourceId("POS_SALE", orderId);
        if (!existingMovements.isEmpty()) {
            validateMovementScope(existingMovements, merchantId, storeId);
            log.info("Đơn hàng POS {} đã trừ tồn kho trước đó (idempotent skip)", orderId);
            return PosSaleDeductResponse.builder()
                    .orderId(orderId)
                    .storeId(storeId)
                    .status("IDEMPOTENT_SKIPPED")
                    .message("Đơn hàng đã được trừ kho trước đó")
                    .processedItemsCount(existingMovements.size())
                    .createdMovementIds(
                            existingMovements.stream().map(InventoryMovement::getId).collect(Collectors.toList()))
                    .costSnapshots(existingMovements.stream()
                            .filter(m -> m.getMovementType() == MovementType.SALE)
                            .map(m -> new PosSaleItemCostSnapshot(m.getSourceLineId(), m.getMerchantProductId(),
                                    m.getQuantityDelta() == null ? null : m.getQuantityDelta().abs(),
                                    m.getUnitCost(), true, m.getId()))
                            .toList())
                    .build();
        }

        LocalDateTime occurredAt = request.getOccurredAt() != null ? request.getOccurredAt() : LocalDateTime.now();

        // 2. Sắp xếp các dòng hàng theo merchantProductId ổn định để chống deadlock cơ
        // sở dữ liệu
        List<PosSaleDeductItemRequest> sortedItems = new ArrayList<>(items);
        sortedItems.sort(Comparator.comparing(PosSaleDeductItemRequest::getMerchantProductId));

        List<String> createdMovementIds = new ArrayList<>();
        List<PosSaleItemCostSnapshot> costSnapshots = new ArrayList<>();
        List<com.posadvance.platform.inventory.api.dto.LotAllocationResultDto> allLotAllocations = new ArrayList<>();
        int deductedCount = 0;
        boolean allUntracked = true;

        for (PosSaleDeductItemRequest item : sortedItems) {
            String productId = item.getMerchantProductId();
            InventoryTrackingMode trackingMode = balanceService.resolveTrackingMode(merchantId, storeId, productId);

            // Nếu cửa hàng hoặc sản phẩm UNTRACKED (mô hình mì ăn liền / kiosk không quản
            // lý tồn)
            if (trackingMode == InventoryTrackingMode.UNTRACKED) {
                log.debug("Bỏ qua trừ kho cho sản phẩm UNTRACKED {} tại store {}", productId, storeId);
                costSnapshots.add(new PosSaleItemCostSnapshot(item.getOrderItemId(), productId,
                        item.getQuantity(), BigDecimal.ZERO, false, null));
                continue;
            }

            allUntracked = false;

            // TRACKED: Kiểm tra tồn kho và trừ nguyên tử
            InventoryBalance balance = balanceRepository.findForSaleUpdate(storeId, productId)
                    .orElseThrow(() -> new BusinessException(
                            "INSUFFICIENT_STOCK: Sản phẩm " + productId + " chưa có tồn kho tại chi nhánh " + storeId,
                            HttpStatus.BAD_REQUEST));

            if (balance.getMerchantId() == null || balance.getMerchantId().isBlank()
                    || !balance.getMerchantId().equals(merchantId)) {
                log.error("Cross-tenant stock deduction rejected: caller merchant={}, balance merchant={}, store={}",
                        merchantId, balance.getMerchantId(), storeId);
                throw new BusinessException("FORBIDDEN: Không có quyền thao tác trên tồn kho của merchant khác", HttpStatus.FORBIDDEN);
            }

            if (balance.getOnHandQty().compareTo(item.getQuantity()) < 0) {
                log.warn("Sản phẩm {} tại store {} không đủ tồn kho: hiện có {}, yêu cầu {}",
                        productId, storeId, balance.getOnHandQty(), item.getQuantity());
                throw new BusinessException(
                        "INSUFFICIENT_STOCK: Sản phẩm " + productId + " không đủ tồn kho (còn: "
                                + balance.getOnHandQty() + ", cần: " + item.getQuantity() + ")",
                        HttpStatus.BAD_REQUEST);
            }

            // Chỉ sản phẩm có chế độ quản lý LOT_TRACKED mới được phân bổ và trừ trên LotBalance theo Smart Picking Policy
            if (smartPickingService != null && trackingMode == InventoryTrackingMode.LOT_TRACKED) {
                List<com.posadvance.platform.inventory.api.dto.LotAllocationResultDto> lotAllocations =
                        smartPickingService.allocateLots(merchantId, storeId, productId, item.getQuantity(), null);
                for (var alloc : lotAllocations) {
                    alloc.setMerchantProductId(productId);
                    alloc.setOrderItemId(item.getOrderItemId());
                }
                allLotAllocations.addAll(lotAllocations);
                log.info("Đã phân bổ {} lô cho sản phẩm LOT_TRACKED {}", lotAllocations.size(), productId);
            }

            // Keep the exact Inventory valuation used by the SALE. Never use the
            // caller's unitCost or a Product/selling price. Explicit zero is valid
            // (receipts accept zero cost); missing/negative cost is not a valuation.
            BigDecimal unitCost = balance.getAverageUnitCost();
            if (unitCost == null || unitCost.signum() < 0) {
                throw new BusinessException("COST_UNAVAILABLE: Không xác định được giá vốn tồn kho cho " + productId,
                        HttpStatus.BAD_REQUEST);
            }
            int rowsUpdated = balanceRepository.atomicDeductStock(balance.getId(), item.getQuantity());
            if (rowsUpdated == 0) {
                log.warn("Xung đột đồng thời khi trừ tồn kho sản phẩm {} tại store {}", productId, storeId);
                throw new BusinessException(
                        "INSUFFICIENT_STOCK: Sản phẩm " + productId + " đã bị trừ bởi giao dịch khác, không đủ tồn kho",
                        HttpStatus.BAD_REQUEST);
            }

            // Ghi nhận biến động SALE âm
            String lineKey = rootKey + "_" + (item.getOrderItemId() != null ? item.getOrderItemId() : productId);
            InventoryMovement movement = InventoryMovement.builder()
                    .merchantId(merchantId)
                    .storeId(storeId)
                    .merchantProductId(productId)
                    .movementType(MovementType.SALE)
                    .quantityDelta(item.getQuantity().negate())
                    .sourceType("POS_SALE")
                    .sourceId(orderId)
                    .sourceLineId(item.getOrderItemId())
                    .unitCost(unitCost)
                    .occurredAt(occurredAt)
                    .createdByMembershipId(membershipId)
                    .idempotencyKey(lineKey)
                    .build();

            InventoryMovement savedMovement = movementRepository.saveAndFlush(movement);
            createdMovementIds.add(savedMovement.getId());
            costSnapshots.add(new PosSaleItemCostSnapshot(item.getOrderItemId(), productId,
                    item.getQuantity(), savedMovement.getUnitCost(), true, savedMovement.getId()));
            deductedCount++;
        }

        String finalStatus = allUntracked ? "BYPASS_UNTRACKED" : "SUCCESS";
        String message = allUntracked ? "Tất cả sản phẩm thuộc chế độ UNTRACKED, không phát sinh trừ kho"
                : "Trừ kho bán hàng POS thành công";

        return PosSaleDeductResponse.builder()
                .orderId(orderId)
                .storeId(storeId)
                .status(finalStatus)
                .message(message)
                .processedItemsCount(deductedCount)
                .createdMovementIds(createdMovementIds)
                .costSnapshots(List.copyOf(costSnapshots))
                .lotAllocations(List.copyOf(allLotAllocations))
                .build();
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public PosSaleDeductResponse revertSale(PosSaleRevertRequest request) {
        String orderId = request.getOrderId();
        String rootKey = request.getIdempotencyKey();
        String requestStoreId = request.getStoreId();

        // 1. Tìm tất cả biến động đã ghi nhận cho đơn hàng POS_SALE này
        List<InventoryMovement> allOrderMovements = movementRepository.findBySourceTypeAndSourceId("POS_SALE", orderId);
        if (!allOrderMovements.isEmpty()) {
            var original = allOrderMovements.get(0);
            String callerMerchant = SecurityUtils.getCurrentMerchantIdOptional();
            String expectedMerchant = callerMerchant != null && !callerMerchant.isBlank()
                    ? callerMerchant : original.getMerchantId();
            String expectedStore = requestStoreId != null && !requestStoreId.isBlank()
                    ? requestStoreId : original.getStoreId();
            validateMovementScope(allOrderMovements, expectedMerchant, expectedStore);
        }

        List<InventoryMovement> saleMovements = allOrderMovements.stream()
                .filter(m -> m.getMovementType() == MovementType.SALE)
                .toList();        if (saleMovements.isEmpty()) {
            boolean allUntracked = true;
            if (request.getItems() != null && !request.getItems().isEmpty()) {
                for (PosSaleDeductItemRequest it : request.getItems()) {
                    InventoryTrackingMode tm = balanceService.resolveTrackingMode(request.getMerchantId(), requestStoreId, it.getMerchantProductId());
                    if (tm != InventoryTrackingMode.UNTRACKED) {
                        allUntracked = false;
                        break;
                    }
                }
            } else {
                allUntracked = false;
            }

            if (allUntracked) {
                log.info("Đơn hàng {} gồm toàn bộ sản phẩm UNTRACKED, bỏ qua hoàn kho (BYPASS_UNTRACKED)", orderId);
                return PosSaleDeductResponse.builder()
                        .orderId(orderId)
                        .storeId(requestStoreId)
                        .status("BYPASS_UNTRACKED")
                        .message("Sản phẩm thuộc chế độ UNTRACKED, không phát sinh hoàn kho")
                        .processedItemsCount(0)
                        .createdMovementIds(Collections.emptyList())
                        .build();
            }

            log.warn("Không tìm thấy giao dịch trừ kho bán hàng hợp lệ (POS_SALE) cho đơn hàng {}", orderId);
            return PosSaleDeductResponse.builder()
                    .orderId(orderId)
                    .storeId(requestStoreId)
                    .status("FAILED")
                    .message("Không tìm thấy giao dịch xuất kho gốc (POS_SALE) để hoàn kho")
                    .processedItemsCount(0)
                    .createdMovementIds(Collections.emptyList())
                    .build();
        }

        // Lấy merchantId và storeId chuẩn từ giao dịch bán gốc
        String merchantId = saleMovements.get(0).getMerchantId();
        String storeId = (requestStoreId != null && !requestStoreId.isBlank()) ? requestStoreId
                : saleMovements.get(0).getStoreId();

        // Kiểm tra tenant isolation nếu có context Security
        String currentMerchantId = SecurityUtils.getCurrentMerchantIdOptional();
        if (currentMerchantId != null && !currentMerchantId.isBlank() && !currentMerchantId.equals(merchantId)) {
            log.error("Truy cập trái phép hoàn kho khác Merchant: caller={}, saleMovementMerchant={}",
                    currentMerchantId, merchantId);
            throw new BusinessException("FORBIDDEN: Không có quyền truy cập dữ liệu hoàn kho của merchant khác",
                    HttpStatus.FORBIDDEN);
        }

        String membershipId = SecurityUtils.getCurrentMembershipId();
        if (membershipId == null || membershipId.isBlank()) {
            membershipId = saleMovements.get(0).getCreatedByMembershipId();
            if (membershipId == null) {
                membershipId = "SYSTEM_REVERT";
            }
        }

        if (request.getMerchantId() != null && !merchantId.equals(request.getMerchantId())) {
            throw new BusinessException("FORBIDDEN: Merchant does not match original SALE", HttpStatus.FORBIDDEN);
        }
        if (rootKey == null || rootKey.isBlank()) {
            throw new BusinessException("INVALID_REVERT_KEY", HttpStatus.BAD_REQUEST);
        }
        // Serialize all compensation identities on the same immutable SALE evidence.
        // Read returns again AFTER acquiring locks (READ COMMITTED), not from the earlier snapshot.
        var lockedSales = movementRepository.lockOriginalSales(orderId, merchantId, storeId);
        if (lockedSales.isEmpty()) throw new IllegalStateException("Original SALE evidence disappeared");
        allOrderMovements = movementRepository.findBySourceTypeAndSourceId("POS_SALE", orderId);
        validateMovementScope(allOrderMovements, merchantId, storeId);
        var plan = SaleReversalLedger.plan(lockedSales, allOrderMovements, request);
        // Phan bo lo phai khop tung dong plan; replay plan rong khong hoan lo lai.
        var lotAllocations = request.getLotAllocations() == null
                ? List.<com.posadvance.platform.inventory.api.dto.LotAllocationResultDto>of()
                : request.getLotAllocations();
        if (!plan.isEmpty() && !lotAllocations.isEmpty()) {
            var seenLots = new java.util.HashSet<String>();
            for (var alloc : lotAllocations) {
                if (alloc.getLotId() == null || alloc.getAllocatedQty() == null
                        || alloc.getAllocatedQty().signum() <= 0
                        || !seenLots.add(alloc.getOrderItemId() + ":" + alloc.getLotId())) {
                    throw new BusinessException("RETURN_LOT_ALLOCATION_INVALID", HttpStatus.BAD_REQUEST);
                }
            }
            for (var entry : plan) {
                var entryLots = lotAllocations.stream()
                        .filter(a -> entry.sale().getSourceLineId() != null
                                && entry.sale().getSourceLineId().equals(a.getOrderItemId())
                                && entry.sale().getMerchantProductId().equals(a.getMerchantProductId()))
                        .toList();
                if (!entryLots.isEmpty()) {
                    BigDecimal lotTotal = entryLots.stream()
                            .map(com.posadvance.platform.inventory.api.dto.LotAllocationResultDto::getAllocatedQty)
                            .reduce(BigDecimal.ZERO, BigDecimal::add);
                    if (lotTotal.compareTo(entry.quantity()) != 0) {
                        throw new BusinessException("RETURN_LOT_ALLOCATION_MISMATCH", HttpStatus.CONFLICT);
                    }
                }
            }
            boolean unmatched = lotAllocations.stream().anyMatch(a -> plan.stream().noneMatch(e ->
                    e.sale().getSourceLineId() != null
                            && e.sale().getSourceLineId().equals(a.getOrderItemId())
                            && e.sale().getMerchantProductId().equals(a.getMerchantProductId())));
            if (unmatched) {
                throw new BusinessException("RETURN_LOT_ALLOCATION_MISMATCH", HttpStatus.CONFLICT);
            }
        }
        List<String> createdMovementIds = new ArrayList<>();
        for (var entry : plan) {
            var sale = entry.sale();
            var balance = balanceRepository.findByStoreIdAndMerchantProductId(storeId, sale.getMerchantProductId())
                    .orElseThrow(() -> new IllegalStateException("Original SALE balance is missing"));
            if (!merchantId.equals(balance.getMerchantId()) || !storeId.equals(balance.getStoreId())) {
                throw new BusinessException("FORBIDDEN: Balance is outside SALE scope", HttpStatus.FORBIDDEN);
            }
            if (balanceRepository.atomicReturnAtCost(balance.getId(), merchantId, storeId,
                    entry.quantity(), sale.getUnitCost()) != 1) {
                throw new IllegalStateException("Inventory return update did not affect exactly one balance");
            }
            var requestItem = request.getItems() == null ? null : request.getItems().stream()
                    .filter(i -> sale.getSourceLineId() != null
                            && sale.getSourceLineId().equals(i.getOrderItemId()))
                    .findFirst().orElse(null);
            var entryLots = lotAllocations.stream()
                    .filter(a -> sale.getSourceLineId() != null
                            && sale.getSourceLineId().equals(a.getOrderItemId()))
                    .toList();
            var saved = movementRepository.saveAndFlush(InventoryMovement.builder()
                    .merchantId(merchantId).storeId(storeId).merchantProductId(sale.getMerchantProductId())
                    .movementType(MovementType.SALE_RETURN).quantityDelta(entry.quantity())
                    .unitCode(requestItem == null ? null : requestItem.getUnitCode())
                    .transactionQuantity(requestItem == null ? null : requestItem.getTransactionQuantity())
                    .conversionRate(requestItem == null ? null : requestItem.getConversionRate())
                    .baseUnitCode(requestItem == null ? null : requestItem.getBaseUnitCode())
                    .lotId(entryLots.size() == 1 ? entryLots.get(0).getLotId() : null)
                    .sourceType("POS_SALE").sourceId(orderId).sourceLineId(sale.getSourceLineId())
                    .unitCost(sale.getUnitCost()).reversalOfMovementId(sale.getId())
                    .configurationId(sale.getConfigurationId()).reservationId(sale.getReservationId())
                    .lineCogs(sale.getUnitCost().multiply(entry.quantity()).setScale(4,java.math.RoundingMode.HALF_UP)).costingMethod(sale.getCostingMethod())
                    .occurredAt(LocalDateTime.now()).createdByMembershipId(membershipId)
                    .idempotencyKey(entry.key()).build());
            createdMovementIds.add(saved.getId());
        }

        // Chi hoan lo khi plan thuc thi lan dau; replay khong cong ton lo lan hai.
        if (!plan.isEmpty() && !lotAllocations.isEmpty()) {
            if (smartPickingService == null) {
                throw new IllegalStateException("RETURN_LOT_RESTORE_UNAVAILABLE");
            }
            for (var alloc : lotAllocations) {
                smartPickingService.restoreLot(merchantId, storeId, alloc.getMerchantProductId(),
                        alloc.getLotId(), alloc.getAllocatedQty());
            }
        }

        return PosSaleDeductResponse.builder().orderId(orderId).storeId(storeId)
                .status(plan.isEmpty() ? "IDEMPOTENT_SKIPPED" : "SUCCESS")
                .message(plan.isEmpty() ? "Compensation already applied" : "SALE stock restored at original cost")
                .processedItemsCount(plan.size()).createdMovementIds(createdMovementIds).build();
    }

    private void validateMovementScope(List<InventoryMovement> movements, String merchantId, String storeId) {
        if (merchantId == null || merchantId.isBlank() || storeId == null || storeId.isBlank()
                || movements.stream().anyMatch(m -> !merchantId.equals(m.getMerchantId()) || !storeId.equals(m.getStoreId()))) {
            throw new BusinessException("FORBIDDEN: Giao dịch tồn kho không thuộc Merchant/Store đang thao tác", HttpStatus.FORBIDDEN);
        }
    }
}
