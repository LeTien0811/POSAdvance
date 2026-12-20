package com.posadvance.platform.inventory.internal.stock.service;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.inventory.api.dto.LotAllocationResultDto;
import com.posadvance.platform.inventory.internal.stock.dto.response.LotAllocationPreviewResponse;
import com.posadvance.platform.inventory.internal.stock.entity.LotBalance;
import com.posadvance.platform.inventory.internal.stock.entity.StockLot;
import com.posadvance.platform.inventory.internal.stock.entity.StoreLotPriority;
import com.posadvance.platform.inventory.internal.stock.repository.LotBalanceRepository;
import com.posadvance.platform.inventory.internal.stock.repository.StockLotRepository;
import com.posadvance.platform.inventory.internal.stock.repository.StoreLotPriorityRepository;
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
public class SmartPickingService {
    @jakarta.persistence.PersistenceContext private jakarta.persistence.EntityManager entityManager;

    private final StockLotRepository lotRepository;
    private final LotBalanceRepository lotBalanceRepository;
    private final StoreLotPriorityRepository priorityRepository;

    @Transactional(readOnly = true)
    public LotAllocationPreviewResponse previewAllocation(
            String merchantId,
            String storeId,
            String merchantProductId,
            BigDecimal requestedQty,
            String policy
    ) {
        if (requestedQty == null || requestedQty.compareTo(BigDecimal.ZERO) <= 0) {
            return LotAllocationPreviewResponse.builder()
                    .merchantProductId(merchantProductId)
                    .storeId(storeId)
                    .requestedQty(requestedQty != null ? requestedQty : BigDecimal.ZERO)
                    .totalAllocatedQty(BigDecimal.ZERO)
                    .shortageQty(BigDecimal.ZERO)
                    .isFullyAllocated(true)
                    .pickingPolicy(policy)
                    .allocatedLots(Collections.emptyList())
                    .build();
        }

        String effectivePolicy = (policy != null && !policy.isBlank()) ? policy.toUpperCase() : "FEFO";
        LocalDateTime now = LocalDateTime.now();

        List<StockLot> candidateLots = resolveCandidateLots(storeId, merchantProductId, effectivePolicy, now);

        BigDecimal remaining = requestedQty;
        BigDecimal totalAllocated = BigDecimal.ZERO;
        List<LotAllocationResultDto> allocations = new ArrayList<>();

        for (StockLot lot : candidateLots) {
            if (remaining.compareTo(BigDecimal.ZERO) <= 0) {
                break;
            }

            LotBalance balance = lotBalanceRepository.findByLotId(lot.getLotId()).orElse(null);
            if (balance == null || balance.getOnHandQty().compareTo(BigDecimal.ZERO) <= 0) {
                continue;
            }

            if(!merchantId.equals(lot.getMerchantId()) || !storeId.equals(lot.getStoreId()) || !merchantProductId.equals(lot.getMerchantProductId())
                || !merchantId.equals(balance.getMerchantId()) || !storeId.equals(balance.getStoreId()) || !merchantProductId.equals(balance.getMerchantProductId()))
                throw new BusinessException("LOT_SCOPE_MISMATCH",HttpStatus.CONFLICT);
            BigDecimal available = balance.getOnHandQty().subtract(balance.getReservedQty());
            if(available.signum()<0)throw new BusinessException("LOT_RESERVED_CAPACITY_DRIFT",HttpStatus.CONFLICT);
            BigDecimal toTake = remaining.min(available);

            remaining = remaining.subtract(toTake);
            totalAllocated = totalAllocated.add(toTake);

            allocations.add(LotAllocationResultDto.builder()
                    .lotId(lot.getLotId())
                    .lotCode(lot.getLotCode())
                    .allocatedQty(toTake)
                    .unitCost(lot.getUnitCost())
                    .expiryAt(lot.getExpiryAt())
                    .pickingPolicy(effectivePolicy)
                    .certaintyLevel("POLICY_ASSUMED")
                    .build());
        }

        BigDecimal shortage = remaining.max(BigDecimal.ZERO);
        boolean isFully = shortage.compareTo(BigDecimal.ZERO) == 0;

        return LotAllocationPreviewResponse.builder()
                .merchantProductId(merchantProductId)
                .storeId(storeId)
                .requestedQty(requestedQty)
                .totalAllocatedQty(totalAllocated)
                .shortageQty(shortage)
                .isFullyAllocated(isFully)
                .pickingPolicy(effectivePolicy)
                .allocatedLots(allocations)
                .build();
    }

