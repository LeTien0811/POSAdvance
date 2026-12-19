package com.posadvance.platform.price.internal.service;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.exception.ResourceNotFoundException;
import com.posadvance.platform.common.security.SecurityUtils;
import com.posadvance.platform.price.api.dto.response.PriceHistoryResponse;
import com.posadvance.platform.price.internal.entity.ProductPriceHistory;
import com.posadvance.platform.price.internal.enums.PriceChangeType;
import com.posadvance.platform.price.internal.enums.PriceScope;
import com.posadvance.platform.price.internal.repository.ProductPriceHistoryRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Slf4j
@Service
@RequiredArgsConstructor
public class PriceHistoryService {

    private final ProductPriceHistoryRepository historyRepository;
    private final ObjectMapper objectMapper;

    @Transactional
    public ProductPriceHistory recordHistory(
            PriceScope priceScope,
            String productId,
            String merchantId,
            String storeId,
            String merchantProductId,
            String sourcePricingId,
            PriceChangeType changeType,
            BigDecimal oldPrice,
            BigDecimal newPrice,
            Object oldConfig,
            Object newConfig,
            String sourceMovementId,
            String sourceHistoryId,
            String reason,
            String changedByMembershipId,
            LocalDateTime effectiveAt) {
        if (reason != null && reason.length() > 255) {
            throw new BusinessException("Lý do tối đa 255 ký tự.",
                    HttpStatus.BAD_REQUEST, "PRICING_REASON_INVALID");
        }

        String oldSnapshot = toJson(oldConfig);
        String newSnapshot = toJson(newConfig);

        ProductPriceHistory history = ProductPriceHistory.builder()
                .priceScope(priceScope)
                .productId(productId)
                .merchantId(merchantId)
                .storeId(storeId)
                .merchantProductId(merchantProductId)
                .sourcePricingId(sourcePricingId)
                .changeType(changeType)
                .oldPrice(oldPrice)
                .newPrice(newPrice)
                .oldConfigSnapshot(oldSnapshot)
                .newConfigSnapshot(newSnapshot)
                .sourceMovementId(sourceMovementId)
                .sourceHistoryId(sourceHistoryId)
                .reason(reason)
                .changedByMembershipId(changedByMembershipId)
                .effectiveAt(effectiveAt != null ? effectiveAt : LocalDateTime.now())
                .build();

        ProductPriceHistory saved = historyRepository.save(history);
        log.info("Ghi nhận lịch sử giá [{}] scope {} changeType {} sản phẩm {} giá: {} -> {}",
                saved.getId(), priceScope, changeType, merchantProductId, oldPrice, newPrice);
        return saved;
    }

    @Transactional(readOnly = true)
    public Page<PriceHistoryResponse> searchHistory(
            String storeId,
            String merchantProductId,
            String productId,
            PriceScope priceScope,
            PriceChangeType changeType,
            LocalDateTime fromDate,
            LocalDateTime toDate,
            Pageable pageable) {

        String merchantId = SecurityUtils.getCurrentMerchantIdOptional();
        Page<ProductPriceHistory> page = historyRepository.searchHistory(
                merchantId,
                storeId,
                merchantProductId,
                productId,
                priceScope,
                changeType,
                fromDate,
                toDate,
                pageable);

        return page.map(this::mapToResponse);
    }

    @Transactional(readOnly = true)
    public PriceHistoryResponse getHistoryById(String id) {
        ProductPriceHistory history = historyRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy bản ghi lịch sử giá với ID: " + id));

        String merchantId = SecurityUtils.getCurrentMerchantIdOptional();
        if (history.getMerchantId() != null && merchantId != null && !merchantId.equals(history.getMerchantId())) {
            throw new BusinessException("Không tìm thấy bản ghi lịch sử giá: " + id, HttpStatus.NOT_FOUND, "PRICE_HISTORY_NOT_FOUND");
        }

        return mapToResponse(history);
    }



    private String toJson(Object obj) {
        if (obj == null) return null;
        if (obj instanceof String s) return s;
        try {
            return objectMapper.writeValueAsString(obj);
        } catch (JsonProcessingException e) {
            log.warn("Lỗi serialize cấu hình snapshot sang JSON: {}", e.getMessage());
            return String.valueOf(obj);
        }
    }

    private PriceHistoryResponse mapToResponse(ProductPriceHistory entity) {
        return PriceHistoryResponse.builder()
                .id(entity.getId())
                .priceScope(entity.getPriceScope())
                .productId(entity.getProductId())
                .merchantId(entity.getMerchantId())
                .storeId(entity.getStoreId())
                .merchantProductId(entity.getMerchantProductId())
                .sourcePricingId(entity.getSourcePricingId())
                .changeType(entity.getChangeType())
                .oldPrice(entity.getOldPrice())
                .newPrice(entity.getNewPrice())
                .oldConfigSnapshot(entity.getOldConfigSnapshot())
                .newConfigSnapshot(entity.getNewConfigSnapshot())
                .sourceMovementId(entity.getSourceMovementId())
                .sourceHistoryId(entity.getSourceHistoryId())
                .reason(entity.getReason())
                .changedByMembershipId(entity.getChangedByMembershipId())
                .effectiveAt(entity.getEffectiveAt())
                .createdAt(entity.getCreatedAt())
                .build();
    }
}
