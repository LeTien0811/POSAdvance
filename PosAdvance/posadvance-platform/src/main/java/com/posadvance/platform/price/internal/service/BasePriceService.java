package com.posadvance.platform.price.internal.service;

import com.posadvance.platform.catalog.api.dto.ProductSummaryDto;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.exception.ResourceNotFoundException;
import com.posadvance.platform.common.security.SecurityUtils;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;
import com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi;
import com.posadvance.platform.price.api.dto.request.MerchantBasePriceRequest;
import com.posadvance.platform.price.api.dto.request.StoreBasePriceRequest;
import com.posadvance.platform.price.api.dto.request.SystemBasePriceRequest;
import com.posadvance.platform.price.api.dto.response.MerchantBasePriceResponse;
import com.posadvance.platform.price.api.dto.response.StoreBasePriceResponse;
import com.posadvance.platform.price.api.dto.response.SystemBasePriceResponse;
import com.posadvance.platform.price.internal.enums.PriceChangeType;
import com.posadvance.platform.price.internal.enums.PriceScope;
import com.posadvance.platform.price.internal.enums.PricingMode;
import com.posadvance.platform.price.internal.entity.MerchantProductBasePrice;
import com.posadvance.platform.price.internal.entity.StoreProductBasePrice;
import com.posadvance.platform.price.internal.entity.SystemProductBasePrice;
import com.posadvance.platform.price.internal.repository.MerchantProductBasePriceRepository;
import com.posadvance.platform.price.internal.repository.StoreProductBasePriceRepository;
import com.posadvance.platform.price.internal.repository.SystemProductBasePriceRepository;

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
public class BasePriceService {

    private final SystemProductBasePriceRepository systemBasePriceRepository;
    private final MerchantProductBasePriceRepository merchantBasePriceRepository;
    private final StoreProductBasePriceRepository storeBasePriceRepository;
    private final PriceHistoryService priceHistoryService;
    private final MerchantQueryApi merchantQueryApi;
    private final PricingTargetAccess pricingAccess;
    private final org.springframework.beans.factory.ObjectProvider<com.posadvance.platform.product.api.ProductApi> productApiProvider;

    // Đợt 4 Commit 1: field-inject để không đổi constructor hiện hữu
    // (test khởi tạo thủ công). Spring nạp bean thật; thiếu bean ở
    // slice test thì fallback đơn vị cơ sở từ summary và bỏ qua audit.
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private PricingUnitResolver pricingUnitResolver;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private PricingAuditWriter pricingAuditWriter;

    // Đợt 4 Commit 2b: WorkingContext + advisory lock + validate
    // FOR SHARE. Field-inject không đổi constructor hiện hữu.
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private CurrentActorContextProvider actorProvider;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private OrganizationBranchApi organizationBranches;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private PricingWriteSupport pricingWriteSupport;

    private PricingWorkingContext context(String contextType, String contextId) {
        var actor = actorProvider != null ? actorProvider.current()
                : SecurityUtils.requireCurrentActor();
        return PricingWorkingContext.resolve(actor,
                contextType, contextId, organizationBranches);
    }

    private void advisoryLock(String merchantId, String storeId,
            String productId, String unitCode) {
        if (pricingWriteSupport != null) {
            pricingWriteSupport.advisoryLock(merchantId, storeId, productId, unitCode);
        }
    }