    @Transactional
    public List<LotAllocationResultDto> allocateLots(
            String merchantId,
            String storeId,
            String merchantProductId,
            BigDecimal requestedQty,
            String policy
    ) {
        if (requestedQty == null || requestedQty.compareTo(BigDecimal.ZERO) <= 0) {
            return Collections.emptyList();
        }

        String effectivePolicy = (policy != null && !policy.isBlank()) ? policy.toUpperCase() : "FEFO";
        LocalDateTime now = LocalDateTime.now();

        List<StockLot> candidateLots = resolveCandidateLots(storeId, merchantProductId, effectivePolicy, now);

        if (candidateLots.isEmpty()) {
            log.warn("Không tìm thấy lô hàng hợp lệ nào cho sản phẩm {} tại store {}", merchantProductId, storeId);
            throw new BusinessException("Không có lô hàng khả dụng cho sản phẩm: " + merchantProductId, HttpStatus.BAD_REQUEST);
        }

        for(var lot:candidateLots.stream().sorted(Comparator.comparing(StockLot::getLotId)).toList())entityManager.refresh(lot,jakarta.persistence.LockModeType.PESSIMISTIC_READ);
        for(var lot:candidateLots.stream().sorted(Comparator.comparing(StockLot::getLotId)).toList())
            lotBalanceRepository.findByLotIdWithLock(lot.getLotId()).ifPresent(b->entityManager.refresh(b,jakarta.persistence.LockModeType.PESSIMISTIC_WRITE));
        candidateLots.removeIf(l->!"ACTIVE".equals(l.getStatus()) || (l.getExpiryAt()!=null && !l.getExpiryAt().isAfter(LocalDateTime.now())));
        // 2. Allocate quantities across lots
        BigDecimal remaining = requestedQty;
        List<LotAllocationResultDto> allocations = new ArrayList<>();

        for (StockLot lot : candidateLots) {
            if (remaining.compareTo(BigDecimal.ZERO) <= 0) {
                break;
            }

            LotBalance balance = lotBalanceRepository.findByLotIdWithLock(lot.getLotId())
                    .orElse(null);

            if (balance == null || balance.getOnHandQty().compareTo(BigDecimal.ZERO) <= 0) {
                continue;
            }

            if(!merchantId.equals(lot.getMerchantId()) || !storeId.equals(lot.getStoreId()) || !merchantProductId.equals(lot.getMerchantProductId())
                || !merchantId.equals(balance.getMerchantId()) || !storeId.equals(balance.getStoreId()) || !merchantProductId.equals(balance.getMerchantProductId()))
                throw new BusinessException("LOT_SCOPE_MISMATCH",HttpStatus.CONFLICT);
            BigDecimal available = balance.getOnHandQty().subtract(balance.getReservedQty());
            if(available.signum()<0)throw new BusinessException("LOT_RESERVED_CAPACITY_DRIFT",HttpStatus.CONFLICT);
            BigDecimal toTake = remaining.min(available);

            balance.setOnHandQty(balance.getOnHandQty().subtract(toTake));
            lotBalanceRepository.saveAndFlush(balance);

            remaining = remaining.subtract(toTake);

            String certainty = "POLICY_ASSUMED";
            allocations.add(LotAllocationResultDto.builder()
                    .lotId(lot.getLotId())
                    .lotCode(lot.getLotCode())
                    .allocatedQty(toTake)
                    .unitCost(lot.getUnitCost())
                    .expiryAt(lot.getExpiryAt())
                    .pickingPolicy(effectivePolicy)
                    .certaintyLevel(certainty)
                    .build());

            log.info("Phân bổ lô {}: số lượng={}, đơn giá={}, còn lại={}",
                    lot.getLotCode(), toTake, lot.getUnitCost(), remaining);
        }

        if (remaining.compareTo(BigDecimal.ZERO) > 0) {
            log.warn("Lô hàng không đủ số lượng: cần {}, còn thiếu {}", requestedQty, remaining);
            throw new BusinessException(
                    "Không đủ tồn kho khả dụng trong các lô hợp lệ để phân bổ (thiếu " + remaining + ")",
                    HttpStatus.BAD_REQUEST
            );
        }

        return allocations;
    }

