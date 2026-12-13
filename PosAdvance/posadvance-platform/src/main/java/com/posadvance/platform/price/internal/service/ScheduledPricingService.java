package com.posadvance.platform.price.internal.service;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.exception.ResourceNotFoundException;
import com.posadvance.platform.catalog.api.dto.ProductSummaryDto;
import com.posadvance.platform.common.security.SecurityUtils;
import com.posadvance.platform.price.api.dto.request.PriceHistoryReuseRequest;
import com.posadvance.platform.price.api.dto.request.ScheduledPricingRequest;
import com.posadvance.platform.price.api.dto.response.ScheduledPricingResponse;
import com.posadvance.platform.price.internal.entity.ProductPriceHistory;
import com.posadvance.platform.price.internal.entity.ScheduledProductPricing;
import com.posadvance.platform.price.internal.enums.PriceChangeType;
import com.posadvance.platform.price.internal.enums.PriceScope;
import com.posadvance.platform.price.internal.enums.PricingMode;
import com.posadvance.platform.price.internal.enums.PricingStatus;
import com.posadvance.platform.price.internal.repository.ProductPriceHistoryRepository;
import com.posadvance.platform.price.internal.repository.ScheduledProductPricingRepository;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class ScheduledPricingService {

    private final ScheduledProductPricingRepository scheduledPricingRepository;
    private final org.springframework.beans.factory.ObjectProvider<com.posadvance.platform.product.api.ProductApi> productApiProvider;

    /**
     * Lấy bean ProductApi thật do module sở hữu cung cấp.
     *
     * <p>BLOCKED_DECISION: contract này chưa có implementation đã chốt nguồn
     * dữ liệu/tenant scope, nên consumer chỉ giữ ObjectProvider để Spring
     * context khởi động được. Thiếu bean (hoặc có nhiều bean) thì dừng ngay
     * tại điểm dùng với lỗi 503 PRODUCT_PROVIDER_UNAVAILABLE: không trả dữ liệu giả, không bỏ qua
     * kiểm tra tenant/permission và không để NullPointerException che lỗi.
     * Khi module sở hữu có implementation thật, helper này tự nhận bean đó.</p>
     */
    private com.posadvance.platform.product.api.ProductApi productApi() {
        com.posadvance.platform.product.api.ProductApi provider = productApiProvider == null ? null : productApiProvider.getIfUnique();
        if (provider == null) {
            throw new BusinessException("PRODUCT_PROVIDER_UNAVAILABLE", HttpStatus.SERVICE_UNAVAILABLE);
        }
        return provider;
    }

    private final ProductPriceHistoryRepository historyRepository;
    private final PriceHistoryService priceHistoryService;
    private final PricingTargetAccess pricingAccess;

    @Transactional
    public ScheduledPricingResponse createScheduledPricing(ScheduledPricingRequest request) {
        String merchantId = SecurityUtils.getCurrentMerchantId();
        String membershipId = SecurityUtils.getCurrentMembershipId();

        // 1. Kiểm tra thời gian bắt đầu và kết thúc
        if (request.getStartsAt() == null || request.getEndsAt() == null || !request.getStartsAt().isBefore(request.getEndsAt())) {
            throw new BusinessException("Thời điểm bắt đầu (startsAt) phải trước thời điểm kết thúc (endsAt)", HttpStatus.BAD_REQUEST);
        }

        // 2. Kiểm tra quyền sở hữu sản phẩm
        ProductSummaryDto product = productApi().getProductSummary(merchantId, request.getMerchantProductId())
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy sản phẩm thuộc Merchant: " + request.getMerchantProductId()));

        requireTarget(merchantId, request.getStoreId(), request.getMerchantProductId(), null, "PRICE_SCHEDULING");
        PricingStatus targetStatus = request.getStatus() != null ? request.getStatus() : PricingStatus.DRAFT;
        if (targetStatus == PricingStatus.PUBLISHED) requirePublishablePrice(request.getBaseSalePrice());
        else if (request.getBaseSalePrice() != null) requirePublishablePrice(request.getBaseSalePrice());

        // 3. Nếu muốn xuất bản ngay, kiểm tra chồng lấn thời gian
        if (targetStatus == PricingStatus.PUBLISHED) {
            checkOverlap(merchantId, request.getStoreId(), request.getMerchantProductId(),
                    request.getStartsAt(), request.getEndsAt(), null);
        }

        ScheduledProductPricing entity = ScheduledProductPricing.builder()
                .merchantId(merchantId)
                .storeId(request.getStoreId())
                .merchantProductId(request.getMerchantProductId())
                .pricingMode(request.getPricingMode() != null ? request.getPricingMode() : PricingMode.MANUAL)
                .baseSalePrice(request.getBaseSalePrice())
                .costPricingMethod(request.getCostPricingMethod())
                .costPricingValue(request.getCostPricingValue())
                .roundingIncrement(request.getRoundingIncrement())
                .startsAt(request.getStartsAt())
                .endsAt(request.getEndsAt())
                .status(targetStatus)
                .createdByMembershipId(membershipId)
                .updatedByMembershipId(membershipId)
                .build();

        ScheduledProductPricing saved = scheduledPricingRepository.save(entity);

        // Ghi nhận lịch sử
        priceHistoryService.recordHistory(
                PriceScope.SCHEDULED_PRICING,
                product.sourceTemplateId(),
                merchantId,
                saved.getStoreId(),
                saved.getMerchantProductId(),
                saved.getId(),
                PriceChangeType.CREATED,
                null,
                saved.getBaseSalePrice(),
                null,
                mapToResponse(saved),
                null,
                null,
                "Tạo lịch giá sản phẩm [" + targetStatus + "] từ " + saved.getStartsAt() + " đến " + saved.getEndsAt(),
                membershipId,
                LocalDateTime.now()
        );

        log.info("Merchant {} tạo lịch giá {} cho sản phẩm {}, status={}",
                merchantId, saved.getId(), saved.getMerchantProductId(), targetStatus);

        return mapToResponse(saved);
    }

    @Transactional
    public ScheduledPricingResponse updateScheduledPricing(String id, ScheduledPricingRequest request) {
        String merchantId = SecurityUtils.getCurrentMerchantId();
        String membershipId = SecurityUtils.getCurrentMembershipId();

        ScheduledProductPricing entity = scheduledPricingRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy lịch giá với ID: " + id));
        pricingAccess.require("PRICE_SCHEDULING", "PRICE", null, merchantId, entity.getStoreId());

        if (!merchantId.equals(entity.getMerchantId())) {
            throw new BusinessException("Không có quyền chỉnh sửa lịch giá của Merchant khác", HttpStatus.FORBIDDEN);
        }

        if (entity.getStatus() == PricingStatus.CANCELLED) {
            throw new BusinessException("Không thể chỉnh sửa lịch giá đã bị hủy (CANCELLED)", HttpStatus.BAD_REQUEST);
        }

        LocalDateTime startsAt = request.getStartsAt() != null ? request.getStartsAt() : entity.getStartsAt();
        LocalDateTime endsAt = request.getEndsAt() != null ? request.getEndsAt() : entity.getEndsAt();

        if (!startsAt.isBefore(endsAt)) {
            throw new BusinessException("Thời điểm bắt đầu (startsAt) phải trước thời điểm kết thúc (endsAt)", HttpStatus.BAD_REQUEST);
        }

        PricingStatus targetStatus = request.getStatus() != null ? request.getStatus() : entity.getStatus();

        // Nếu lịch giá đang hoặc sẽ PUBLISHED, kiểm tra overlap
        if (targetStatus == PricingStatus.PUBLISHED) {
            String storeId = request.getStoreId() != null ? request.getStoreId() : entity.getStoreId();
            String merchantProductId = request.getMerchantProductId() != null ? request.getMerchantProductId() : entity.getMerchantProductId();
            checkOverlap(merchantId, storeId, merchantProductId, startsAt, endsAt, entity.getId());
        }

        requireTarget(merchantId, request.getStoreId() != null ? request.getStoreId() : entity.getStoreId(),
                request.getMerchantProductId() != null ? request.getMerchantProductId() : entity.getMerchantProductId(), entity.getId(), "PRICE_SCHEDULING");
        BigDecimal oldPrice = entity.getBaseSalePrice();
        ScheduledPricingResponse oldSnapshot = mapToResponse(entity);

        if (request.getStoreId() != null) entity.setStoreId(request.getStoreId());
        if (request.getMerchantProductId() != null) entity.setMerchantProductId(request.getMerchantProductId());
        if (request.getPricingMode() != null) entity.setPricingMode(request.getPricingMode());
        if (request.getBaseSalePrice() != null) entity.setBaseSalePrice(request.getBaseSalePrice());
        if (request.getCostPricingMethod() != null) entity.setCostPricingMethod(request.getCostPricingMethod());
        if (request.getCostPricingValue() != null) entity.setCostPricingValue(request.getCostPricingValue());
        if (request.getRoundingIncrement() != null) entity.setRoundingIncrement(request.getRoundingIncrement());
        entity.setStartsAt(startsAt);
        entity.setEndsAt(endsAt);
        entity.setStatus(targetStatus);
        entity.setUpdatedByMembershipId(membershipId);

        ScheduledProductPricing saved = scheduledPricingRepository.save(entity);

        priceHistoryService.recordHistory(
                PriceScope.SCHEDULED_PRICING,
                null,
                merchantId,
                saved.getStoreId(),
                saved.getMerchantProductId(),
                saved.getId(),
                PriceChangeType.UPDATED,
                oldPrice,
                saved.getBaseSalePrice(),
                oldSnapshot,
                mapToResponse(saved),
                null,
                null,
                "Cập nhật lịch giá ID " + saved.getId(),
                membershipId,
                LocalDateTime.now()
        );

        log.info("Merchant {} cập nhật lịch giá {}", merchantId, saved.getId());
        return mapToResponse(saved);
    }

    @Transactional
    public ScheduledPricingResponse publishScheduledPricing(String id) {
        String merchantId = SecurityUtils.getCurrentMerchantId();
        String membershipId = SecurityUtils.getCurrentMembershipId();

        ScheduledProductPricing entity = scheduledPricingRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy lịch giá với ID: " + id));
        pricingAccess.require("PRICE_SCHEDULING", "PRICE", null, merchantId, entity.getStoreId());

        if (!merchantId.equals(entity.getMerchantId())) {
            throw new BusinessException("Không có quyền xuất bản lịch giá của Merchant khác", HttpStatus.FORBIDDEN);
        }

        if (entity.getStatus() == PricingStatus.CANCELLED) {
            throw new BusinessException("Không thể xuất bản lịch giá đã bị hủy", HttpStatus.BAD_REQUEST);
        }

        requireTarget(merchantId, entity.getStoreId(), entity.getMerchantProductId(), entity.getId(), "PRICE_SCHEDULING");
        requirePublishablePrice(entity.getBaseSalePrice());
        // Kiểm tra overlap
        checkOverlap(merchantId, entity.getStoreId(), entity.getMerchantProductId(),
                entity.getStartsAt(), entity.getEndsAt(), entity.getId());

        ScheduledPricingResponse oldSnapshot = mapToResponse(entity);

        entity.setStatus(PricingStatus.PUBLISHED);
        entity.setUpdatedByMembershipId(membershipId);
        ScheduledProductPricing saved = scheduledPricingRepository.save(entity);

        priceHistoryService.recordHistory(
                PriceScope.SCHEDULED_PRICING,
                null,
                merchantId,
                saved.getStoreId(),
                saved.getMerchantProductId(),
                saved.getId(),
                PriceChangeType.UPDATED,
                saved.getBaseSalePrice(),
                saved.getBaseSalePrice(),
                oldSnapshot,
                mapToResponse(saved),
                null,
                null,
                "Xuất bản (PUBLISHED) lịch giá " + saved.getId(),
                membershipId,
                LocalDateTime.now()
        );

        log.info("Merchant {} đã xuất bản lịch giá {}", merchantId, saved.getId());
        return mapToResponse(saved);
    }

    @Transactional
    public ScheduledPricingResponse cancelScheduledPricing(String id) {
        String merchantId = SecurityUtils.getCurrentMerchantId();
        String membershipId = SecurityUtils.getCurrentMembershipId();

        ScheduledProductPricing entity = scheduledPricingRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy lịch giá với ID: " + id));
        pricingAccess.require("PRICE_SCHEDULING", "PRICE", null, merchantId, entity.getStoreId());

        if (!merchantId.equals(entity.getMerchantId())) {
            throw new BusinessException("Không có quyền hủy lịch giá của Merchant khác", HttpStatus.FORBIDDEN);
        }

        ScheduledPricingResponse oldSnapshot = mapToResponse(entity);

        entity.setStatus(PricingStatus.CANCELLED);
        entity.setUpdatedByMembershipId(membershipId);
        ScheduledProductPricing saved = scheduledPricingRepository.save(entity);

        priceHistoryService.recordHistory(
                PriceScope.SCHEDULED_PRICING,
                null,
                merchantId,
                saved.getStoreId(),
                saved.getMerchantProductId(),
                saved.getId(),
                PriceChangeType.DEACTIVATED,
                saved.getBaseSalePrice(),
                null,
                oldSnapshot,
                mapToResponse(saved),
                null,
                null,
                "Hủy (CANCELLED) lịch giá " + saved.getId(),
                membershipId,
                LocalDateTime.now()
        );

        log.info("Merchant {} đã hủy lịch giá {}", merchantId, saved.getId());
        return mapToResponse(saved);
    }

    @Transactional(readOnly = true)
    public ScheduledPricingResponse getScheduledPricingById(String id) {
        String merchantId = SecurityUtils.getCurrentMerchantIdOptional();
        ScheduledProductPricing entity = scheduledPricingRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy lịch giá với ID: " + id));
        pricingAccess.require("PRICE_CATALOG", "PRICE", null, merchantId, entity.getStoreId());

        if (merchantId != null && !merchantId.equals(entity.getMerchantId())) {
            throw new BusinessException("Không có quyền xem lịch giá của Merchant khác", HttpStatus.FORBIDDEN);
        }

        return mapToResponse(entity);
    }

    @Transactional(readOnly = true)
    public Page<ScheduledPricingResponse> searchScheduledPricing(
            String storeId,
            String merchantProductId,
            PricingMode pricingMode,
            PricingStatus status,
            Pageable pageable) {
        String merchantId = SecurityUtils.getCurrentMerchantId();
        pricingAccess.require("PRICE_CATALOG", "PRICE", null, merchantId, storeId);
        return scheduledPricingRepository.search(merchantId, storeId, merchantProductId, pricingMode, status, pageable)
                .map(this::mapToResponse);
    }

    @Transactional
    public ScheduledPricingResponse reuseFromHistory(String priceHistoryId, PriceHistoryReuseRequest request) {
        String merchantId = SecurityUtils.getCurrentMerchantId();

        ProductPriceHistory history = historyRepository.findById(priceHistoryId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy bản ghi lịch sử giá với ID: " + priceHistoryId));

        if (history.getMerchantId() != null && !merchantId.equals(history.getMerchantId())) {
            throw new BusinessException("Không có quyền ReUse lịch sử giá của Merchant khác", HttpStatus.FORBIDDEN);
        }

        if (request.getStartsAt().isAfter(request.getEndsAt()) || request.getStartsAt().isEqual(request.getEndsAt())) {
            throw new BusinessException("Thời điểm bắt đầu (startsAt) phải nhỏ hơn thời điểm kết thúc (endsAt)", HttpStatus.BAD_REQUEST);
        }

        if (history.getMerchantId() == null) throw new BusinessException("PRICE_HISTORY_SCOPE_DENIED", HttpStatus.FORBIDDEN);
        pricingAccess.require("PRICE_CATALOG", "PRICE", null, merchantId, history.getStoreId());
        String targetStoreId = request.getStoreId() != null ? request.getStoreId() : history.getStoreId();
        BigDecimal priceToUse = history.getNewPrice() != null ? history.getNewPrice() : history.getOldPrice();

        ScheduledPricingRequest createReq = ScheduledPricingRequest.builder()
                .merchantProductId(history.getMerchantProductId())
                .storeId(targetStoreId)
                .pricingMode(PricingMode.MANUAL)
                .baseSalePrice(priceToUse)
                .startsAt(request.getStartsAt())
                .endsAt(request.getEndsAt())
                .status(PricingStatus.DRAFT)
                .build();

        ScheduledPricingResponse created = createScheduledPricing(createReq);

        priceHistoryService.recordHistory(
                PriceScope.SCHEDULED_PRICING,
                history.getProductId(),
                merchantId,
                targetStoreId,
                history.getMerchantProductId(),
                created.getId(),
                PriceChangeType.REUSED,
                null,
                priceToUse,
                history.getNewConfigSnapshot(),
                created,
                null,
                priceHistoryId,
                "Tạo lịch giá mới từ ReUse lịch sử " + priceHistoryId,
                SecurityUtils.getCurrentMembershipId(),
                LocalDateTime.now());

        log.info("Merchant {} thực hiện ReUse thành công từ lịch sử {} sang lịch giá mới {}",
                merchantId, priceHistoryId, created.getId());

        return created;
    }

    private void requireTarget(String merchantId, String storeId, String productId, String id, String action) {
        pricingAccess.require(action, "PRICE", null, merchantId, storeId);
        var product = productApi().getProductSummary(merchantId, productId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy sản phẩm thuộc Merchant"));
        if (product.storeId() != null && !product.storeId().equals(storeId))
            throw new BusinessException("PRICE_PRODUCT_SCOPE_MISMATCH", HttpStatus.FORBIDDEN);
    }

    private void checkOverlap(String merchantId, String storeId, String merchantProductId,
                              LocalDateTime startsAt, LocalDateTime endsAt, String excludeId) {
        List<ScheduledProductPricing> overlaps = scheduledPricingRepository.findOverlappingPublished(
                merchantId, storeId, merchantProductId, startsAt, endsAt, excludeId);

        if (!overlaps.isEmpty()) {
            ScheduledProductPricing first = overlaps.get(0);
            throw new BusinessException(
                    String.format("SCHEDULED_PRICE_CONFLICT: Trùng khoảng thời gian [%s - %s) với lịch giá đã xuất bản ID=%s [%s - %s)",
                            startsAt, endsAt, first.getId(), first.getStartsAt(), first.getEndsAt()),
                    HttpStatus.CONFLICT);
        }
    }

    private ScheduledPricingResponse mapToResponse(ScheduledProductPricing entity) {
        return ScheduledPricingResponse.builder()
                .id(entity.getId())
                .merchantId(entity.getMerchantId())
                .storeId(entity.getStoreId())
                .merchantProductId(entity.getMerchantProductId())
                .pricingMode(entity.getPricingMode())
                .baseSalePrice(entity.getBaseSalePrice())
                .costPricingMethod(entity.getCostPricingMethod())
                .costPricingValue(entity.getCostPricingValue())
                .roundingIncrement(entity.getRoundingIncrement())
                .startsAt(entity.getStartsAt())
                .endsAt(entity.getEndsAt())
                .status(entity.getStatus())
                .createdByMembershipId(entity.getCreatedByMembershipId())
                .updatedByMembershipId(entity.getUpdatedByMembershipId())
                .createdAt(entity.getCreatedAt())
                .updatedAt(entity.getUpdatedAt())
                .version(entity.getVersion())
                .build();
    }

    /** PRI-BR-01/02: a scheduled selling price must be > 0 before it can take effect. */
    private static void requirePublishablePrice(BigDecimal price) {
        if (price == null || price.signum() <= 0) {
            throw new BusinessException("PRICE_INVALID: Giá lịch phải lớn hơn 0", HttpStatus.BAD_REQUEST);
        }
    }
}
