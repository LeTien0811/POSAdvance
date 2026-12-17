package com.posadvance.platform.inventory.internal.inventory.service;

import org.springframework.http.HttpStatus;

import com.posadvance.platform.common.exception.BusinessException;

import com.posadvance.platform.catalog.api.dto.ProductSummaryDto;
import com.posadvance.platform.product.api.enums.InventoryTrackingMode;
import com.posadvance.platform.common.exception.ResourceNotFoundException;
import com.posadvance.platform.common.security.SecurityUtils;
import com.posadvance.platform.inventory.internal.inventory.dto.response.InventoryBalanceResponse;
import com.posadvance.platform.inventory.internal.inventory.entity.InventoryBalance;
import com.posadvance.platform.inventory.internal.inventory.repository.InventoryBalanceRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class InventoryBalanceService {

    private final InventoryBalanceRepository balanceRepository;
    private final org.springframework.beans.factory.ObjectProvider<com.posadvance.platform.catalog.api.CatalogApi> catalogApiProvider;

    /**
     * Lấy bean CatalogApi thật do module sở hữu cung cấp.
     *
     * <p>
     * BLOCKED_DECISION: contract này chưa có implementation đã chốt nguồn
     * dữ liệu/tenant scope, nên consumer chỉ giữ ObjectProvider để Spring
     * context khởi động được. Thiếu bean (hoặc có nhiều bean) thì dừng ngay
     * tại điểm dùng với lỗi 503 CATALOG_PROVIDER_UNAVAILABLE: không trả dữ liệu
     * giả, không bỏ qua
     * kiểm tra tenant/permission và không để NullPointerException che lỗi.
     * Khi module sở hữu có implementation thật, helper này tự nhận bean đó.
     * </p>
     */
    private com.posadvance.platform.catalog.api.CatalogApi catalogApi() {
        com.posadvance.platform.catalog.api.CatalogApi provider = catalogApiProvider == null ? null
                : catalogApiProvider.getIfUnique();
        if (provider == null) {
            throw new BusinessException("CATALOG_PROVIDER_UNAVAILABLE", HttpStatus.SERVICE_UNAVAILABLE);
        }
        return provider;
    }

    @Transactional(readOnly = true)
    public Page<InventoryBalanceResponse> getBalances(String storeId, Pageable pageable) {
        String merchantId = requireMerchantId();
        pageable = InventoryPageable.normalize(pageable,
                Sort.by(Sort.Order.asc("storeId"), Sort.Order.asc("merchantProductId"), Sort.Order.asc("id")));
        Page<InventoryBalance> page;
        if (storeId != null && !storeId.isBlank()) {
            page = balanceRepository.findByMerchantIdAndStoreId(merchantId, storeId, pageable);
        } else {
            page = balanceRepository.findByMerchantId(merchantId, pageable);
        }

        if (page.isEmpty()) {
            return Page.empty(pageable);
        }

        List<String> productIds = page.getContent().stream()
                .map(InventoryBalance::getMerchantProductId)
                .distinct()
                .collect(Collectors.toList());

        Map<String, ProductSummaryDto> productMap = catalogApi().getProductSummariesByIds(productIds);

        List<InventoryBalanceResponse> responses = page.getContent().stream()
                .map(balance -> {
                    ProductSummaryDto product = productMap.get(balance.getMerchantProductId());
                    InventoryTrackingMode mode = resolveTrackingMode(balance.getMerchantId(), balance.getStoreId(),
                            balance.getMerchantProductId());
                    return mapToResponse(balance, product, mode);
                })
                .collect(Collectors.toList());

        return new PageImpl<>(responses, pageable, page.getTotalElements());
    }

    @Transactional(readOnly = true)
    public InventoryBalanceResponse getBalance(String storeId, String productId) {
        String merchantId = requireMerchantId();
        InventoryBalance balance = balanceRepository
                .findByMerchantIdAndStoreIdAndMerchantProductId(merchantId, storeId, productId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Không tìm thấy số dư tồn kho cho sản phẩm " + productId + " tại chi nhánh " + storeId));

        ProductSummaryDto product = catalogApi().getProductSummaryById(productId).orElse(null);
        InventoryTrackingMode mode = resolveTrackingMode(merchantId, storeId, productId);
        return mapToResponse(balance, product, mode);
    }

    @Transactional
    public InventoryBalance getOrCreateBalance(String merchantId, String storeId, String productId) {
        requireText(merchantId, "merchantId");
        requireText(storeId, "storeId");
        requireText(productId, "productId");
        // Merchant-scoped lookup: a balance of another Merchant must never be
        // returned (or mutated) just because storeId/productId collide.
        return balanceRepository.findByMerchantIdAndStoreIdAndMerchantProductId(merchantId, storeId, productId)
                .orElseGet(() -> {
                    InventoryBalance newBalance = InventoryBalance.builder()
                            .merchantId(merchantId)
                            .storeId(storeId)
                            .merchantProductId(productId)
                            .onHandQty(BigDecimal.ZERO)
                            .averageUnitCost(BigDecimal.ZERO)
                            .build();
                    return balanceRepository.save(newBalance);
                });
    }

    @Transactional(readOnly = true)
    public boolean hasActiveStock(String productId) {
        String merchantId = requireMerchantId();
        return balanceRepository.existsByMerchantIdAndMerchantProductIdAndOnHandQtyGreaterThan(merchantId, productId,
                BigDecimal.ZERO);
    }

    public InventoryTrackingMode resolveTrackingMode(String merchantId, String storeId, String productId) {
        return catalogApi().resolveTrackingMode(merchantId, storeId, productId);
    }

    private String requireMerchantId() {
        String merchantId = SecurityUtils.getCurrentMerchantId();
        if (merchantId == null || merchantId.isBlank()) {
            throw new AccessDeniedException("Không xác định được Merchant hiện tại");
        }
        return merchantId;
    }

    private void requireText(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(field + " là bắt buộc");
        }
    }

    private InventoryBalanceResponse mapToResponse(InventoryBalance balance, ProductSummaryDto product,
            InventoryTrackingMode mode) {
        return InventoryBalanceResponse.builder()
                .id(balance.getId())
                .merchantId(balance.getMerchantId())
                .storeId(balance.getStoreId())
                .merchantProductId(balance.getMerchantProductId())
                .productName(product != null ? product.name() : null)
                .sku(product != null ? product.sku() : null)
                .unitCode(product != null ? product.unitCode() : null)
                .onHandQty(balance.getOnHandQty())
                .averageUnitCost(balance.getAverageUnitCost())
                .trackingMode(mode)
                .version(balance.getVersion())
                .updatedAt(balance.getUpdatedAt())
                .build();
    }
}
