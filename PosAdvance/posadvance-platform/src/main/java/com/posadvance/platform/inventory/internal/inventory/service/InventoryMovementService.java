package com.posadvance.platform.inventory.internal.inventory.service;

import org.springframework.http.HttpStatus;

import com.posadvance.platform.common.exception.BusinessException;

import com.posadvance.platform.catalog.api.dto.ProductSummaryDto;
import com.posadvance.platform.common.security.SecurityUtils;
import com.posadvance.platform.inventory.internal.inventory.dto.response.InventoryMovementResponse;
import com.posadvance.platform.inventory.internal.inventory.entity.InventoryMovement;
import com.posadvance.platform.inventory.internal.inventory.enums.MovementType;
import com.posadvance.platform.inventory.internal.inventory.repository.InventoryMovementRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.AccessDeniedException;

import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class InventoryMovementService {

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


    @Transactional
    public InventoryMovement recordMovement(InventoryMovement movement) {
        validateMovement(movement);
        var existing = movementRepository.findByIdempotencyKey(movement.getIdempotencyKey());
        if (existing.isPresent()) {
            InventoryMovement found = existing.get();
            // Idempotent replay is only valid inside the same tenant scope;
            // reusing a key across Merchant/Store/Product is a conflict,
            // never a silent return of another tenant's ledger row.
            if (!found.getMerchantId().equals(movement.getMerchantId())
                    || !found.getStoreId().equals(movement.getStoreId())
                    || !found.getMerchantProductId().equals(movement.getMerchantProductId())) {
                throw new IllegalStateException("IDEMPOTENCY_KEY_SCOPE_CONFLICT");
            }
            log.info("Bỏ qua ghi nhận biến động trùng lặp với idempotencyKey: {}", movement.getIdempotencyKey());
            return found;
        }
        return movementRepository.save(movement);
    }

    private void validateMovement(InventoryMovement movement) {
        if (movement == null
                || isBlank(movement.getMerchantId()) || isBlank(movement.getStoreId())
                || isBlank(movement.getMerchantProductId()) || movement.getMovementType() == null
                || movement.getQuantityDelta() == null
                || isBlank(movement.getSourceType()) || isBlank(movement.getSourceId())
                || movement.getOccurredAt() == null || isBlank(movement.getIdempotencyKey())) {
            throw new IllegalArgumentException(
                    "Movement bắt buộc có merchant/store/product/type/quantityDelta/source/occurredAt/idempotencyKey");
        }
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    @Transactional(readOnly = true)
    public Page<InventoryMovementResponse> searchMovements(
            String storeId,
            String productId,
            MovementType movementType,
            LocalDateTime fromDate,
            LocalDateTime toDate,
            Pageable pageable) {

        String merchantId = SecurityUtils.getCurrentMerchantId();

        if (merchantId == null || merchantId.isBlank()) {
            throw new AccessDeniedException(
                    "Không xác định được Merchant hiện tại");
        }
        Specification<InventoryMovement> specification = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(root.get("merchantId"), merchantId));
            if (storeId != null && !storeId.isBlank()) {
                predicates.add(
                        cb.equal(root.get("storeId"), storeId));
            }

            if (productId != null && !productId.isBlank()) {
                predicates.add(
                        cb.equal(
                                root.get("merchantProductId"),
                                productId));
            }
            if (movementType != null) {
                predicates.add(
                        cb.equal(
                                root.get("movementType"),
                                movementType));
            }

            // From date
            if (fromDate != null) {
                predicates.add(
                        cb.greaterThanOrEqualTo(
                                root.<LocalDateTime>get("occurredAt"),
                                fromDate));
            }

            // To date
            if (toDate != null) {
                predicates.add(
                        cb.lessThanOrEqualTo(
                                root.<LocalDateTime>get("occurredAt"),
                                toDate));
            }

            return cb.and(predicates.toArray(new Predicate[0]));
        };

        if (fromDate != null && toDate != null && fromDate.isAfter(toDate)) {
            throw new IllegalArgumentException("fromDate không được sau toDate");
        }
        Pageable normalized = InventoryPageable.normalize(pageable, Sort.unsorted());
        Pageable sortedPageable = PageRequest.of(
                normalized.getPageNumber(),
                normalized.getPageSize(),
                Sort.by(
                        Sort.Order.desc("occurredAt"),
                        Sort.Order.desc("id")));

        Page<InventoryMovement> page = movementRepository.findAll(
                specification,
                sortedPageable);

        if (page.isEmpty()) {
            return Page.empty(sortedPageable);
        }

        List<String> productIds = page.getContent().stream()
                .map(InventoryMovement::getMerchantProductId)
                .distinct()
                .collect(Collectors.toList());

        Map<String, ProductSummaryDto> productMap = catalogApi().getProductSummariesByIds(productIds);

        List<InventoryMovementResponse> responses = page.getContent().stream()
                .map(movement -> {
                    ProductSummaryDto product = productMap.get(movement.getMerchantProductId());
                    return mapToResponse(movement, product);
                })
                .collect(Collectors.toList());

        return new PageImpl<>(responses, sortedPageable, page.getTotalElements());
    }

    private InventoryMovementResponse mapToResponse(InventoryMovement m, ProductSummaryDto product) {
        return InventoryMovementResponse.builder()
                .id(m.getId())
                .merchantId(m.getMerchantId())
                .storeId(m.getStoreId())
                .merchantProductId(m.getMerchantProductId())
                .productName(product != null ? product.name() : null)
                .sku(product != null ? product.sku() : null)
                .movementType(m.getMovementType())
                .quantityDelta(m.getQuantityDelta())
                .sourceType(m.getSourceType())
                .sourceId(m.getSourceId())
                .sourceLineId(m.getSourceLineId())
                .unitCost(m.getUnitCost())
                .occurredAt(m.getOccurredAt())
                .recordedAt(m.getRecordedAt())
                .createdByMembershipId(m.getCreatedByMembershipId())
                .idempotencyKey(m.getIdempotencyKey())
                .reversalOfMovementId(m.getReversalOfMovementId())
                .build();
    }
}
