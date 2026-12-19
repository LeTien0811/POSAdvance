package com.posadvance.platform.price.internal.service;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.exception.ResourceNotFoundException;
import com.posadvance.platform.catalog.api.dto.ProductSummaryDto;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.security.SecurityUtils;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;
import com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi;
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
import java.time.Instant;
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

    // Đợt 4 Commit 1: field-inject, không đổi constructor hiện hữu.
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private PricingUnitResolver pricingUnitResolver;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private PricingAuditWriter pricingAuditWriter;

    // Đợt 4 Commit 2b: WorkingContext/advisory lock/expectedVersion.
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private CurrentActorContextProvider actorProvider;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private OrganizationBranchApi organizationBranches;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private MerchantQueryApi merchantQueryApi;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private PricingWriteSupport pricingWriteSupport;

    private PricingWorkingContext context(String contextType, String contextId) {
        var actor = actorProvider != null ? actorProvider.current()
                : SecurityUtils.requireCurrentActor();
        return PricingWorkingContext.resolve(actor, contextType, contextId,
                organizationBranches);
    }

    private void advisoryLock(String merchantId, String storeId,
            String productId, String unitCode) {
        if (pricingWriteSupport != null) {
            pricingWriteSupport.advisoryLock(merchantId, storeId, productId, unitCode);
        }
    }

    private void requireStoreInMerchant(String merchantId, String storeId) {
        if (storeId != null && merchantQueryApi != null
                && !merchantQueryApi.isStoreActive(merchantId, storeId)) {
            throw new BusinessException(
                    "Không tìm thấy Điểm Kinh Doanh thuộc Chuỗi Kinh Doanh này.",
                    HttpStatus.NOT_FOUND, "PRICE_STORE_NOT_FOUND");
        }
    }

    /** Lịch của Chuỗi khác: 404 anti-enumeration, không lộ existence. */
    private ScheduledProductPricing requireOwnedSchedule(String merchantId, String id) {
        ScheduledProductPricing entity = scheduledPricingRepository.findById(id)
                .orElseThrow(() -> new BusinessException(
                        "Không tìm thấy lịch giá: " + id,
                        HttpStatus.NOT_FOUND, "PRICE_SCHEDULE_NOT_FOUND"));
        if (!merchantId.equals(entity.getMerchantId())) {
            throw new BusinessException(
                    "Không tìm thấy lịch giá: " + id,
                    HttpStatus.NOT_FOUND, "PRICE_SCHEDULE_NOT_FOUND");
        }
        return entity;
    }

    private String resolveUnitCode(String merchantId, String productId,
                                   String requestedUnitCode, String fallbackBaseUnit) {
        if (pricingUnitResolver != null) {
            return pricingUnitResolver.resolveUnitCode(
                    merchantId, productId, requestedUnitCode, fallbackBaseUnit);
        }
        String requested = PricingUnitResolver.normalize(requestedUnitCode);
        if (requested != null) {
            return requested;
        }
        String base = PricingUnitResolver.normalize(fallbackBaseUnit);
        if (base == null) {
            throw new BusinessException(
                    "PRICE_BASE_UNIT_UNRESOLVED: Không xác định được đơn vị cơ sở của sản phẩm "
                            + productId, HttpStatus.BAD_REQUEST);
        }
        return base;
    }

    private void audit(ScheduledProductPricing entity, String action, String actor,
                       BigDecimal oldPrice, BigDecimal newPrice) {
        audit(entity, action, actor, oldPrice, newPrice, null, null);
    }

    private void audit(ScheduledProductPricing entity, String action, String actor,
                       BigDecimal oldPrice, BigDecimal newPrice,
                       String reason, PricingWorkingContext context) {
        if (pricingAuditWriter != null) {
            pricingAuditWriter.record(entity.getMerchantId(), entity.getStoreId(),
                    entity.getProductId() != null ? entity.getProductId()
                            : entity.getMerchantProductId(),
                    entity.getUnitCode(),
                    entity.getStoreId() != null ? "STORE_SCHEDULED" : "MERCHANT_SCHEDULED",
                    action, actor, oldPrice, newPrice, "VND",
                    entity.getStartsAt(), entity.getEndsAt(), reason,
                    context == null ? null : context.type(),
                    context == null ? null : context.contextId(), null);
        }
    }

    /** DTO LocalDateTime là giờ tường Asia/Ho_Chi_Minh; entity giữ Instant canonical. */
    private static Instant toInstant(LocalDateTime local) {
        return ScheduledProductPricing.toInstant(local);
    }

    private static LocalDateTime toLocal(Instant instant) {
        return ScheduledProductPricing.toLocal(instant);
    }

    @Transactional
    public ScheduledPricingResponse createScheduledPricing(ScheduledPricingRequest request) {
        return createScheduledPricing(request, null, null);
    }

    /**
     * Tạo lịch DRAFT/ACTIVE theo WorkingContext (2b): chỉ Chuỗi
     * Kinh Doanh ghi, Điểm thuộc mình, product/unit ACTIVE FOR
     * SHARE trước advisory lock, DRAFT chồng được, ACTIVE chồng
     * 409 PRICE_SCHEDULE_OVERLAP kèm khoảng, MANUAL/scale.
     */
    @Transactional
    public ScheduledPricingResponse createScheduledPricing(ScheduledPricingRequest request,
            String contextType, String contextId) {
        PricingWorkingContext context = context(contextType, contextId);
        context.requireWritable();
        String merchantId = context.merchantId();
        String membershipId = context.membershipId();
        String productId = request == null ? null : request.effectiveProductId();
        if (productId == null || productId.isBlank()) {
            throw new BusinessException("Thiếu mã sản phẩm khi tạo lịch giá.",
                    HttpStatus.BAD_REQUEST, "PRICE_PRODUCT_REQUIRED");
        }
        if (request.getStartsAt() == null || request.getEndsAt() == null
                || !request.getStartsAt().isBefore(request.getEndsAt())) {
            throw new BusinessException(
                    "Thời điểm bắt đầu phải trước thời điểm kết thúc của lịch giá.",
                    HttpStatus.BAD_REQUEST, "PRICE_SCHEDULE_RANGE_INVALID");
        }
        PricingWriteSupport.requireManualPrice(request.getBaseSalePrice(),
                request.getPricingMode());
        requireStoreInMerchant(merchantId, request.getStoreId());
        ProductSummaryDto product = productApi().getProductSummary(merchantId, productId)
                .orElseThrow(() -> new BusinessException(
                        "Không tìm thấy sản phẩm thuộc Chuỗi Kinh Doanh: " + productId,
                        HttpStatus.NOT_FOUND, "PRICE_PRODUCT_NOT_FOUND"));
        requireTarget(merchantId, request.getStoreId(), productId, null, "PRICE_SCHEDULING");
        String unitCode = resolveUnitCode(merchantId, productId,
                request.getUnitCode(), product.unitCode());
        advisoryLock(merchantId, request.getStoreId(), productId, unitCode);
        PricingStatus targetStatus = request.getStatus() != null
                ? request.getStatus() : PricingStatus.DRAFT;
        if (targetStatus != PricingStatus.DRAFT && targetStatus != PricingStatus.ACTIVE) {
            throw new BusinessException(
                    "Lịch giá mới chỉ tạo ở trạng thái DRAFT hoặc ACTIVE.",
                    HttpStatus.BAD_REQUEST, "PRICE_SCHEDULE_STATUS_INVALID");
        }
        if (targetStatus == PricingStatus.ACTIVE) {
            checkOverlap(merchantId, request.getStoreId(), productId, unitCode,
                    request.getStartsAt(), request.getEndsAt(), null);
        }
        ScheduledProductPricing entity = ScheduledProductPricing.builder()
                .merchantId(merchantId)
                .storeId(request.getStoreId())
                .merchantProductId(productId)
                .productId(productId)
                .unitCode(unitCode)
                .pricingMode(PricingMode.MANUAL)
                .baseSalePrice(request.getBaseSalePrice())
                .startsAt(toInstant(request.getStartsAt()))
                .endsAt(toInstant(request.getEndsAt()))
                .status(targetStatus)
                .createdByMembershipId(membershipId)
                .updatedByMembershipId(membershipId)
                .build();
        ScheduledProductPricing saved;
        try {
            saved = scheduledPricingRepository.saveAndFlush(entity);
        } catch (org.springframework.dao.DataIntegrityViolationException ex) {
            throw PricingWriteSupport.mapFlushConflict(ex, true,
                    entity.getStartsAt(), entity.getEndsAt());
        }
        audit(saved, targetStatus == PricingStatus.ACTIVE ? "ACTIVATE" : "CREATE",
                membershipId, null, saved.getBaseSalePrice(),
                request.getReason(), context);
        priceHistoryService.recordHistory(
                PriceScope.SCHEDULED_PRICING, product.sourceTemplateId(), merchantId,
                saved.getStoreId(), saved.getMerchantProductId(), saved.getId(),
                PriceChangeType.CREATED, null, saved.getBaseSalePrice(), null,
                mapToResponse(saved, context), null, null,
                "Tạo lịch giá sản phẩm [" + targetStatus + "] từ "
                        + saved.startsAtLocal() + " đến " + saved.endsAtLocal(),
                membershipId, LocalDateTime.now());
        log.info("Chuỗi {} tạo lịch giá {} cho sản phẩm {}, status={}",
                merchantId, saved.getId(), saved.getMerchantProductId(), targetStatus);
        return mapToResponse(saved, context);
    }

    @Transactional
    public ScheduledPricingResponse updateScheduledPricing(String id, ScheduledPricingRequest request) {
        return updateScheduledPricing(id, request, null, null, false);
    }

    /**
     * Sửa lịch chưa chạy (2b): lịch đang chạy cấm sửa giá/startsAt
     * tại chỗ 409 kèm hướng dẫn dừng sớm/tạo lịch kế tiếp; lịch
     * ACTIVE chưa chạy sửa được trong advisory lock + kiểm tra
     * chồng lại; expectedVersion thiếu 400/lệch 409 qua HTTP.
     */
    @Transactional
    public ScheduledPricingResponse updateScheduledPricing(String id,
            ScheduledPricingRequest request, String contextType, String contextId,
            boolean requireExpectedVersion) {
        PricingWorkingContext context = context(contextType, contextId);
        context.requireWritable();
        String merchantId = context.merchantId();
        String membershipId = context.membershipId();
        ScheduledProductPricing entity = requireOwnedSchedule(merchantId, id);
        pricingAccess.requireAny(java.util.List.of("PRICING_MANAGE", "PRICE_SCHEDULING", "PRICE_MANAGEMENT"), "PRICE", null, merchantId, entity.getStoreId());
        if (entity.getStatus() == PricingStatus.CANCELLED
                || entity.getStatus() == PricingStatus.SUPERSEDED) {
            throw new BusinessException(
                    "Không thể chỉnh sửa lịch giá đã hủy/kết thúc.",
                    HttpStatus.CONFLICT, "PRICE_SCHEDULE_NOT_EDITABLE");
        }
        if (requireExpectedVersion) {
            PricingWriteSupport.requireExpectedVersion(
                    request == null ? null : request.getExpectedVersion(),
                    entity.getVersion(), "Lịch giá");
        }
        String productId = request != null && request.effectiveProductId() != null
                ? request.effectiveProductId()
                : (entity.getProductId() != null ? entity.getProductId()
                        : entity.getMerchantProductId());
        String storeId = request != null && request.getStoreId() != null
                ? request.getStoreId() : entity.getStoreId();
        LocalDateTime startsAt = request != null && request.getStartsAt() != null
                ? request.getStartsAt() : entity.startsAtLocal();
        LocalDateTime endsAt = request != null && request.getEndsAt() != null
                ? request.getEndsAt() : entity.endsAtLocal();
        if (startsAt == null || endsAt == null || !startsAt.isBefore(endsAt)) {
            throw new BusinessException(
                    "Thời điểm bắt đầu phải trước thời điểm kết thúc của lịch giá.",
                    HttpStatus.BAD_REQUEST, "PRICE_SCHEDULE_RANGE_INVALID");
        }
        java.time.Instant now = java.time.Instant.now();
        boolean running = PricingWriteSupport.isRunning(entity, now);
        boolean priceChanged = request != null && request.getBaseSalePrice() != null
                && (entity.getBaseSalePrice() == null
                        || request.getBaseSalePrice().compareTo(entity.getBaseSalePrice()) != 0);
        boolean startsChanged = !startsAt.equals(entity.startsAtLocal());
        if (running && (priceChanged || startsChanged
                || !productId.equals(entity.getProductId() != null
                        ? entity.getProductId() : entity.getMerchantProductId())
                || !java.util.Objects.equals(storeId, entity.getStoreId()))) {
            throw new BusinessException(
                    "Lịch giá đang chạy không sửa giá/thời điểm bắt đầu tại chỗ được; "
                            + "hãy dừng sớm lịch này hoặc tạo lịch kế tiếp.",
                    HttpStatus.CONFLICT, "PRICE_SCHEDULE_RUNNING");
        }
        if (request != null && request.getBaseSalePrice() != null) {
            PricingWriteSupport.requireManualPrice(request.getBaseSalePrice(),
                    request.getPricingMode());
        } else if (request != null) {
            PricingWriteSupport.requireManualPrice(entity.getBaseSalePrice(),
                    request.getPricingMode());
        }
        requireStoreInMerchant(merchantId, storeId);
        requireTarget(merchantId, storeId, productId, entity.getId(), "PRICE_SCHEDULING");
        String unitCode = request != null && request.getUnitCode() != null
                ? resolveUnitCode(merchantId, productId, request.getUnitCode(), null)
                : entity.getUnitCode();
        if (unitCode == null) {
            unitCode = resolveUnitCode(merchantId, productId, null, null);
        } else if (pricingUnitResolver != null) {
            pricingUnitResolver.validateProductUnit(merchantId, productId, unitCode);
        }
        advisoryLock(merchantId, storeId, productId, unitCode);
        PricingStatus targetStatus = request != null && request.getStatus() != null
                ? request.getStatus() : entity.getStatus();
        if (targetStatus != PricingStatus.DRAFT && targetStatus != PricingStatus.ACTIVE) {
            throw new BusinessException(
                    "Sửa lịch giá chỉ giữ DRAFT hoặc chuyển ACTIVE; hủy/dừng sớm dùng thao tác riêng.",
                    HttpStatus.BAD_REQUEST, "PRICE_SCHEDULE_STATUS_INVALID");
        }
        if (targetStatus == PricingStatus.ACTIVE) {
            checkOverlap(merchantId, storeId, productId, unitCode,
                    startsAt, endsAt, entity.getId());
        }
        BigDecimal oldPrice = entity.getBaseSalePrice();
        ScheduledPricingResponse oldSnapshot = mapToResponse(entity, context);
        entity.setStoreId(storeId);
        entity.setMerchantProductId(productId);
        entity.setProductId(productId);
        entity.setUnitCode(unitCode);
        entity.setPricingMode(PricingMode.MANUAL);
        if (request != null && request.getBaseSalePrice() != null) {
            entity.setBaseSalePrice(request.getBaseSalePrice());
        }
        entity.setStartsAt(toInstant(startsAt));
        entity.setEndsAt(toInstant(endsAt));
        entity.setStatus(targetStatus);
        entity.setUpdatedByMembershipId(membershipId);
        ScheduledProductPricing saved;
        try {
            saved = scheduledPricingRepository.saveAndFlush(entity);
        } catch (org.springframework.dao.DataIntegrityViolationException ex) {
            throw PricingWriteSupport.mapFlushConflict(ex, true,
                    entity.getStartsAt(), entity.getEndsAt());
        }
        audit(saved, targetStatus == PricingStatus.ACTIVE
                        && oldSnapshot.getStatus() != PricingStatus.ACTIVE
                        ? "ACTIVATE" : "UPDATE",
                membershipId, oldPrice, saved.getBaseSalePrice(),
                request == null ? null : request.getReason(), context);
        priceHistoryService.recordHistory(
                PriceScope.SCHEDULED_PRICING, null, merchantId, saved.getStoreId(),
                saved.getMerchantProductId(), saved.getId(), PriceChangeType.UPDATED,
                oldPrice, saved.getBaseSalePrice(), oldSnapshot,
                mapToResponse(saved, context), null, null,
                "Cập nhật lịch giá ID " + saved.getId(), membershipId, LocalDateTime.now());
        return mapToResponse(saved, context);
    }

    @Transactional
    public ScheduledPricingResponse publishScheduledPricing(String id) {
        return activateScheduledPricing(id, null, null, null, null);
    }

    /**
     * Kích hoạt DRAFT -> ACTIVE (2b): kiểm tra chồng lịch trong
     * advisory lock, va chạm 409 kèm khoảng; lịch đã ACTIVE giữ
     * nguyên (idempotent theo trạng thái), đã hủy 409.
     */
    @Transactional
    public ScheduledPricingResponse activateScheduledPricing(String id,
            Long expectedVersion, String reason, String contextType, String contextId) {
        PricingWorkingContext context = context(contextType, contextId);
        context.requireWritable();
        String merchantId = context.merchantId();
        String membershipId = context.membershipId();
        ScheduledProductPricing entity = requireOwnedSchedule(merchantId, id);
        pricingAccess.requireAny(java.util.List.of("PRICING_MANAGE", "PRICE_SCHEDULING", "PRICE_MANAGEMENT"), "PRICE", null, merchantId, entity.getStoreId());
        if (expectedVersion != null || contextId != null) {
            PricingWriteSupport.requireExpectedVersion(expectedVersion,
                    entity.getVersion(), "Lịch giá");
        }
        if (entity.getStatus() == PricingStatus.CANCELLED
                || entity.getStatus() == PricingStatus.SUPERSEDED) {
            throw new BusinessException("Không thể kích hoạt lịch giá đã hủy/kết thúc.",
                    HttpStatus.CONFLICT, "PRICE_SCHEDULE_NOT_ACTIVATABLE");
        }
        String productId = entity.getProductId() != null
                ? entity.getProductId() : entity.getMerchantProductId();
        requireTarget(merchantId, entity.getStoreId(), productId, entity.getId(), "PRICE_SCHEDULING");
        PricingWriteSupport.requirePrice(entity.getBaseSalePrice());
        String unitCode = entity.getUnitCode();
        if (unitCode == null) {
            unitCode = resolveUnitCode(merchantId, productId, null, null);
            entity.setUnitCode(unitCode);
        } else if (pricingUnitResolver != null) {
            pricingUnitResolver.validateProductUnit(merchantId, productId, unitCode);
        }
        entity.setProductId(productId);
        advisoryLock(merchantId, entity.getStoreId(), productId, unitCode);
        checkOverlap(merchantId, entity.getStoreId(), productId, unitCode,
                entity.startsAtLocal(), entity.endsAtLocal(), entity.getId());
        ScheduledPricingResponse oldSnapshot = mapToResponse(entity, context);
        entity.setStatus(PricingStatus.ACTIVE);
        entity.setUpdatedByMembershipId(membershipId);
        ScheduledProductPricing saved;
        try {
            saved = scheduledPricingRepository.saveAndFlush(entity);
        } catch (org.springframework.dao.DataIntegrityViolationException ex) {
            throw PricingWriteSupport.mapFlushConflict(ex, true,
                    entity.getStartsAt(), entity.getEndsAt());
        }
        audit(saved, "ACTIVATE", membershipId, saved.getBaseSalePrice(),
                saved.getBaseSalePrice(), reason, context);
        priceHistoryService.recordHistory(
                PriceScope.SCHEDULED_PRICING, null, merchantId, saved.getStoreId(),
                saved.getMerchantProductId(), saved.getId(), PriceChangeType.UPDATED,
                saved.getBaseSalePrice(), saved.getBaseSalePrice(), oldSnapshot,
                mapToResponse(saved, context), null, null,
                "Kích hoạt lịch giá " + saved.getId(), membershipId, LocalDateTime.now());
        return mapToResponse(saved, context);
    }

    @Transactional
    public ScheduledPricingResponse cancelScheduledPricing(String id) {
        return cancelScheduledPricing(id, null, null, null, null, false);
    }

    /**
     * Hủy lịch (2b). Dừng sớm theo biên Mục 12.3: now > startsAt
     * thì endsAt = now + CANCELLED; now <= startsAt chỉ CANCELLED
     * giữ nguyên endsAt (không vỡ CHECK startsAt < endsAt). Audit
     * EARLY_STOP khi dừng sớm, CANCEL khi hủy thường.
     */
    @Transactional
    public ScheduledPricingResponse cancelScheduledPricing(String id,
            Long expectedVersion, String reason, String contextType, String contextId,
            boolean earlyStop) {
        PricingWorkingContext context = context(contextType, contextId);
        context.requireWritable();
        String merchantId = context.merchantId();
        String membershipId = context.membershipId();
        ScheduledProductPricing entity = requireOwnedSchedule(merchantId, id);
        pricingAccess.requireAny(java.util.List.of("PRICING_MANAGE", "PRICE_SCHEDULING", "PRICE_MANAGEMENT"), "PRICE", null, merchantId, entity.getStoreId());
        if (expectedVersion != null || contextId != null) {
            PricingWriteSupport.requireExpectedVersion(expectedVersion,
                    entity.getVersion(), "Lịch giá");
        }
        if (entity.getStatus() == PricingStatus.CANCELLED) {
            return mapToResponse(entity, context);
        }
        String productId = entity.getProductId() != null
                ? entity.getProductId() : entity.getMerchantProductId();
        String unitCode = entity.getUnitCode();
        if (unitCode != null && pricingUnitResolver != null) {
            pricingUnitResolver.validateProductUnit(merchantId, productId, unitCode);
        }
        if (unitCode != null) {
            advisoryLock(merchantId, entity.getStoreId(), productId, unitCode);
        }
        ScheduledPricingResponse oldSnapshot = mapToResponse(entity, context);
        java.time.Instant now = java.time.Instant.now();
        boolean running = PricingWriteSupport.isRunning(entity, now);
        if (earlyStop && entity.getStartsAt() != null && now.isAfter(entity.getStartsAt())
                && entity.getEndsAt() != null && now.isBefore(entity.getEndsAt())) {
            entity.setEndsAt(now);
        }
        entity.setStatus(PricingStatus.CANCELLED);
        entity.setUpdatedByMembershipId(membershipId);
        ScheduledProductPricing saved;
        try {
            saved = scheduledPricingRepository.saveAndFlush(entity);
        } catch (org.springframework.dao.DataIntegrityViolationException ex) {
            throw PricingWriteSupport.mapFlushConflict(ex, true,
                    entity.getStartsAt(), entity.getEndsAt());
        }
        audit(saved, earlyStop ? "EARLY_STOP" : "CANCEL", membershipId,
                saved.getBaseSalePrice(), null, reason, context);
        priceHistoryService.recordHistory(
                PriceScope.SCHEDULED_PRICING, null, merchantId, saved.getStoreId(),
                saved.getMerchantProductId(), saved.getId(), PriceChangeType.DEACTIVATED,
                saved.getBaseSalePrice(), null, oldSnapshot,
                mapToResponse(saved, context), null, null,
                (earlyStop ? "Dừng sớm lịch giá " : "Hủy lịch giá ") + saved.getId()
                        + (running ? " đang chạy" : ""),
                membershipId, LocalDateTime.now());
        return mapToResponse(saved, context);
    }

    /** Dừng sớm lịch theo biên EARLY_STOP (Mục 12.3). */
    @Transactional
    public ScheduledPricingResponse earlyStopScheduledPricing(String id,
            Long expectedVersion, String reason, String contextType, String contextId) {
        return cancelScheduledPricing(id, expectedVersion, reason,
                contextType, contextId, true);
    }

    @Transactional(readOnly = true)
    public ScheduledPricingResponse getScheduledPricingById(String id) {
        return getScheduledPricingById(id, null, null, null);
    }

    @Transactional(readOnly = true)
    public ScheduledPricingResponse getScheduledPricingById(String id,
            String merchantFilter, String contextType, String contextId) {
        PricingWorkingContext context = context(contextType, contextId);
        String merchantId = resolveReadMerchant(context, merchantFilter);
        if (merchantId == null) {
            throw new BusinessException("Chưa chọn Chuỗi Kinh Doanh để xem lịch giá.",
                    HttpStatus.NOT_FOUND, "PRICE_MERCHANT_NOT_SELECTED");
        }
        ScheduledProductPricing entity = requireOwnedSchedule(merchantId, id);
        if (context.isStore() && entity.getStoreId() != null
                && !context.storeId().equals(entity.getStoreId())) {
            throw new BusinessException("Không tìm thấy lịch giá: " + id,
                    HttpStatus.NOT_FOUND, "PRICE_SCHEDULE_NOT_FOUND");
        }
        if (!context.isGroup()) {
            pricingAccess.requireAny(java.util.List.of("PRICING_READ", "PRICING_MANAGE", "PRICE_CATALOG"), "PRICE", null, merchantId, entity.getStoreId());
        }
        return mapToResponse(entity, context);
    }

    private String resolveReadMerchant(PricingWorkingContext context, String merchantFilter) {
        String filter = merchantFilter == null || merchantFilter.isBlank()
                ? null : merchantFilter.trim();
        if (context.isGroup()) {
            if (filter == null) {
                return null;
            }
            if (organizationBranches == null
                    || !organizationBranches.findActiveMerchantIdsInGroup(context.groupId())
                            .contains(filter)) {
                throw new BusinessException(
                        "Không tìm thấy Chuỗi Kinh Doanh thuộc Hệ Thống Kinh Doanh này.",
                        HttpStatus.NOT_FOUND, "PRICE_MERCHANT_NOT_FOUND");
            }
            return filter;
        }
        if (filter != null && !filter.equals(context.merchantId())) {
            throw new BusinessException(
                    "Không tìm thấy Chuỗi Kinh Doanh trong ngữ cảnh này.",
                    HttpStatus.NOT_FOUND, "PRICE_MERCHANT_NOT_FOUND");
        }
        return context.merchantId();
    }

    @Transactional(readOnly = true)
    public Page<ScheduledPricingResponse> searchScheduledPricing(
            String storeId,
            String merchantProductId,
            PricingMode pricingMode,
            PricingStatus status,
            Pageable pageable) {
        return searchScheduledPricing(storeId, merchantProductId, pricingMode, status,
                pageable, null, null, null);
    }

    @Transactional(readOnly = true)
    public Page<ScheduledPricingResponse> searchScheduledPricing(
            String storeId, String merchantProductId, PricingMode pricingMode,
            PricingStatus status, Pageable pageable,
            String merchantFilter, String contextType, String contextId) {
        PricingWorkingContext context = context(contextType, contextId);
        String merchantId = resolveReadMerchant(context, merchantFilter);
        if (merchantId == null) {
            return Page.empty(pageable);
        }
        String effectiveStoreId = storeId;
        if (context.isStore()) {
            if (storeId != null && !storeId.isBlank()
                    && !context.storeId().equals(storeId)) {
                throw new BusinessException(
                        "Không tìm thấy Điểm Kinh Doanh trong ngữ cảnh này.",
                        HttpStatus.NOT_FOUND, "PRICE_STORE_NOT_FOUND");
            }
            effectiveStoreId = context.storeId();
        }
        requireStoreInMerchant(merchantId, effectiveStoreId);
        if (!context.isGroup()) {
            pricingAccess.requireAny(java.util.List.of("PRICING_READ", "PRICING_MANAGE", "PRICE_CATALOG"), "PRICE", null, merchantId, effectiveStoreId);
        }
        // Lọc STORE ở Điểm mình vẫn thấy lịch tầng Chuỗi (storeId
        // null) qua search hai lượt hợp nhất? Repository search lọc
        // storeId chính xác; lịch Chuỗi áp cho mọi Điểm nên Điểm đọc
        // danh sách lịch của chính Điểm + lịch Chuỗi bằng cách tra
        // storeId null khi không lọc Điểm tường minh ở cấp Chuỗi.
        return scheduledPricingRepository.search(merchantId, effectiveStoreId,
                        merchantProductId, pricingMode, status, pageable)
                .map(entity -> mapToResponse(entity, context));
    }

    @Transactional
    public ScheduledPricingResponse reuseFromHistory(String priceHistoryId, PriceHistoryReuseRequest request) {
        return reuseFromHistory(priceHistoryId, request, null, null);
    }

    @Transactional
    public ScheduledPricingResponse reuseFromHistory(String priceHistoryId,
            PriceHistoryReuseRequest request, String contextType, String contextId) {
        PricingWorkingContext context = context(contextType, contextId);
        context.requireWritable();
        String merchantId = context.merchantId();

        ProductPriceHistory history = historyRepository.findById(priceHistoryId)
                .orElseThrow(() -> new BusinessException(
                        "Không tìm thấy bản ghi lịch sử giá: " + priceHistoryId,
                        HttpStatus.NOT_FOUND, "PRICE_HISTORY_NOT_FOUND"));

        if (history.getMerchantId() == null || !merchantId.equals(history.getMerchantId())) {
            throw new BusinessException(
                    "Không tìm thấy bản ghi lịch sử giá: " + priceHistoryId,
                    HttpStatus.NOT_FOUND, "PRICE_HISTORY_NOT_FOUND");
        }

        if (request.getStartsAt().isAfter(request.getEndsAt()) || request.getStartsAt().isEqual(request.getEndsAt())) {
            throw new BusinessException("Thời điểm bắt đầu (startsAt) phải nhỏ hơn thời điểm kết thúc (endsAt)", HttpStatus.BAD_REQUEST);
        }

        pricingAccess.requireAny(java.util.List.of("PRICING_READ", "PRICING_MANAGE", "PRICE_CATALOG"), "PRICE", null, merchantId, history.getStoreId());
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

        ScheduledPricingResponse created = createScheduledPricing(createReq, contextType, contextId);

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
                context.membershipId(),
                LocalDateTime.now());

        log.info("Chuỗi {} thực hiện ReUse thành công từ lịch sử {} sang lịch giá mới {}",
                merchantId, priceHistoryId, created.getId());

        return created;
    }

    private void requireTarget(String merchantId, String storeId, String productId, String id, String action) {
        pricingAccess.requireAny(java.util.List.of("PRICING_MANAGE", action, "PRICE_MANAGEMENT"),
                "PRICE", null, merchantId, storeId);
        var product = productApi().getProductSummary(merchantId, productId)
                .orElseThrow(() -> new BusinessException(
                        "Không tìm thấy sản phẩm thuộc Chuỗi Kinh Doanh: " + productId,
                        HttpStatus.NOT_FOUND, "PRICE_PRODUCT_NOT_FOUND"));
        if (product.storeId() != null && !product.storeId().equals(storeId))
            throw new BusinessException(
                    "Sản phẩm thuộc phạm vi riêng của một Điểm Kinh Doanh khác.",
                    HttpStatus.BAD_REQUEST, "PRICE_PRODUCT_SCOPE_MISMATCH");
    }

    private void checkOverlap(String merchantId, String storeId, String merchantProductId,
                              String unitCode,
                              LocalDateTime startsAt, LocalDateTime endsAt, String excludeId) {
        List<ScheduledProductPricing> overlaps = scheduledPricingRepository.findOverlappingActive(
                merchantId, storeId, merchantProductId, unitCode,
                toInstant(startsAt), toInstant(endsAt), startsAt, endsAt, excludeId);
        if (!overlaps.isEmpty()) {
            throw PricingWriteSupport.overlap(
                    toInstant(startsAt), toInstant(endsAt), overlaps.get(0));
        }
    }

    private ScheduledPricingResponse mapToResponse(ScheduledProductPricing entity) {
        return mapToResponse(entity, null);
    }

    private ScheduledPricingResponse mapToResponse(ScheduledProductPricing entity,
            PricingWorkingContext context) {
        java.time.Instant now = java.time.Instant.now();
        boolean running = PricingWriteSupport.isRunning(entity, now);
        boolean editable = context != null && context.isMerchant()
                && entity.getStatus() != PricingStatus.CANCELLED
                && entity.getStatus() != PricingStatus.SUPERSEDED && !running;
        String disabledReason = context == null ? null
                : context.disabledReason() != null ? context.disabledReason()
                : running ? "Lịch giá đang chạy; chỉ dừng sớm hoặc tạo lịch kế tiếp."
                : entity.getStatus() == PricingStatus.CANCELLED
                        ? "Lịch giá đã hủy." : null;
        return ScheduledPricingResponse.builder()
                .id(entity.getId())
                .merchantId(entity.getMerchantId())
                .storeId(entity.getStoreId())
                .merchantProductId(entity.getMerchantProductId())
                .productId(entity.getProductId())
                .unitCode(entity.getUnitCode())
                .pricingMode(entity.getPricingMode())
                .baseSalePrice(entity.getBaseSalePrice())
                .costPricingMethod(entity.getCostPricingMethod())
                .costPricingValue(entity.getCostPricingValue())
                .roundingIncrement(entity.getRoundingIncrement())
                .startsAt(entity.startsAtLocal())
                .endsAt(entity.endsAtLocal())
                .status(entity.getStatus())
                .createdByMembershipId(entity.getCreatedByMembershipId())
                .updatedByMembershipId(entity.getUpdatedByMembershipId())
                .createdAt(entity.getCreatedAt())
                .updatedAt(entity.getUpdatedAt())
                .version(entity.getVersion())
                .displayStatus(PricingWriteSupport.displayStatus(
                        entity.getStatus(), entity.getEndsAt(), now))
                .editable(editable)
                .disabledReason(disabledReason)
                .build();
    }

    /** Đợt 4 quyết định Owner 6: giá lịch 0 hợp lệ, âm/thiếu bị chặn. */
    private static void requirePublishablePrice(BigDecimal price) {
        if (price == null || price.signum() < 0) {
            throw new BusinessException("PRICE_INVALID: Giá lịch không được âm (giá 0 hợp lệ)", HttpStatus.BAD_REQUEST);
        }
    }
}
