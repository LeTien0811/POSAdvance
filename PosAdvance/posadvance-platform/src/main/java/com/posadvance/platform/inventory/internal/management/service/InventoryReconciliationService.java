package com.posadvance.platform.inventory.internal.management.service;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.security.SecurityUtils;
import com.posadvance.platform.inventory.internal.inventory.entity.InventoryBalance;
import com.posadvance.platform.inventory.internal.inventory.repository.InventoryBalanceRepository;
import com.posadvance.platform.inventory.internal.inventory.repository.InventoryMovementRepository;
import com.posadvance.platform.inventory.internal.management.dto.InventoryReconciliationDto;
import com.posadvance.platform.inventory.internal.management.dto.ReconciliationStatus;
import com.posadvance.platform.merchant.api.dto.StoreQueryDto;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;
import com.posadvance.platform.product.api.MerchantProductQueryApi;
import com.posadvance.platform.catalog.api.dto.ProductSummaryDto;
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

/**
 * Service đối soát tồn kho độc lập (Inventory Reconciliation Engine).
 * Đối chiếu số dư hiện tại trong InventoryBalance với tổng biến động hợp lệ trong InventoryMovement.
 * Thuần túy READ-ONLY: Không tự động sửa số dư, không tự tạo movement bù sai lệch,
 * phát hiện và gắn nhãn chính xác MATCHED, MISMATCHED, INSUFFICIENT_HISTORY, UNSUPPORTED_POLICY.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class InventoryReconciliationService {

    private final InventoryBalanceRepository balanceRepository;
    private final InventoryMovementRepository movementRepository;
    private final MerchantProductQueryApi merchantProductQueryApi;
    private final MerchantQueryApi merchantQueryApi;

    @Transactional(readOnly = true)
    public Page<InventoryReconciliationDto> reconcileStore(String storeId, Pageable pageable) {
        if (storeId == null || storeId.isBlank()) {
            throw new BusinessException("storeId là bắt buộc để thực hiện đối soát", HttpStatus.BAD_REQUEST);
        }

        String merchantId = SecurityUtils.getCurrentMerchantId();
        String membershipId = SecurityUtils.getCurrentMembershipId();
        validateStoreAccess(merchantId, membershipId, storeId);

        String storeName = merchantQueryApi.findStoreById(storeId)
                .map(StoreQueryDto::storeName)
                .orElse(storeId);

        Page<InventoryBalance> balancePage = balanceRepository.findByMerchantIdAndStoreId(merchantId, storeId, pageable);
        if (balancePage.isEmpty()) {
            return Page.empty(pageable);
        }

        List<InventoryBalance> balances = balancePage.getContent();
        Set<String> productIds = balances.stream().map(InventoryBalance::getMerchantProductId).collect(Collectors.toSet());

        // Batch products
        Map<String, ProductSummaryDto> productMap = merchantProductQueryApi.getProductSummariesByIds(productIds);

        // Batch movements aggregation
        List<Object[]> movementAggRows = movementRepository.aggregateMovementsForReconciliation(merchantId, storeId, productIds);
        Map<String, BigDecimal> calculatedQtyMap = new HashMap<>();
        Map<String, Long> movementCountMap = new HashMap<>();
        Map<String, Boolean> openingBalanceMap = new HashMap<>();

        for (Object[] row : movementAggRows) {
            String pId = (String) row[0];
            BigDecimal sumDelta = (row[1] instanceof BigDecimal b) ? b : (row[1] != null ? new BigDecimal(row[1].toString()) : BigDecimal.ZERO);
            long count = ((Number) row[2]).longValue();
            long openingCount = ((Number) row[3]).longValue();

            calculatedQtyMap.put(pId, sumDelta);
            movementCountMap.put(pId, count);
            openingBalanceMap.put(pId, openingCount > 0);
        }

        LocalDateTime now = LocalDateTime.now();

        return balancePage.map(bal -> {
            String pId = bal.getMerchantProductId();
            ProductSummaryDto prod = productMap.get(pId);
            String prodName = prod != null ? prod.name() : pId;
            String sku = prod != null ? prod.sku() : "-";
            String unitCode = prod != null ? prod.unitCode() : "-";

            // Nếu sản phẩm không quản lý tồn kho
            if (prod != null && !prod.trackInventory()) {
                return new InventoryReconciliationDto(
                        merchantId,
                        storeId,
                        storeName,
                        pId,
                        prodName,
                        sku,
                        unitCode,
                        bal.getOnHandQty(),
                        BigDecimal.ZERO,
                        BigDecimal.ZERO,
                        ReconciliationStatus.UNSUPPORTED_POLICY,
                        false,
                        0,
                        now,
                        "Sản phẩm được cấu hình UNTRACKED (không quản lý tồn kho)"
                );
            }

            BigDecimal currentOnHand = bal.getOnHandQty() != null ? bal.getOnHandQty() : BigDecimal.ZERO;
            BigDecimal calculatedOnHand = calculatedQtyMap.getOrDefault(pId, BigDecimal.ZERO);
            long movementCount = movementCountMap.getOrDefault(pId, 0L);
            boolean hasOpeningBalance = openingBalanceMap.getOrDefault(pId, false);

            BigDecimal difference = currentOnHand.subtract(calculatedOnHand);

            ReconciliationStatus status;
            String details;

            if (difference.compareTo(BigDecimal.ZERO) == 0) {
                status = ReconciliationStatus.MATCHED;
                details = "Số dư tồn kho khớp hoàn toàn với tổng biến động ghi nhận (" + movementCount + " movements)";
            } else if (!hasOpeningBalance && movementCount == 0 && currentOnHand.compareTo(BigDecimal.ZERO) > 0) {
                status = ReconciliationStatus.INSUFFICIENT_HISTORY;
                details = "Thiếu dữ liệu lịch sử hoặc chưa lập phiếu số dư đầu kỳ (Opening Balance)";
            } else {
                status = ReconciliationStatus.MISMATCHED;
                details = String.format("Sai lệch tồn kho: Thực tế = %s, Tính toán từ biến động = %s, Chênh lệch = %s",
                        currentOnHand, calculatedOnHand, difference);
            }

            return new InventoryReconciliationDto(
                    merchantId,
                    storeId,
                    storeName,
                    pId,
                    prodName,
                    sku,
                    unitCode,
                    currentOnHand,
                    calculatedOnHand,
                    difference,
                    status,
                    hasOpeningBalance,
                    movementCount,
                    now,
                    details
            );
        });
    }

    private void validateStoreAccess(String merchantId, String membershipId, String storeId) {
        if (!merchantQueryApi.isStoreActive(merchantId, storeId)) {
            throw new BusinessException("Cửa hàng không tồn tại hoặc đã ngừng hoạt động: " + storeId, HttpStatus.BAD_REQUEST);
        }
        if (!merchantQueryApi.isStoreAssignedAndActive(membershipId, storeId)) {
            throw new BusinessException("Bạn không có quyền truy cập cửa hàng này: " + storeId, HttpStatus.FORBIDDEN);
        }
    }
}

