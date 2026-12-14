package com.posadvance.platform.inventory.internal.stock.service;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.exception.ResourceNotFoundException;
import com.posadvance.platform.inventory.internal.inventory.entity.InventoryMovement;
import com.posadvance.platform.inventory.internal.inventory.repository.InventoryMovementRepository;
import com.posadvance.platform.catalog.api.dto.ProductSummaryDto;
import com.posadvance.platform.common.security.SecurityUtils;
import com.posadvance.platform.catalog.api.CatalogPermissions;
import com.posadvance.platform.inventory.internal.stock.dto.request.StockDailyCloseRequest;
import com.posadvance.platform.inventory.internal.stock.dto.response.StockDailyCloseItemResponse;
import com.posadvance.platform.inventory.internal.stock.dto.response.StockDailyCloseResponse;
import com.posadvance.platform.inventory.internal.stock.entity.StockDailyClose;
import com.posadvance.platform.inventory.internal.stock.entity.StockDailyCloseItem;
import com.posadvance.platform.inventory.internal.stock.entity.StockDailyCloseMovementRef;
import com.posadvance.platform.inventory.internal.stock.enums.StockDocumentStatus;
import com.posadvance.platform.inventory.internal.stock.repository.StockDailyCloseMovementRefRepository;
import com.posadvance.platform.inventory.internal.stock.repository.StockDailyCloseRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class StockDailyCloseService {

    private final StockDailyCloseRepository dailyCloseRepository;
    private final StockReceiptAccessPolicy accessPolicy;
    private final StockDailyCloseMovementRefRepository refRepository;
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
    public StockDailyCloseResponse createOrGetDraftClose(StockDailyCloseRequest request) {
        String merchantId = SecurityUtils.getCurrentMerchantId();
        String storeId = request.getStoreId();
        accessPolicy.requireStore(merchantId, storeId, CatalogPermissions.INVENTORY_ADJUST);
        LocalDate businessDate = request.getBusinessDate();

        // 1. Kiểm tra nếu đã có bản ghi chốt sổ cho ngày này
        Optional<StockDailyClose> existingOpt = dailyCloseRepository.findByStoreIdAndBusinessDate(storeId, businessDate);
        if (existingOpt.isPresent()) {
            var existing = existingOpt.get();
            accessPolicy.requireStore(existing.getMerchantId(), existing.getStoreId(), CatalogPermissions.INVENTORY_ADJUST);
            return mapToResponse(existing);
        }

        // 2. Tìm tất cả các movement SALE trong ngày chưa thuộc biên bản chốt nào
        LocalDateTime startDateTime = businessDate.atStartOfDay();
        LocalDateTime endDateTime = businessDate.plusDays(1).atStartOfDay();

        List<InventoryMovement> saleMovements = movementRepository.findSaleMovementsByStoreAndDateRange(
                merchantId, storeId, startDateTime, endDateTime);
        Set<String> alreadyClosedMovementIds = refRepository.findClosedMovementIdsByStoreId(storeId);

        List<InventoryMovement> unclosedMovements = saleMovements.stream()
                .filter(m -> !alreadyClosedMovementIds.contains(m.getId()))
                .collect(Collectors.toList());

        BigDecimal totalSaleQty = BigDecimal.ZERO;
        Map<String, List<InventoryMovement>> productMovementsMap = unclosedMovements.stream()
                .collect(Collectors.groupingBy(InventoryMovement::getMerchantProductId));

        StockDailyClose dailyClose = StockDailyClose.builder()
                .merchantId(merchantId)
                .storeId(storeId)
                .businessDate(businessDate)
                .status(StockDocumentStatus.DRAFT)
                .totalMovementCount(unclosedMovements.size())
                .notes(request.getNotes())
                .createdByMembershipId(SecurityUtils.getCurrentMembershipId())
                .build();

        for (Map.Entry<String, List<InventoryMovement>> entry : productMovementsMap.entrySet()) {
            String productId = entry.getKey();
            List<InventoryMovement> movements = entry.getValue();

            BigDecimal soldQty = movements.stream()
                    .map(m -> m.getQuantityDelta().abs())
                    .reduce(BigDecimal.ZERO, BigDecimal::add);

            totalSaleQty = totalSaleQty.add(soldQty);

            StockDailyCloseItem item = StockDailyCloseItem.builder()
                    .merchantProductId(productId)
                    .totalSoldQty(soldQty)
                    .movementCount(movements.size())
                    .build();
            dailyClose.addItem(item);
        }

        dailyClose.setTotalSaleQuantity(totalSaleQty);

        for (InventoryMovement m : unclosedMovements) {
            StockDailyCloseMovementRef ref = StockDailyCloseMovementRef.builder()
                    .movementId(m.getId())
                    .build();
            dailyClose.addMovementRef(ref);
        }

        StockDailyClose saved = dailyCloseRepository.save(dailyClose);
        log.info("Tạo biên bản chốt sổ DRAFT cho store {} ngày {}: tổng lượng bán {}, số movement {}",
                storeId, businessDate, totalSaleQty, unclosedMovements.size());
        return mapToResponse(saved);
    }

    @Transactional
    public StockDailyCloseResponse postDailyClose(String id) {
        String merchantId = SecurityUtils.getCurrentMerchantId();
        StockDailyClose dailyClose = dailyCloseRepository.findByIdAndMerchantIdWithLock(id, merchantId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy biên bản chốt sổ với ID: " + id));
        accessPolicy.requireStore(merchantId, dailyClose.getStoreId(), CatalogPermissions.INVENTORY_ADJUST);

        if (dailyClose.getStatus() == StockDocumentStatus.POSTED) {
            throw new BusinessException("DAILY_CLOSE_ALREADY_POSTED: Biên bản chốt sổ đã được xác nhận chính thức trước đó", HttpStatus.BAD_REQUEST);
        }

        if (dailyClose.getStatus() == StockDocumentStatus.CANCELLED) {
            throw new BusinessException("Không thể ghi sổ biên bản chốt đã bị hủy", HttpStatus.BAD_REQUEST);
        }

        // Quy tắc bất biến: Không trừ kho lần 2 và không tạo movement SALE mới!
        dailyClose.setStatus(StockDocumentStatus.POSTED);
        dailyClose.setPostedByMembershipId(SecurityUtils.getCurrentMembershipId());
        dailyClose.setPostedAt(LocalDateTime.now());

        StockDailyClose saved = dailyCloseRepository.save(dailyClose);
        log.info("Biên bản chốt sổ bán hàng ngày {} tại store {} đã POSTED thành công",
                saved.getBusinessDate(), saved.getStoreId());
        return mapToResponse(saved);
    }

    @Transactional(readOnly = true)
    public StockDailyCloseResponse getDailyCloseById(String id) {
        String merchantId = SecurityUtils.getCurrentMerchantId();
        StockDailyClose dailyClose = dailyCloseRepository.findByIdAndMerchantId(id, merchantId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy biên bản chốt sổ với ID: " + id));
        accessPolicy.requireStore(merchantId, dailyClose.getStoreId(), CatalogPermissions.STOCK_DOCUMENT_HISTORY);
        return mapToResponse(dailyClose);
    }

    @Transactional(readOnly = true)
    public Page<StockDailyCloseResponse> getDailyCloses(String storeId, Pageable pageable) {
        String merchantId = SecurityUtils.getCurrentMerchantId();
        storeId = accessPolicy.resolveReadStore(merchantId, storeId);
        Page<StockDailyClose> page;
        if (storeId != null && !storeId.isBlank()) {
            page = dailyCloseRepository.findByMerchantIdAndStoreId(merchantId, storeId, pageable);
        } else {
            page = dailyCloseRepository.findByMerchantId(merchantId, pageable);
        }

        List<StockDailyCloseResponse> responses = page.getContent().stream()
                .map(this::mapToResponse)
                .collect(Collectors.toList());

        return new PageImpl<>(responses, pageable, page.getTotalElements());
    }

    private StockDailyCloseResponse mapToResponse(StockDailyClose close) {
        List<String> productIds = close.getItems().stream()
                .map(StockDailyCloseItem::getMerchantProductId)
                .distinct()
                .collect(Collectors.toList());

        Map<String, ProductSummaryDto> productMap = catalogApi().getProductSummariesByIds(productIds);

        List<StockDailyCloseItemResponse> itemResponses = close.getItems().stream()
                .map(item -> {
                    ProductSummaryDto product = productMap.get(item.getMerchantProductId());
                    return StockDailyCloseItemResponse.builder()
                            .id(item.getId())
                            .merchantProductId(item.getMerchantProductId())
                            .productName(product != null ? product.name() : null)
                            .sku(product != null ? product.sku() : null)
                            .unitCode(product != null ? product.unitCode() : null)
                            .totalSoldQty(item.getTotalSoldQty())
                            .movementCount(item.getMovementCount())
                            .createdAt(item.getCreatedAt())
                            .build();
                })
                .collect(Collectors.toList());

        List<String> movementIds = close.getMovementRefs().stream()
                .map(StockDailyCloseMovementRef::getMovementId)
                .collect(Collectors.toList());

        return StockDailyCloseResponse.builder()
                .id(close.getId())
                .merchantId(close.getMerchantId())
                .storeId(close.getStoreId())
                .businessDate(close.getBusinessDate())
                .status(close.getStatus())
                .totalSaleQuantity(close.getTotalSaleQuantity())
                .totalMovementCount(close.getTotalMovementCount())
                .notes(close.getNotes())
                .createdByMembershipId(close.getCreatedByMembershipId())
                .postedByMembershipId(close.getPostedByMembershipId())
                .postedAt(close.getPostedAt())
                .createdAt(close.getCreatedAt())
                .items(itemResponses)
                .closedMovementIds(movementIds)
                .build();
    }
}
