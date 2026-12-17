package com.posadvance.platform.inventory.internal.stock.service;

import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.exception.ResourceNotFoundException;
import com.posadvance.platform.inventory.internal.stock.dto.request.StockLotRequest;
import com.posadvance.platform.inventory.internal.stock.dto.request.StoreLotPriorityRequest;
import com.posadvance.platform.inventory.internal.stock.dto.response.StockLotResponse;
import com.posadvance.platform.inventory.internal.stock.dto.response.StoreLotPriorityResponse;
import com.posadvance.platform.inventory.internal.stock.entity.LotBalance;
import com.posadvance.platform.inventory.internal.stock.entity.StockLot;
import com.posadvance.platform.inventory.internal.stock.entity.StoreLotPriority;
import com.posadvance.platform.inventory.internal.stock.repository.LotBalanceRepository;
import com.posadvance.platform.inventory.internal.stock.repository.StockLotRepository;
import com.posadvance.platform.inventory.internal.stock.repository.StoreLotPriorityRepository;
import com.posadvance.platform.product.api.enums.InventoryTrackingMode;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;

@Slf4j
@Service
@RequiredArgsConstructor
public class StockLotService {

    private final StockLotRepository lotRepository;
    private final LotBalanceRepository balanceRepository;
    private final StoreLotPriorityRepository priorityRepository;
    private final com.posadvance.platform.inventory.internal.stock.repository.StockReceiptRepository receiptRepository;
    private final com.posadvance.platform.inventory.internal.inventory.repository.InventoryBalanceRepository inventoryBalanceRepository;
    private final com.posadvance.platform.inventory.internal.inventory.service.InventoryBalanceService balanceService;
    private final CurrentActorContextProvider actorContextProvider;

    @Transactional
    public StockLotResponse createLot(StockLotRequest request) {
        var actor = actorContextProvider.current();
        String merchantId = actor.merchantId();

        Optional<StockLot> existing = lotRepository.findByStoreIdAndMerchantProductIdAndLotCode(
                request.getStoreId(), request.getMerchantProductId(), request.getLotCode());
        if (existing.isPresent()) {
            throw new BusinessException("Mã lô '" + request.getLotCode() + "' đã tồn tại cho sản phẩm này",
                    HttpStatus.CONFLICT);
        }

        java.util.UUID configurationId = null;
        BigDecimal initialOnHand = BigDecimal.ZERO;
        if (request.getReceiptId() != null && !request.getReceiptId().isBlank()) {
            com.posadvance.platform.inventory.internal.stock.entity.StockReceipt receipt = receiptRepository
                    .findByIdAndMerchantIdWithLock(request.getReceiptId(), merchantId)
                    .orElseThrow(() -> new BusinessException(
                            "Chứng từ nhập kho không tồn tại: " + request.getReceiptId(), HttpStatus.BAD_REQUEST));
            if (!receipt.getStoreId().equals(request.getStoreId()) || receipt
                    .getStatus() != com.posadvance.platform.inventory.internal.stock.enums.StockDocumentStatus.POSTED) {
                throw new BusinessException("Chứng từ nhập kho không hợp lệ hoặc chưa được ghi sổ (POSTED)",
                        HttpStatus.BAD_REQUEST);
            }

            BigDecimal itemTotalReceived = receipt.getItems().stream()
                    .filter(it -> it.getMerchantProductId().equals(request.getMerchantProductId()))
                    .map(com.posadvance.platform.inventory.internal.stock.entity.StockReceiptItem::getQuantityReceived)
                    .filter(Objects::nonNull)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);

            if (itemTotalReceived.compareTo(BigDecimal.ZERO) <= 0) {
                throw new BusinessException("Chứng từ nhập kho không chứa sản phẩm: " + request.getMerchantProductId(),
                        HttpStatus.BAD_REQUEST);
            }

            BigDecimal requestedQty = request.getInitialQty() != null ? request.getInitialQty() : BigDecimal.ZERO;
            if (requestedQty.compareTo(BigDecimal.ZERO) <= 0) {
                throw new BusinessException(
                        "Số lượng khởi tạo cho lô hàng phải lớn hơn 0 khi gắn với chứng từ nhập kho",
                        HttpStatus.BAD_REQUEST);
            }

            BigDecimal existingAllocatedQty = lotRepository.sumInitialQtyByReceiptIdAndMerchantProductId(
                    receipt.getId(), request.getMerchantProductId());

            if (existingAllocatedQty.add(requestedQty).compareTo(itemTotalReceived) > 0) {
                throw new BusinessException(
                        "Tổng số lượng các lô (" + existingAllocatedQty.add(requestedQty)
                                + ") vượt quá số lượng trên phiếu nhập (" + itemTotalReceived + ")",
                        HttpStatus.BAD_REQUEST);
            }
            var versions = receipt.getItems().stream()
                    .filter(it -> it.getMerchantProductId().equals(request.getMerchantProductId()))
                    .map(com.posadvance.platform.inventory.internal.stock.entity.StockReceiptItem::getConfigurationId)
                    .distinct().toList();
            if (versions.size() == 1)
                configurationId = versions.getFirst(); // Unknown historical evidence remains null.
            initialOnHand = requestedQty;
        }

