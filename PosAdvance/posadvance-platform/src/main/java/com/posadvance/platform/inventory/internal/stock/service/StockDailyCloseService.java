package com.posadvance.platform.inventory.internal.stock.service;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.exception.ResourceNotFoundException;
import com.posadvance.platform.inventory.internal.inventory.enums.MovementType;
import com.posadvance.platform.inventory.internal.inventory.repository.InventoryBalanceRepository;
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
import com.posadvance.platform.inventory.internal.stock.repository.LotBalanceRepository;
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
    private final InventoryMovementRepository movementRepository;
    private final InventoryBalanceRepository balanceRepository;
    private final LotBalanceRepository lotBalanceRepository;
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

        // 1. Da co ban chot cho ngay nay thi tra ban do (DRAFT se tinh lai
        //    toan bo tai POST, khong can tao lai; POSTED khong chot trung).
        Optional<StockDailyClose> existingOpt = dailyCloseRepository.findByStoreIdAndBusinessDate(storeId, businessDate);
        if (existingOpt.isPresent()) {
            var existing = existingOpt.get();
            accessPolicy.requireStore(existing.getMerchantId(), existing.getStoreId(), CatalogPermissions.INVENTORY_ADJUST);
            return mapToResponse(existing);
        }

        // 2. Nhap xem truoc: aggregate phia DB moi loai movement trong
        //    ngay, loai movement da thuoc ban chot khac bang NOT EXISTS.
        StockDailyClose dailyClose = StockDailyClose.builder()
                .merchantId(merchantId)
                .storeId(storeId)
                .businessDate(businessDate)
                .status(StockDocumentStatus.DRAFT)
                .notes(request.getNotes())
                .createdByMembershipId(SecurityUtils.getCurrentMembershipId())
                .build();
        rebuildClose(dailyClose, "");
        StockDailyClose saved = dailyCloseRepository.save(dailyClose);
        log.info("Tao bien ban chot ngay DRAFT cho store {} ngay {}: {} movement, net {}",
                storeId, businessDate, saved.getTotalMovementCount(), saved.getNetQuantityDelta());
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

        // 6A-7: tinh lai toan bo movement phat sinh sau nhap tai thoi
        // diem POST + dong dau khoang da chot. Quy tac bat bien giu
        // nguyen: khong tru kho lan 2, khong tao movement moi; lech doi
        // soat chi bao cao tren ban chot, khong tu sua ton.
        rebuildClose(dailyClose, dailyClose.getId());
        dailyClose.setStatus(StockDocumentStatus.POSTED);
        dailyClose.setPostedByMembershipId(SecurityUtils.getCurrentMembershipId());
        dailyClose.setPostedAt(LocalDateTime.now());

        StockDailyClose saved = dailyCloseRepository.save(dailyClose);
        log.info("Biên bản chốt sổ bán hàng ngày {} tại store {} đã POSTED thành công",
                saved.getBusinessDate(), saved.getStoreId());
        return mapToResponse(saved);
    }

    /**
     * Dung lai items + movement refs + tong + dong dau khoang tu du lieu
     * hien tai. Dung cho ca tao nhap (xem truoc) va POST (tinh lai phat
     * sinh sau nhap). Refs cu cua chinh ban chot bi xoa va flush truoc
     * khi ghi lai de khong dung unique movement_id.
     */
    private void rebuildClose(StockDailyClose dailyClose, String excludeCloseId) {
        LocalDateTime windowStart = dailyClose.getBusinessDate().atStartOfDay();
        LocalDateTime windowEnd = dailyClose.getBusinessDate().plusDays(1).atStartOfDay();
        String merchantId = dailyClose.getMerchantId();
        String storeId = dailyClose.getStoreId();

        List<StockDailyClosePlanner.TypeRow> rows = movementRepository
                .aggregateDailyCloseWindow(merchantId, storeId, windowStart, windowEnd, excludeCloseId)
                .stream()
                .map(row -> new StockDailyClosePlanner.TypeRow(
                        (String) row[0], (MovementType) row[1],
                        (BigDecimal) row[2], (BigDecimal) row[3], (BigDecimal) row[4],
                        ((Number) row[5]).longValue()))
                .collect(Collectors.toList());
        List<String> movementIds = movementRepository.findDailyCloseWindowMovementIds(
                merchantId, storeId, windowStart, windowEnd, excludeCloseId);

        List<String> productIds = rows.stream()
                .map(StockDailyClosePlanner.TypeRow::merchantProductId)
                .distinct().collect(Collectors.toList());
        Map<String, BigDecimal> balanceByProduct = new HashMap<>();
        Map<String, BigDecimal> lotByProduct = new HashMap<>();
        Map<String, BigDecimal> allTimeDeltaByProduct = new HashMap<>();
        if (!productIds.isEmpty()) {
            balanceRepository.findByMerchantIdAndStoreIdAndMerchantProductIdIn(
                            merchantId, storeId, productIds)
                    .forEach(balance -> balanceByProduct.put(
                            balance.getMerchantProductId(), balance.getOnHandQty()));
            lotBalanceRepository.sumOnHandQtyByProductIds(merchantId, storeId, productIds)
                    .forEach(row -> lotByProduct.put((String) row[0], (BigDecimal) row[1]));
            movementRepository.sumDeltaAllTimeByProductIds(merchantId, storeId, productIds)
                    .forEach(row -> allTimeDeltaByProduct.put((String) row[0], (BigDecimal) row[1]));
        }

        StockDailyClosePlanner.ClosePlan plan = StockDailyClosePlanner.plan(
                rows, balanceByProduct, lotByProduct, allTimeDeltaByProduct);

        dailyClose.getItems().clear();
        dailyClose.getMovementRefs().clear();
        dailyCloseRepository.flush();
        for (StockDailyClosePlanner.ItemPlan item : plan.items()) {
            dailyClose.addItem(StockDailyCloseItem.builder()
                    .merchantProductId(item.merchantProductId())
                    .totalSoldQty(item.soldQty())
                    .movementCount(Math.toIntExact(item.movementCount()))
                    .totalReturnedQty(item.returnedQty())
                    .totalInQty(item.inQty())
                    .totalOutQty(item.outQty())
                    .netDeltaQty(item.netDelta())
                    .closingOnHandQty(item.closingOnHandQty())
                    .lotOnHandQty(item.lotOnHandQty())
                    .balanceDiscrepancyQty(item.balanceDiscrepancyQty())
                    .lotDiscrepancyQty(item.lotDiscrepancyQty())
                    .build());
        }
        for (String movementId : movementIds) {
            dailyClose.addMovementRef(StockDailyCloseMovementRef.builder()
                    .movementId(movementId)
                    .build());
        }
        dailyClose.setMovementWindowStartAt(windowStart);
        dailyClose.setMovementWindowEndAt(windowEnd);
        dailyClose.setTotalSaleQuantity(plan.totalSaleQuantity());
        dailyClose.setTotalInQuantity(plan.totalInQuantity());
        dailyClose.setTotalOutQuantity(plan.totalOutQuantity());
        dailyClose.setNetQuantityDelta(plan.netQuantityDelta());
        dailyClose.setTotalMovementCount(Math.toIntExact(plan.totalMovementCount()));
        dailyClose.setDiscrepancyProductCount(plan.discrepancyProductCount());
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
                            .totalReturnedQty(item.getTotalReturnedQty())
                            .totalInQty(item.getTotalInQty())
                            .totalOutQty(item.getTotalOutQty())
                            .netDeltaQty(item.getNetDeltaQty())
                            .closingOnHandQty(item.getClosingOnHandQty())
                            .lotOnHandQty(item.getLotOnHandQty())
                            .balanceDiscrepancyQty(item.getBalanceDiscrepancyQty())
                            .lotDiscrepancyQty(item.getLotDiscrepancyQty())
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
                .movementWindowStartAt(close.getMovementWindowStartAt())
                .movementWindowEndAt(close.getMovementWindowEndAt())
                .totalInQuantity(close.getTotalInQuantity())
                .totalOutQuantity(close.getTotalOutQuantity())
                .netQuantityDelta(close.getNetQuantityDelta())
                .discrepancyProductCount(close.getDiscrepancyProductCount())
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