    @Transactional(readOnly = true)
    public boolean hasLots(String storeId, String merchantProductId) {
        return !lotRepository.findByStoreIdAndMerchantProductId(storeId, merchantProductId).isEmpty();
    }

    /** Hoan lo co kiem scope Chuoi/Diem/san pham; thieu bang chung thi loi,
     *  khong im lang bo qua (6A-5a). */
    @Transactional
    public void restoreLot(String merchantId, String storeId, String merchantProductId,
                           String lotId, BigDecimal quantity) {
        if (lotId == null || quantity == null || quantity.signum() <= 0) {
            throw new BusinessException("RETURN_LOT_ALLOCATION_INVALID", HttpStatus.BAD_REQUEST);
        }
        StockLot lot = lotRepository.findById(lotId)
                .orElseThrow(() -> new BusinessException("RETURN_LOT_NOT_FOUND", HttpStatus.CONFLICT));
        if (!merchantId.equals(lot.getMerchantId()) || !storeId.equals(lot.getStoreId())
                || !merchantProductId.equals(lot.getMerchantProductId())) {
            throw new BusinessException("RETURN_LOT_SCOPE_MISMATCH", HttpStatus.FORBIDDEN);
        }
        LotBalance balance = lotBalanceRepository.findByLotIdWithLock(lotId)
                .orElseThrow(() -> new BusinessException("RETURN_LOT_BALANCE_MISSING", HttpStatus.CONFLICT));
        if (!merchantId.equals(balance.getMerchantId()) || !storeId.equals(balance.getStoreId())
                || !merchantProductId.equals(balance.getMerchantProductId())) {
            throw new BusinessException("RETURN_LOT_SCOPE_MISMATCH", HttpStatus.FORBIDDEN);
        }
        BigDecimal current = balance.getOnHandQty() != null ? balance.getOnHandQty() : BigDecimal.ZERO;
        balance.setOnHandQty(current.add(quantity));
        lotBalanceRepository.saveAndFlush(balance);
    }

    @Transactional
    public void restoreLot(String lotId, BigDecimal quantity) {
        if (lotId == null || quantity == null || quantity.compareTo(BigDecimal.ZERO) <= 0) {
            return;
        }
        LotBalance balance = lotBalanceRepository.findByLotIdWithLock(lotId).orElse(null);
        if (balance != null) {
            BigDecimal current = balance.getOnHandQty() != null ? balance.getOnHandQty() : BigDecimal.ZERO;
            balance.setOnHandQty(current.add(quantity));
            lotBalanceRepository.saveAndFlush(balance);
            log.info("Hoàn tồn lô hàng {}: số lượng hoàn={}, tồn sau hoàn={}",
                    lotId, quantity, balance.getOnHandQty());
        }
    }

    private List<StockLot> resolveCandidateLots(String storeId, String merchantProductId, String effectivePolicy, LocalDateTime now) {
        List<StockLot> candidateLots = new ArrayList<>();
        Set<String> addedLotIds = new HashSet<>();

        // StoreLotPriority candidates first
        List<StoreLotPriority> priorities = priorityRepository
                .findByStoreIdAndMerchantProductIdAndIsActiveTrueOrderByPriorityRankAsc(storeId, merchantProductId);

        for (StoreLotPriority p : priorities) {
            lotRepository.findById(p.getLotId()).ifPresent(lot -> {
                if ("ACTIVE".equalsIgnoreCase(lot.getStatus()) && (lot.getExpiryAt() == null || lot.getExpiryAt().isAfter(now))) {
                    if (addedLotIds.add(lot.getLotId())) {
                        candidateLots.add(lot);
                    }
                }
            });
        }

        // Fallback picking policy (FEFO or FIFO)
        List<StockLot> fallbackLots = "FIFO".equalsIgnoreCase(effectivePolicy)
                ? lotRepository.findAvailableLotsForFifo(storeId, merchantProductId, now)
                : lotRepository.findAvailableLotsForFefo(storeId, merchantProductId, now);

        for (StockLot lot : fallbackLots) {
            if (addedLotIds.add(lot.getLotId())) {
                candidateLots.add(lot);
            }
        }
        return candidateLots;
    }
}