        String lotId = UUID.randomUUID().toString();
        StockLot lot = StockLot.builder()
                .lotId(lotId)
                .merchantId(merchantId)
                .storeId(request.getStoreId())
                .merchantProductId(request.getMerchantProductId())
                .lotCode(request.getLotCode().trim())
                .receiptId(request.getReceiptId())
                .receiptItemId(request.getReceiptItemId())
                .supplierName(request.getSupplierName())
                .receivedAt(LocalDateTime.now())
                .manufacturedAt(request.getManufacturedAt())
                .expiryAt(request.getExpiryAt())
                .initialQty(request.getInitialQty())
                .unitCost(request.getUnitCost())
                .status(request.getStatus() != null ? request.getStatus().toUpperCase() : "ACTIVE")
                .build();

        lot.setConfigurationId(configurationId);
        StockLot savedLot = lotRepository.save(lot);

        // Initialize Lot Balance: 0 on-hand unless verified by a POSTED stock receipt
        LotBalance balance = LotBalance.builder()
                .lotBalanceId(UUID.randomUUID().toString())
                .merchantId(merchantId)
                .storeId(request.getStoreId())
                .lotId(lotId)
                .merchantProductId(request.getMerchantProductId())
                .onHandQty(initialOnHand)
                .reservedQty(BigDecimal.ZERO)
                .build();

        balance.setConfigurationId(configurationId);
        LotBalance savedBalance = balanceRepository.save(balance);
        log.info("Khởi tạo Lô hàng thành công: lotId={}, lotCode={}, onHand={}",
                lotId, lot.getLotCode(), savedBalance.getOnHandQty());