    /**
     * Chuỗi Kinh Doanh được đọc theo context: GROUP lọc Chuỗi con
     * thuộc Hệ Thống (chưa chọn -> null = rỗng, Chuỗi ngoài Hệ
     * Thống 404), MERCHANT/STORE là Chuỗi của context (client khai
     * Chuỗi khác 404).
     */
    String resolveReadMerchant(PricingWorkingContext context, String merchantFilter) {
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

    /** Điểm ngoài Chuỗi Kinh Doanh: 404 anti-enumeration (2b). */
    private void requireStoreInMerchant(String merchantId, String storeId) {
        if (storeId == null || storeId.isBlank()
                || !merchantQueryApi.isStoreActive(merchantId, storeId)) {
            throw new BusinessException(
                    "Không tìm thấy Điểm Kinh Doanh thuộc Chuỗi Kinh Doanh này.",
                    HttpStatus.NOT_FOUND, "PRICE_STORE_NOT_FOUND");
        }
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

    private void audit(String merchantId, String storeId, String productId, String unitCode,
                       String tier, String action, String actor,
                       BigDecimal oldPrice, BigDecimal newPrice, String currencyCode) {
        audit(merchantId, storeId, productId, unitCode, tier, action, actor,
                oldPrice, newPrice, currencyCode, null, null);
    }

    private void audit(String merchantId, String storeId, String productId, String unitCode,
                       String tier, String action, String actor,
                       BigDecimal oldPrice, BigDecimal newPrice, String currencyCode,
                       String reason, PricingWorkingContext context) {
        if (pricingAuditWriter != null) {
            pricingAuditWriter.record(merchantId, storeId, productId, unitCode, tier, action,
                    actor, oldPrice, newPrice, currencyCode,
                    (java.time.LocalDateTime) null, null, reason,
                    context == null ? null : context.type(),
                    context == null ? null : context.contextId(), null);
        }
    }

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


    // =========================================================================
    // 1. SYSTEM PRODUCT BASE PRICE (System Admin only)
    // =========================================================================

    @Transactional
    public SystemBasePriceResponse setSystemBasePrice(SystemBasePriceRequest request) {
        requirePositivePrice(request == null ? null : request.getBaseSalePrice());
        if (!SecurityUtils.isSystemAdmin()) {
            throw new BusinessException("Chỉ Quản trị viên hệ thống mới có quyền cấu hình giá gốc hệ thống", HttpStatus.FORBIDDEN);
        }

        String userId = SecurityUtils.getCurrentKeycloakUserId();
        SystemProductBasePrice entity = systemBasePriceRepository.findByProductId(request.getProductId())
                .orElse(null);

        PriceChangeType changeType;
        BigDecimal oldPrice = null;
        Object oldConfig = null;

        if (entity == null) {
            changeType = PriceChangeType.CREATED;
            entity = SystemProductBasePrice.builder()
                    .productId(request.getProductId())
                    .baseSalePrice(request.getBaseSalePrice())
                    .currencyCode(request.getCurrencyCode() != null ? request.getCurrencyCode() : "VND")
                    .status(request.getStatus() != null ? request.getStatus() : "ACTIVE")
                    .updatedBySystemUserId(userId)
                    .build();
        } else {
            changeType = PriceChangeType.UPDATED;
            oldPrice = entity.getBaseSalePrice();
            oldConfig = mapSystemToResponse(entity);

            entity.setBaseSalePrice(request.getBaseSalePrice());
            if (request.getCurrencyCode() != null) {
                entity.setCurrencyCode(request.getCurrencyCode());
            }
            if (request.getStatus() != null) {
                entity.setStatus(request.getStatus());
            }
            entity.setUpdatedBySystemUserId(userId);
        }

        SystemProductBasePrice saved = systemBasePriceRepository.save(entity);

        // Ghi nhận lịch sử giá hệ thống
        priceHistoryService.recordHistory(
                PriceScope.SYSTEM_PRODUCT,
                saved.getProductId(),
                null,
                null,
                null,
                saved.getId(),
                changeType,
                oldPrice,
                saved.getBaseSalePrice(),
                oldConfig,
                mapSystemToResponse(saved),
                null,
                null,
                "Cập nhật giá gốc hệ thống cho mẫu sản phẩm " + saved.getProductId(),
                userId,
                LocalDateTime.now()
        );

        log.info("Quản trị viên {} đã cập nhật giá gốc hệ thống cho sản phẩm {} thành {}",
                userId, saved.getProductId(), saved.getBaseSalePrice());

        return mapSystemToResponse(saved);
    }

    @Transactional(readOnly = true)
    public SystemBasePriceResponse getSystemBasePrice(String productId) {
        SystemProductBasePrice entity = systemBasePriceRepository.findByProductId(productId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy giá gốc hệ thống cho sản phẩm: " + productId));
        return mapSystemToResponse(entity);
    }

    @Transactional(readOnly = true)
    public Page<SystemBasePriceResponse> getSystemBasePrices(String status, Pageable pageable) {
        if (!SecurityUtils.isSystemAdmin()) {
            throw new BusinessException("Chỉ Quản trị viên hệ thống mới có quyền xem danh sách giá gốc hệ thống", HttpStatus.FORBIDDEN);
        }
        Page<SystemProductBasePrice> page = status != null
                ? systemBasePriceRepository.findByStatus(status, pageable)
                : systemBasePriceRepository.findAll(pageable);
        return page.map(this::mapSystemToResponse);
    }

    // =========================================================================
    // 2. MERCHANT PRODUCT BASE PRICE (Tenant scoped)
    // =========================================================================

    @Transactional
    public MerchantBasePriceResponse setMerchantBasePrice(MerchantBasePriceRequest request) {
        return setMerchantBasePrice(request, null, null, false);
    }

    /**
     * Ghi giá base Chuỗi Kinh Doanh theo WorkingContext (2b): chỉ
     * cấp Chuỗi ghi được (Hệ Thống/Điểm 403), expectedVersion bắt
     * buộc qua HTTP, MANUAL/scale, khóa Product FOR SHARE trước
     * advisory lock Pricing, audit cùng transaction.
     */
    @Transactional
    public MerchantBasePriceResponse setMerchantBasePrice(MerchantBasePriceRequest request,
            String contextType, String contextId, boolean requireExpectedVersion) {
        PricingWriteSupport.requireManualPrice(
                request == null ? null : request.getBaseSalePrice(),
                request == null ? null : request.getPricingMode());
        PricingWorkingContext context = context(contextType, contextId);
        context.requireWritable();
        String merchantId = context.merchantId();
        String productId = request.effectiveProductId();
        if (productId == null || productId.isBlank()) {
            throw new BusinessException("Thiếu mã sản phẩm khi cấu hình giá.",
                    HttpStatus.BAD_REQUEST, "PRICE_PRODUCT_REQUIRED");
        }
        pricingAccess.requireAny(java.util.List.of("PRICING_MANAGE", "PRICE_MANAGEMENT"), "PRICE", null, merchantId, null);
        String membershipId = context.membershipId();

        ProductSummaryDto product = productApi().getProductSummary(merchantId, productId)
                .orElseThrow(() -> new BusinessException(
                        "Không tìm thấy sản phẩm thuộc Chuỗi Kinh Doanh: " + productId,
                        HttpStatus.NOT_FOUND, "PRICE_PRODUCT_NOT_FOUND"));

        if (product.storeId() != null) {
            throw new BusinessException("Sản phẩm thuộc phạm vi riêng của một Điểm Kinh Doanh, "
                    + "vui lòng thiết lập giá tại Điểm đó thay vì giá gốc toàn Chuỗi Kinh Doanh",
                    HttpStatus.BAD_REQUEST);
        }

        String unitCode = resolveUnitCode(merchantId, productId,
                request.getUnitCode(), product.unitCode());
        advisoryLock(merchantId, null, productId, unitCode);
        MerchantProductBasePrice entity = merchantBasePriceRepository
                .findByMerchantIdAndProductIdAndUnitCode(
                        merchantId, productId, unitCode)
                .orElse(null);
        if (requireExpectedVersion) {
            PricingWriteSupport.requireExpectedVersion(request.getExpectedVersion(),
                    entity == null ? null : entity.getVersion(),
                    "Giá gốc Chuỗi Kinh Doanh");
        }

        PriceChangeType changeType;
        BigDecimal oldPrice = null;
        Object oldConfig = null;

        PricingMode mode = request.getPricingMode() != null ? request.getPricingMode() : PricingMode.MANUAL;

        if (entity == null) {
            changeType = PriceChangeType.CREATED;
            entity = MerchantProductBasePrice.builder()
                    .merchantId(merchantId)
                    .merchantProductId(productId)
                    .productId(productId)
                    .unitCode(unitCode)
                    .baseSalePrice(request.getBaseSalePrice())
                    .currencyCode(request.getCurrencyCode() != null ? request.getCurrencyCode() : "VND")
                    .pricingMode(mode)
                    .costPricingMethod(request.getCostPricingMethod())
                    .costPricingValue(request.getCostPricingValue())
                    .roundingIncrement(request.getRoundingIncrement())
                    .status(request.getStatus() != null ? request.getStatus() : "ACTIVE")
                    .updatedByMembershipId(membershipId)
                    .build();
        } else {
            changeType = PriceChangeType.UPDATED;
            oldPrice = entity.getBaseSalePrice();
            oldConfig = mapMerchantToResponse(entity);

            entity.setProductId(productId);
            entity.setUnitCode(unitCode);
            entity.setBaseSalePrice(request.getBaseSalePrice());
            if (request.getCurrencyCode() != null) {
                entity.setCurrencyCode(request.getCurrencyCode());
            }
            entity.setPricingMode(mode);
            entity.setCostPricingMethod(request.getCostPricingMethod());
            entity.setCostPricingValue(request.getCostPricingValue());
            entity.setRoundingIncrement(request.getRoundingIncrement());
            if (request.getStatus() != null) {
                entity.setStatus(request.getStatus());
            }
            entity.setUpdatedByMembershipId(membershipId);
        }

        MerchantProductBasePrice saved;
        try {
            saved = merchantBasePriceRepository.saveAndFlush(entity);
        } catch (org.springframework.dao.DataIntegrityViolationException ex) {
            throw PricingWriteSupport.mapFlushConflict(ex, false, null, null);
        }
        audit(merchantId, null, saved.getProductId(), saved.getUnitCode(), "MERCHANT_BASE",
                changeType == PriceChangeType.CREATED ? "CREATE" : "UPDATE", membershipId,
                oldPrice, saved.getBaseSalePrice(), saved.getCurrencyCode(),
                request.getReason(), context);

        // Ghi nhận lịch sử giá Merchant
        priceHistoryService.recordHistory(
                PriceScope.MERCHANT_PRODUCT,
                product.getSourceTemplateId(),
                merchantId,
                null,
                saved.getMerchantProductId(),
                saved.getId(),
                changeType,
                oldPrice,
                saved.getBaseSalePrice(),
                oldConfig,
                mapMerchantToResponse(saved),
                null,
                null,
                "Cập nhật giá gốc Merchant cho sản phẩm " + saved.getMerchantProductId(),
                membershipId,
                LocalDateTime.now()
        );

        log.info("Merchant {} cập nhật giá gốc cho sản phẩm {} thành {}",
                merchantId, saved.getMerchantProductId(), saved.getBaseSalePrice());

        return mapMerchantToResponse(saved);
    }

    @Transactional(readOnly = true)
    public MerchantBasePriceResponse getMerchantBasePrice(String merchantProductId) {
        return getMerchantBasePrice(merchantProductId, null, null, null);
    }

    @Transactional(readOnly = true)
    public MerchantBasePriceResponse getMerchantBasePrice(String merchantProductId,
            String merchantFilter, String contextType, String contextId) {
        PricingWorkingContext context = context(contextType, contextId);
        String merchantId = resolveReadMerchant(context, merchantFilter);
        if (merchantId == null) {
            throw new BusinessException("Chưa chọn Chuỗi Kinh Doanh để xem giá.",
                    HttpStatus.NOT_FOUND, "PRICE_MERCHANT_NOT_SELECTED");
        }
        if (!context.isGroup()) {
            pricingAccess.requireAny(java.util.List.of("PRICING_READ", "PRICING_MANAGE", "PRICE_CATALOG"), "PRICE", null, merchantId, null);
        }
        // Caller cũ đọc giá đơn vị cơ sở; sản phẩm nhiều đơn vị có nhiều
        // dòng nên không dùng Optional finder theo merchantProductId nữa.
        var rows = merchantBasePriceRepository.findByMerchantIdAndMerchantProductIdIn(
                merchantId, java.util.List.of(merchantProductId));
        MerchantProductBasePrice entity = pickBaseUnitRow(merchantId, merchantProductId, rows,
                MerchantProductBasePrice::getUnitCode);
        if (entity == null) {
            throw new BusinessException("Chưa cấu hình giá gốc Chuỗi Kinh Doanh cho sản phẩm: " + merchantProductId, HttpStatus.NOT_FOUND, "PRICE_NOT_CONFIGURED");
        }
        return mapMerchantToResponse(entity);
    }

    @Transactional(readOnly = true)
    public Page<MerchantBasePriceResponse> getMerchantBasePrices(String status, Pageable pageable) {
        return getMerchantBasePrices(status, pageable, null, null, null);
    }

    @Transactional(readOnly = true)
    public Page<MerchantBasePriceResponse> getMerchantBasePrices(String status, Pageable pageable,
            String merchantFilter, String contextType, String contextId) {
        PricingWorkingContext context = context(contextType, contextId);
        String merchantId = resolveReadMerchant(context, merchantFilter);
        if (merchantId == null) {
            return Page.empty(pageable);
        }
        if (!context.isGroup()) {
            pricingAccess.requireAny(java.util.List.of("PRICING_READ", "PRICING_MANAGE", "PRICE_CATALOG"), "PRICE", null, merchantId, null);
        }
        Page<MerchantProductBasePrice> page = status != null
                ? merchantBasePriceRepository.findByMerchantIdAndStatus(merchantId, status, pageable)
                : merchantBasePriceRepository.findByMerchantId(merchantId, pageable);
        return page.map(this::mapMerchantToResponse);
    }

    // =========================================================================
    // 3. STORE PRODUCT BASE PRICE (Store override)
    // =========================================================================

    @Transactional
    public StoreBasePriceResponse setStoreBasePrice(StoreBasePriceRequest request) {
        return setStoreBasePrice(request, null, null, false);
    }

    /** Ghi giá base một Điểm thuộc Chuỗi mình theo WorkingContext (2b). */
    @Transactional
    public StoreBasePriceResponse setStoreBasePrice(StoreBasePriceRequest request,
            String contextType, String contextId, boolean requireExpectedVersion) {
        PricingWriteSupport.requirePrice(request == null ? null : request.getBaseSalePrice());
        PricingWorkingContext context = context(contextType, contextId);
        context.requireWritable();
        String merchantId = context.merchantId();
        String productId = request.effectiveProductId();
        if (productId == null || productId.isBlank()) {
            throw new BusinessException("Thiếu mã sản phẩm khi cấu hình giá.",
                    HttpStatus.BAD_REQUEST, "PRICE_PRODUCT_REQUIRED");
        }
        requireStoreInMerchant(merchantId, request.getStoreId());
        pricingAccess.requireAny(java.util.List.of("PRICING_MANAGE", "PRICE_MANAGEMENT"), "PRICE", null, merchantId, request.getStoreId());
        String membershipId = context.membershipId();

        ProductSummaryDto product = productApi().getProductSummary(merchantId, productId)
                .orElseThrow(() -> new BusinessException(
                        "Không tìm thấy sản phẩm thuộc Chuỗi Kinh Doanh: " + productId,
                        HttpStatus.NOT_FOUND, "PRICE_PRODUCT_NOT_FOUND"));

        if (product.storeId() != null && !product.storeId().equals(request.getStoreId())) {
            throw new BusinessException(
                    "Sản phẩm thuộc phạm vi riêng của một Điểm Kinh Doanh khác, "
                            + "không thể thiết lập giá cho Điểm này",
                    HttpStatus.BAD_REQUEST);
        }

        String unitCode = resolveUnitCode(merchantId, productId,
                request.getUnitCode(), product.unitCode());
        advisoryLock(merchantId, request.getStoreId(), productId, unitCode);
        StoreProductBasePrice entity = storeBasePriceRepository
                .findByMerchantIdAndStoreIdAndProductIdAndUnitCode(
                        merchantId, request.getStoreId(), productId, unitCode)
                .orElse(null);
        if (requireExpectedVersion) {
            PricingWriteSupport.requireExpectedVersion(request.getExpectedVersion(),
                    entity == null ? null : entity.getVersion(),
                    "Giá gốc Điểm Kinh Doanh");
        }

        PriceChangeType changeType;
        BigDecimal oldPrice = null;
        Object oldConfig = null;

        if (entity == null) {
            changeType = PriceChangeType.CREATED;
            entity = StoreProductBasePrice.builder()
                    .merchantId(merchantId)
                    .storeId(request.getStoreId())
                    .merchantProductId(productId)
                    .productId(productId)
                    .unitCode(unitCode)
                    .baseSalePrice(request.getBaseSalePrice())
                    .currencyCode(request.getCurrencyCode() != null ? request.getCurrencyCode() : "VND")
                    .status(request.getStatus() != null ? request.getStatus() : "ACTIVE")
                    .updatedByMembershipId(membershipId)
                    .build();
        } else {
            changeType = PriceChangeType.UPDATED;
            oldPrice = entity.getBaseSalePrice();
            oldConfig = mapStoreToResponse(entity);

            entity.setProductId(productId);
            entity.setUnitCode(unitCode);
            entity.setBaseSalePrice(request.getBaseSalePrice());
            if (request.getCurrencyCode() != null) {
                entity.setCurrencyCode(request.getCurrencyCode());
            }
            if (request.getStatus() != null) {
                entity.setStatus(request.getStatus());
            }
            entity.setUpdatedByMembershipId(membershipId);
        }

        StoreProductBasePrice saved;
        try {
            saved = storeBasePriceRepository.saveAndFlush(entity);
        } catch (org.springframework.dao.DataIntegrityViolationException ex) {
            throw PricingWriteSupport.mapFlushConflict(ex, false, null, null);
        }
        audit(merchantId, saved.getStoreId(), saved.getProductId(), saved.getUnitCode(),
                "STORE_BASE", changeType == PriceChangeType.CREATED ? "CREATE" : "UPDATE",
                membershipId, oldPrice, saved.getBaseSalePrice(), saved.getCurrencyCode(),
                request.getReason(), context);

        // Ghi nhận lịch sử giá Store override
        priceHistoryService.recordHistory(
                PriceScope.STORE_PRODUCT,
                product.getSourceTemplateId(),
                merchantId,
                saved.getStoreId(),
                saved.getMerchantProductId(),
                saved.getId(),
                changeType,
                oldPrice,
                saved.getBaseSalePrice(),
                oldConfig,
                mapStoreToResponse(saved),
                null,
                null,
                "Cập nhật giá ghi đè Store " + saved.getStoreId() + " cho sản phẩm " + saved.getMerchantProductId(),
                membershipId,
                LocalDateTime.now()
        );

        log.info("Merchant {} Store {} cập nhật giá override cho sản phẩm {} thành {}",
                merchantId, saved.getStoreId(), saved.getMerchantProductId(), saved.getBaseSalePrice());

        return mapStoreToResponse(saved);
    }

    @Transactional(readOnly = true)
    public StoreBasePriceResponse getStoreBasePrice(String storeId, String merchantProductId) {
        return getStoreBasePrice(storeId, merchantProductId, null, null, null);
    }

    @Transactional(readOnly = true)
    public StoreBasePriceResponse getStoreBasePrice(String storeId, String merchantProductId,
            String merchantFilter, String contextType, String contextId) {
        PricingWorkingContext context = context(contextType, contextId);
        String merchantId = resolveReadMerchant(context, merchantFilter);
        if (merchantId == null || (context.isStore() && !context.storeId().equals(storeId))) {
            throw new BusinessException(
                    "Không tìm thấy Điểm Kinh Doanh trong ngữ cảnh này.",
                    HttpStatus.NOT_FOUND, "PRICE_STORE_NOT_FOUND");
        }
        requireStoreInMerchant(merchantId, storeId);
        if (!context.isGroup()) {
            pricingAccess.requireAny(java.util.List.of("PRICING_READ", "PRICING_MANAGE", "PRICE_CATALOG"), "PRICE", null, merchantId, storeId);
        }
        var rows = storeBasePriceRepository.findByMerchantIdAndStoreIdAndMerchantProductIdIn(
                merchantId, storeId, java.util.List.of(merchantProductId));
        StoreProductBasePrice entity = pickBaseUnitRow(merchantId, merchantProductId, rows,
                StoreProductBasePrice::getUnitCode);
        if (entity == null) {
            throw new BusinessException("Chưa cấu hình giá ghi đè tại Điểm Kinh Doanh cho sản phẩm: " + merchantProductId, HttpStatus.NOT_FOUND, "PRICE_NOT_CONFIGURED");
        }
        return mapStoreToResponse(entity);
    }

    @Transactional(readOnly = true)
    public Page<StoreBasePriceResponse> getStoreBasePrices(String storeId, String status, Pageable pageable) {
        return getStoreBasePrices(storeId, status, pageable, null, null, null);
    }

    @Transactional(readOnly = true)
    public Page<StoreBasePriceResponse> getStoreBasePrices(String storeId, String status, Pageable pageable,
            String merchantFilter, String contextType, String contextId) {
        PricingWorkingContext context = context(contextType, contextId);
        String merchantId = resolveReadMerchant(context, merchantFilter);
        if (merchantId == null || (context.isStore() && !context.storeId().equals(storeId))) {
            throw new BusinessException(
                    "Không tìm thấy Điểm Kinh Doanh trong ngữ cảnh này.",
                    HttpStatus.NOT_FOUND, "PRICE_STORE_NOT_FOUND");
        }
        requireStoreInMerchant(merchantId, storeId);
        if (!context.isGroup()) {
            pricingAccess.requireAny(java.util.List.of("PRICING_READ", "PRICING_MANAGE", "PRICE_CATALOG"), "PRICE", null, merchantId, storeId);
        }
        Page<StoreProductBasePrice> page = status != null
                ? storeBasePriceRepository.findByMerchantIdAndStoreIdAndStatus(merchantId, storeId, status, pageable)
                : storeBasePriceRepository.findByMerchantIdAndStoreId(merchantId, storeId, pageable);
        return page.map(this::mapStoreToResponse);
    }

    @Transactional
    public void deleteStoreBasePrice(String storeId, String merchantProductId) {
        deleteStoreBasePrice(storeId, merchantProductId, null, null, null, null);
    }

    @Transactional
    public void deleteStoreBasePrice(String storeId, String merchantProductId,
            String unitCode, Long expectedVersion,
            String contextType, String contextId) {
        PricingWorkingContext context = context(contextType, contextId);
        context.requireWritable();
        String merchantId = context.merchantId();
        requireStoreInMerchant(merchantId, storeId);
        pricingAccess.requireAny(java.util.List.of("PRICING_MANAGE", "PRICE_MANAGEMENT"), "PRICE", null, merchantId, storeId);
        String membershipId = context.membershipId();

        StoreProductBasePrice entity;
        if (unitCode != null && !unitCode.isBlank()) {
            String unit = PricingUnitResolver.normalize(unitCode);
            advisoryLock(merchantId, storeId, merchantProductId, unit);
            entity = storeBasePriceRepository
                    .findByMerchantIdAndStoreIdAndProductIdAndUnitCode(
                            merchantId, storeId, merchantProductId, unit)
                    .orElse(null);
        } else {
            var rows = storeBasePriceRepository.findByMerchantIdAndStoreIdAndMerchantProductIdIn(
                    merchantId, storeId, java.util.List.of(merchantProductId));
            entity = pickBaseUnitRow(merchantId, merchantProductId, rows,
                    StoreProductBasePrice::getUnitCode);
            if (entity != null) {
                advisoryLock(merchantId, storeId, merchantProductId, entity.getUnitCode());
            }
        }
        if (entity == null) {
            throw new BusinessException("Không tìm thấy giá ghi đè của Điểm Kinh Doanh để xóa.",
                    HttpStatus.NOT_FOUND, "PRICE_NOT_FOUND");
        }
        // WorkingContext (contextId) bắt buộc expectedVersion như các
        // đường ghi khác; legacy không context vẫn kiểm khi có gửi.
        if (expectedVersion != null || contextId != null) {
            PricingWriteSupport.requireExpectedVersion(expectedVersion,
                    entity.getVersion(), "Giá gốc Điểm Kinh Doanh");
        }

        storeBasePriceRepository.delete(entity);
        audit(merchantId, storeId, merchantProductId, entity.getUnitCode(), "STORE_BASE",
                "DELETE", membershipId, entity.getBaseSalePrice(), null, entity.getCurrencyCode(),
                null, context);

        priceHistoryService.recordHistory(
                PriceScope.STORE_PRODUCT,
                null,
                merchantId,
                storeId,
                merchantProductId,
                entity.getId(),
                PriceChangeType.DEACTIVATED,
                entity.getBaseSalePrice(),
                null,
                mapStoreToResponse(entity),
                null,
                null,
                null,
                "Xóa bỏ giá ghi đè Store " + storeId + " cho sản phẩm " + merchantProductId,
                membershipId,
                LocalDateTime.now()
        );

        log.info("Merchant {} đã xóa giá override tại store {} cho sản phẩm {}",
                merchantId, storeId, merchantProductId);
    }

    // =========================================================================
    // MAPPER HELPERS
    // =========================================================================

    private SystemBasePriceResponse mapSystemToResponse(SystemProductBasePrice entity) {
        return SystemBasePriceResponse.builder()
                .id(entity.getId())
                .productId(entity.getProductId())
                .baseSalePrice(entity.getBaseSalePrice())
                .currencyCode(entity.getCurrencyCode())
                .status(entity.getStatus())
                .updatedBySystemUserId(entity.getUpdatedBySystemUserId())
                .updatedAt(entity.getUpdatedAt())
                .version(entity.getVersion())
                .build();
    }

    private MerchantBasePriceResponse mapMerchantToResponse(MerchantProductBasePrice entity) {
        return MerchantBasePriceResponse.builder()
                .id(entity.getId())
                .merchantId(entity.getMerchantId())
                .merchantProductId(entity.getMerchantProductId())
                .productId(entity.getProductId())
                .unitCode(entity.getUnitCode())
                .baseSalePrice(entity.getBaseSalePrice())
                .currencyCode(entity.getCurrencyCode())
                .pricingMode(entity.getPricingMode())
                .costPricingMethod(entity.getCostPricingMethod())
                .costPricingValue(entity.getCostPricingValue())
                .roundingIncrement(entity.getRoundingIncrement())
                .status(entity.getStatus())
                .updatedByMembershipId(entity.getUpdatedByMembershipId())
                .updatedAt(entity.getUpdatedAt())
                .version(entity.getVersion())
                .build();
    }

    private StoreBasePriceResponse mapStoreToResponse(StoreProductBasePrice entity) {
        return StoreBasePriceResponse.builder()
                .id(entity.getId())
                .merchantId(entity.getMerchantId())
                .storeId(entity.getStoreId())
                .merchantProductId(entity.getMerchantProductId())
                .productId(entity.getProductId())
                .unitCode(entity.getUnitCode())
                .baseSalePrice(entity.getBaseSalePrice())
                .currencyCode(entity.getCurrencyCode())
                .status(entity.getStatus())
                .updatedByMembershipId(entity.getUpdatedByMembershipId())
                .updatedAt(entity.getUpdatedAt())
                .version(entity.getVersion())
                .build();
    }

    /** Dòng đơn vị cơ sở trong các dòng đa đơn vị của một sản phẩm. */
    private <T> T pickBaseUnitRow(String merchantId, String productId,
                                  java.util.List<T> rows,
                                  java.util.function.Function<T, String> unitOf) {
        if (rows == null || rows.isEmpty()) {
            return null;
        }
        if (rows.size() == 1) {
            return rows.get(0);
        }
        String base = pricingUnitResolver == null ? null
                : pricingUnitResolver.baseUnitsOf(merchantId, java.util.List.of(productId))
                        .get(productId);
        if (base != null) {
            for (T row : rows) {
                if (base.equals(unitOf.apply(row))) {
                    return row;
                }
            }
        }
        for (T row : rows) {
            if (unitOf.apply(row) == null) {
                return row;
            }
        }
        return null;
    }

    private void validateStoreAccess(String merchantId, String membershipId, String storeId) {
        if (storeId == null || storeId.isBlank()) {
            throw new BusinessException("Mã định danh Store không được để trống", HttpStatus.BAD_REQUEST);
        }
        if (!merchantQueryApi.isStoreActive(merchantId, storeId)) {
            throw new BusinessException("Store '" + storeId + "' không tồn tại hoặc không thuộc Merchant của bạn", HttpStatus.FORBIDDEN);
        }
        if (!SecurityUtils.isMerchantOwner() && !SecurityUtils.isGroupOwner() && !SecurityUtils.isSystemAdmin()) {
            if (!merchantQueryApi.isStoreAssignedAndActive(membershipId, storeId)) {
                throw new BusinessException("Bạn không có quyền quản trị giá tại Store '" + storeId + "'", HttpStatus.FORBIDDEN);
            }
        }
    }

    /** Giá mẫu hệ thống giữ > 0 (ngoài phạm vi Đợt 4 tenant). */
    private static void requirePositivePrice(BigDecimal price) {
        if (price == null || price.signum() <= 0) {
            throw new BusinessException("PRICE_INVALID: Giá bán mặc định phải lớn hơn 0", HttpStatus.BAD_REQUEST);
        }
    }

    /** Đợt 4 quyết định Owner 6: giá tenant 0 hợp lệ, âm bị chặn 400. */
    private static void requireNonNegativePrice(BigDecimal price) {
        if (price == null || price.signum() < 0) {
            throw new BusinessException("PRICE_INVALID: Giá bán không được âm (giá 0 hợp lệ)", HttpStatus.BAD_REQUEST);
        }
    }
}
