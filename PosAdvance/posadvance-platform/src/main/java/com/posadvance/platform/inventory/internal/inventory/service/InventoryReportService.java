package com.posadvance.platform.inventory.internal.inventory.service;

import org.springframework.http.HttpStatus;

import com.posadvance.platform.common.exception.BusinessException;

import com.posadvance.platform.catalog.api.dto.ProductSummaryDto;
import com.posadvance.platform.common.security.SecurityUtils;
import com.posadvance.platform.inventory.internal.inventory.dto.request.InventoryReportQueryRequest;
import com.posadvance.platform.inventory.internal.inventory.dto.response.InventoryReportItemResponse;
import com.posadvance.platform.inventory.internal.inventory.entity.InventoryBalance;
import com.posadvance.platform.inventory.internal.inventory.entity.InventoryMovement;
import com.posadvance.platform.inventory.internal.inventory.enums.MovementType;
import com.posadvance.platform.inventory.internal.inventory.repository.InventoryBalanceRepository;
import com.posadvance.platform.inventory.internal.inventory.repository.InventoryMovementRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class InventoryReportService {

    private final InventoryMovementRepository movementRepository;
    private final InventoryBalanceRepository balanceRepository;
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


    @Transactional(readOnly = true)
    public List<InventoryReportItemResponse> generateReport(InventoryReportQueryRequest request) {
        String merchantId = SecurityUtils.getCurrentMerchantId();
        String storeId = request.getStoreId();
        String productIdFilter = request.getMerchantProductId();
        LocalDateTime fromDate = request.getFromDate();
        LocalDateTime toDate = request.getToDate();

        // 1. Lấy tất cả biến động trong khoảng thời gian
        List<InventoryMovement> movements = movementRepository.findMovementsForReport(
                merchantId, storeId, productIdFilter, fromDate, toDate);

        // 2. Thu thập danh sách sản phẩm liên quan
        Set<String> productIds = movements.stream()
                .map(InventoryMovement::getMerchantProductId)
                .collect(Collectors.toSet());

        if (productIdFilter != null && !productIdFilter.isBlank()) {
            productIds.add(productIdFilter);
        }

        if (productIds.isEmpty()) {
            return Collections.emptyList();
        }

        Map<String, ProductSummaryDto> productMap = catalogApi().getProductSummariesByIds(productIds);

        Map<String, List<InventoryMovement>> movementsByProduct = movements.stream()
                .collect(Collectors.groupingBy(InventoryMovement::getMerchantProductId));

        List<InventoryReportItemResponse> result = new ArrayList<>();

        for (String prodId : productIds) {
            ProductSummaryDto product = productMap.get(prodId);
            List<InventoryMovement> prodMovements = movementsByProduct.getOrDefault(prodId, Collections.emptyList());

            // Tồn đầu kỳ = tổng delta trước fromDate
            BigDecimal openingQty = BigDecimal.ZERO;
            if (storeId != null && !storeId.isBlank()) {
                openingQty = movementRepository.sumDeltaPriorTo(merchantId, storeId, prodId, fromDate);
                if (openingQty == null) {
                    openingQty = BigDecimal.ZERO;
                }
            }

            BigDecimal receiptQty = BigDecimal.ZERO;
            BigDecimal transferInQty = BigDecimal.ZERO;
            BigDecimal saleReturnQty = BigDecimal.ZERO;
            BigDecimal adjustmentInQty = BigDecimal.ZERO;

            BigDecimal saleQty = BigDecimal.ZERO;
            BigDecimal transferOutQty = BigDecimal.ZERO;
            BigDecimal damageQty = BigDecimal.ZERO;
            BigDecimal adjustmentOutQty = BigDecimal.ZERO;

            for (InventoryMovement m : prodMovements) {
                BigDecimal delta = m.getQuantityDelta();
                MovementType type = m.getMovementType();

                switch (type) {
                    case RECEIPT, OPENING_BALANCE -> receiptQty = receiptQty.add(delta);
                    case TRANSFER_IN -> transferInQty = transferInQty.add(delta);
                    case SALE_RETURN -> saleReturnQty = saleReturnQty.add(delta);
                    case ADJUSTMENT_IN -> adjustmentInQty = adjustmentInQty.add(delta);
                    case SALE -> saleQty = saleQty.add(delta.abs());
                    case TRANSFER_OUT -> transferOutQty = transferOutQty.add(delta.abs());
                    case DAMAGE_OUT, INTERNAL_USE, SUPPLIER_RETURN, OTHER_OUT -> damageQty = damageQty.add(delta.abs());
                    case ADJUSTMENT_OUT -> adjustmentOutQty = adjustmentOutQty.add(delta.abs());
                }
            }

            BigDecimal totalIn = receiptQty.add(transferInQty).add(saleReturnQty).add(adjustmentInQty);
            BigDecimal totalOut = saleQty.add(transferOutQty).add(damageQty).add(adjustmentOutQty);
            BigDecimal closingQty = openingQty.add(totalIn).subtract(totalOut);

            // Tồn trên sổ thực tế
            BigDecimal currentOnHand = BigDecimal.ZERO;
            if (storeId != null && !storeId.isBlank()) {
                Optional<InventoryBalance> balanceOpt = balanceRepository.findByStoreIdAndMerchantProductId(storeId, prodId);
                if (balanceOpt.isPresent()) {
                    currentOnHand = balanceOpt.get().getOnHandQty();
                }
            }

            BigDecimal discrepancy = currentOnHand.subtract(closingQty);

            result.add(InventoryReportItemResponse.builder()
                    .merchantProductId(prodId)
                    .productName(product != null ? product.name() : null)
                    .sku(product != null ? product.sku() : null)
                    .unitCode(product != null ? product.unitCode() : null)
                    .openingQty(openingQty)
                    .receiptQty(receiptQty)
                    .transferInQty(transferInQty)
                    .saleReturnQty(saleReturnQty)
                    .adjustmentInQty(adjustmentInQty)
                    .saleQty(saleQty)
                    .transferOutQty(transferOutQty)
                    .damageQty(damageQty)
                    .adjustmentOutQty(adjustmentOutQty)
                    .closingQty(closingQty)
                    .currentOnHandQty(currentOnHand)
                    .discrepancy(discrepancy)
                    .build());
        }

        return result;
    }
}