        return mapToResponse(savedLot, savedBalance);
    }

    @Transactional
    public StockLotResponse updateLotStatus(String lotId, String status) {
        StockLot lot = lotRepository.findById(lotId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy lô hàng với ID: " + lotId));

        lot.setStatus(status.toUpperCase().trim());
        StockLot saved = lotRepository.save(lot);

        LotBalance balance = balanceRepository.findByLotId(lotId).orElse(null);
        log.info("Cập nhật trạng thái lô hàng {}: status={}", lotId, status);
        return mapToResponse(saved, balance);
    }

    @Transactional(readOnly = true)
    public List<StockLotResponse> listLots(String storeId, String merchantProductId) {
        String merchantId = actorContextProvider.current().merchantId();
        List<StockLot> lots = lotRepository.findByStoreIdAndMerchantProductId(storeId, merchantProductId);
        return lots.stream().filter(lot -> merchantId != null && merchantId.equals(lot.getMerchantId())).map(lot -> {
            LotBalance balance = balanceRepository.findByLotId(lot.getLotId()).orElse(null);
            return mapToResponse(lot, balance);
        }).toList();
    }

    @Transactional
    public StoreLotPriorityResponse setLotPriority(StoreLotPriorityRequest request) {
        var actor = actorContextProvider.current();
        StockLot lot = lotRepository.findById(request.getLotId())
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy lô hàng: " + request.getLotId()));
        // Phân bổ thủ công chỉ áp dụng cho lô thuộc đúng Merchant của actor,
        // đúng cửa hàng và sản phẩm trong yêu cầu; lệch scope coi như không tồn tại.
        // Null-safe fail-closed: thiếu merchant/store/product coi như không tồn tại,
        // không NPE.
        if (actor.merchantId() == null || !actor.merchantId().equals(lot.getMerchantId())
                || request.getStoreId() == null || !request.getStoreId().equals(lot.getStoreId())
                || request.getMerchantProductId() == null
                || !request.getMerchantProductId().equals(lot.getMerchantProductId())) {
            throw new ResourceNotFoundException("Không tìm thấy lô hàng: " + request.getLotId());
        }
        if (request.getPriorityRank() == null || request.getPriorityRank() < 1) {
            throw new BusinessException("priorityRank phải từ 1 trở lên", HttpStatus.BAD_REQUEST);
        }

        Optional<StoreLotPriority> existing = priorityRepository.findByStoreIdAndMerchantProductIdAndLotId(
                request.getStoreId(), request.getMerchantProductId(), request.getLotId());

        StoreLotPriority priority;
        if (existing.isPresent()) {
            priority = existing.get();
            priority.setPriorityRank(request.getPriorityRank());
            priority.setIsActive(Boolean.TRUE.equals(request.getIsActive()));
            priority.setReason(request.getReason());
        } else {
            priority = StoreLotPriority.builder()
                    .priorityId(UUID.randomUUID().toString())
                    .merchantId(actor.merchantId())
                    .storeId(request.getStoreId())
                    .merchantProductId(request.getMerchantProductId())
                    .lotId(request.getLotId())
                    .priorityRank(request.getPriorityRank())
                    .isActive(Boolean.TRUE.equals(request.getIsActive()))
                    .reason(request.getReason())
                    .createdBy(actor.membershipId())
                    .build();
        }

        StoreLotPriority saved = priorityRepository.save(priority);
        log.info("Cấu hình ưu tiên lô hàng thành công: lotId={}, rank={}", request.getLotId(),
                request.getPriorityRank());
        return mapToPriorityResponse(saved);
    }

    @Transactional(readOnly = true)
    public List<StoreLotPriorityResponse> listPriorities(String storeId, String merchantProductId) {
        String merchantId = actorContextProvider.current().merchantId();
        return priorityRepository
                .findByStoreIdAndMerchantProductIdAndIsActiveTrueOrderByPriorityRankAsc(storeId, merchantProductId)
                .stream().filter(pr -> merchantId != null && merchantId.equals(pr.getMerchantId()))
                .map(this::mapToPriorityResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<StockLotResponse> getExpiryReport(String storeId, int days) {
        LocalDateTime threshold = LocalDateTime.now().plusDays(days > 0 ? days : 30);
        String merchantId = actorContextProvider.current().merchantId();
        List<StockLot> lots = lotRepository.findExpiringLots(storeId, threshold);
        return lots.stream().filter(lot -> merchantId != null && merchantId.equals(lot.getMerchantId())).map(lot -> {
            LotBalance balance = balanceRepository.findByLotId(lot.getLotId()).orElse(null);
            return mapToResponse(lot, balance);
        }).toList();
    }

    @Transactional(readOnly = true)
    public Map<String, Object> getLotReconciliation(String storeId) {
        return getLotReconciliation(storeId, null);
    }

    @Transactional(readOnly = true)
    public Map<String, Object> getLotReconciliation(String storeId, String targetProductId) {
        var actor = actorContextProvider.current();
        String merchantId = actor.merchantId();
        List<LotBalance> allStoreLotBalances = balanceRepository.findAll().stream()
                .filter(b -> storeId.equals(b.getStoreId()) && merchantId.equals(b.getMerchantId()))
                .filter(b -> targetProductId == null || targetProductId.isBlank()
                        || targetProductId.equals(b.getMerchantProductId()))
                .toList();

        Map<String, BigDecimal> lotTotals = new HashMap<>();
        for (LotBalance lb : allStoreLotBalances) {
            lotTotals.merge(lb.getMerchantProductId(),
                    lb.getOnHandQty() != null ? lb.getOnHandQty() : BigDecimal.ZERO,
                    BigDecimal::add);
        }

        var invBalances = inventoryBalanceRepository.findByMerchantIdAndStoreId(
                merchantId, storeId, org.springframework.data.domain.Pageable.unpaged()).getContent().stream()
                .filter(inv -> targetProductId == null || targetProductId.isBlank()
                        || targetProductId.equals(inv.getMerchantProductId()))
                .toList();

        List<Map<String, Object>> checks = new ArrayList<>();
        boolean allMatched = true;

        for (var inv : invBalances) {
            String prodId = inv.getMerchantProductId();
            var trackingMode = balanceService.resolveTrackingMode(merchantId, storeId, prodId);
            BigDecimal lotTotal = lotTotals.getOrDefault(prodId, BigDecimal.ZERO);
            BigDecimal invTotal = inv.getOnHandQty() != null ? inv.getOnHandQty() : BigDecimal.ZERO;
            BigDecimal difference = lotTotal.subtract(invTotal);

            boolean matched;
            String status;
            if (trackingMode == InventoryTrackingMode.LOT_TRACKED) {
                matched = (difference.compareTo(BigDecimal.ZERO) == 0);
                status = matched ? "MATCHED" : "MISMATCHED";
                if (!matched)
                    allMatched = false;
            } else {
                if (lotTotal.compareTo(BigDecimal.ZERO) > 0) {
                    matched = false;
                    status = "UNEXPECTED_LOTS_ON_NON_LOT_PRODUCT";
                    allMatched = false;
                } else {
                    matched = true;
                    status = "NOT_APPLICABLE_QUANTITY_TRACKED";
                }
            }

            Map<String, Object> row = new HashMap<>();
            row.put("merchantProductId", prodId);
            row.put("trackingMode", trackingMode != null ? trackingMode.name() : "TRACKED");
            row.put("inventoryBalanceOnHand", invTotal);
            row.put("sumLotBalanceOnHand", lotTotal);
            row.put("difference", difference);
            row.put("status", status);
            row.put("matched", matched);
            checks.add(row);
        }

        Map<String, Object> result = new HashMap<>();
        result.put("storeId", storeId);
        result.put("merchantId", merchantId);
        result.put("allMatched", allMatched);
        result.put("totalCheckedProducts", checks.size());
        result.put("items", checks);
        return result;
    }

    private StockLotResponse mapToResponse(StockLot lot, LotBalance balance) {
        return StockLotResponse.builder()
                .lotId(lot.getLotId())
                .merchantId(lot.getMerchantId())
                .storeId(lot.getStoreId())
                .merchantProductId(lot.getMerchantProductId())
                .lotCode(lot.getLotCode())
                .receiptId(lot.getReceiptId())
                .receiptItemId(lot.getReceiptItemId())
                .supplierName(lot.getSupplierName())
                .receivedAt(lot.getReceivedAt())
                .manufacturedAt(lot.getManufacturedAt())
                .expiryAt(lot.getExpiryAt())
                .initialQty(lot.getInitialQty())
                .unitCost(lot.getUnitCost())
                .status(lot.getStatus())
                .onHandQty(balance != null ? balance.getOnHandQty() : BigDecimal.ZERO)
                .reservedQty(balance != null ? balance.getReservedQty() : BigDecimal.ZERO)
                .createdAt(lot.getCreatedAt())
                .version(lot.getVersion())
                .build();
    }

    private StoreLotPriorityResponse mapToPriorityResponse(StoreLotPriority p) {
        return StoreLotPriorityResponse.builder()
                .priorityId(p.getPriorityId())
                .merchantId(p.getMerchantId())
                .storeId(p.getStoreId())
                .merchantProductId(p.getMerchantProductId())
                .lotId(p.getLotId())
                .priorityRank(p.getPriorityRank())
                .isActive(p.getIsActive())
                .reason(p.getReason())
                .createdBy(p.getCreatedBy())
                .createdAt(p.getCreatedAt())
                .version(p.getVersion())
                .build();
    }
}
