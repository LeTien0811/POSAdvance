package com.posadvance.platform.price.internal.service;

import com.posadvance.platform.authorization.api.AuthorizationApi;
import com.posadvance.platform.catalog.api.CatalogPermissions;
import com.posadvance.platform.category.api.CategoryQueryApi;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.security.SecurityUtils;
import com.posadvance.platform.merchant.api.dto.MembershipQueryDto;
import com.posadvance.platform.merchant.api.dto.StoreQueryDto;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;
import com.posadvance.platform.price.api.dto.management.*;
import com.posadvance.platform.price.internal.entity.MerchantProductBasePrice;
import com.posadvance.platform.price.internal.entity.ProductPriceHistory;
import com.posadvance.platform.price.internal.entity.StoreProductBasePrice;
import com.posadvance.platform.price.internal.enums.PriceChangeType;
import com.posadvance.platform.price.internal.enums.PriceScope;
import com.posadvance.platform.price.internal.enums.PricingMode;
import com.posadvance.platform.price.internal.repository.MerchantProductBasePriceRepository;
import com.posadvance.platform.price.internal.repository.ProductPriceHistoryRepository;
import com.posadvance.platform.price.internal.repository.StoreProductBasePriceRepository;
import com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi;
import com.posadvance.platform.price.api.PricingQueryApi;
import com.posadvance.platform.price.internal.entity.ScheduledProductPricing;
import com.posadvance.platform.price.internal.repository.PricingChangeAuditRepository;
import com.posadvance.platform.price.internal.repository.ScheduledProductPricingRepository;
import com.posadvance.platform.product.api.MerchantProductQueryApi;
import com.posadvance.platform.product.api.ProductCatalogQueryApi;
import com.posadvance.platform.catalog.api.dto.ProductSummaryDto;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Service quản lý tổng hợp giá bán đa khách thuê (Multi-Tenant Pricing Management).
 * Hỗ trợ Composite Read (Merchant/Store Views), Multi-Store Matrix, Bulk Preview & Commit, và Price History.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PricingManagementService {

    private final MerchantProductQueryApi merchantProductQueryApi;
    private final MerchantQueryApi merchantQueryApi;
    private final CategoryQueryApi categoryQueryApi;
    private final MerchantProductBasePriceRepository merchantProductBasePriceRepository;
    private final StoreProductBasePriceRepository storeProductBasePriceRepository;
    private final ProductPriceHistoryRepository productPriceHistoryRepository;
    private final PriceHistoryService priceHistoryService;
    private final AuthorizationApi authorizationApi;
    private final CurrentActorContextProvider actors;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.posadvance.platform.product.api.UnitOfMeasureApi unitOfMeasureApi;

    // Đợt 4 Commit 1: audit bulk + phân giải đơn vị cơ sở khi ghi.
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private PricingUnitResolver pricingUnitResolver;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private PricingAuditWriter pricingAuditWriter;

    // Đợt 4 Commit 2b: WorkingContext/bảng giá theo cặp/bulk items.
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private OrganizationBranchApi organizationBranches;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private ProductCatalogQueryApi productCatalogQueryApi;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private PricingQueryApi pricingQueryApi;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private ScheduledProductPricingRepository scheduledPricingRepository;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private PricingChangeAuditRepository pricingChangeAuditRepository;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private PricingWriteSupport pricingWriteSupport;

    private PricingWorkingContext context(String contextType, String contextId) {
        var actor = actors != null ? actors.current()
                : SecurityUtils.requireCurrentActor();
        return PricingWorkingContext.resolve(actor, contextType, contextId,
                organizationBranches);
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

    private void requireStoreInMerchant(String merchantId, String storeId) {
        if (storeId == null || storeId.isBlank()
                || !merchantQueryApi.isStoreActive(merchantId, storeId)) {
            throw new BusinessException(
                    "Không tìm thấy Điểm Kinh Doanh thuộc Chuỗi Kinh Doanh này.",
                    HttpStatus.NOT_FOUND, "PRICE_STORE_NOT_FOUND");
        }
    }

    /**
     * Chọn dòng đơn vị cơ sở khi một sản phẩm có nhiều dòng giá đa đơn
     * vị (sau hấp thụ V5_145): màn hình/bulk hiện hữu làm việc với giá
     * cơ sở, không lấy bừa dòng đơn vị phụ. Không biết đơn vị cơ sở
     * thì ưu tiên dòng legacy unit_code NULL, sau đó dòng đầu tiên.
     */
    private static <T> T preferBaseUnit(T current, T candidate, String baseUnit,
                                        java.util.function.Function<T, String> unitOf) {
        if (baseUnit != null) {
            if (baseUnit.equals(unitOf.apply(candidate))) {
                return candidate;
            }
            if (baseUnit.equals(unitOf.apply(current))) {
                return current;
            }
        }
        if (unitOf.apply(current) == null) {
            return current;
        }
        return unitOf.apply(candidate) == null ? candidate : current;
    }

    private static Map<String, String> baseUnitsOf(
            java.util.Collection<ProductSummaryDto> products) {
        Map<String, String> result = new HashMap<>();
        for (ProductSummaryDto product : products) {
            String base = PricingUnitResolver.normalize(product.unitCode());
            if (base != null) {
                result.put(product.productId(), base);
            }
        }
        return result;
    }

    /**
     * Lấy tên Category qua public API của Category module, chỉ cho các Category
     * thuộc phạm vi Merchant hiện tại hoặc Category hệ thống dùng chung.
     *
     * <p>Category ID lấy từ danh sách Product đã lọc theo Merchant, nhưng vẫn
     * kiểm tra quyền truy cập từng ID trước khi đọc tên để không lộ metadata của
     * tenant khác nếu dữ liệu liên kết bị lệch. Category không thuộc phạm vi
     * bị bỏ qua (tên rỗng ở dòng giá) thay vì làm hỏng toàn bộ trang kết quả.
     * Không truy cập entity/repository internal của Category module.
     */
    private Map<String, String> scopedCategoryNames(String merchantId, Collection<String> categoryIds) {
        if (categoryIds == null || categoryIds.isEmpty()) {
            return Collections.emptyMap();
        }
        Set<String> accessibleCategoryIds = new LinkedHashSet<>();
        for (String categoryId : categoryIds) {
            if (categoryId == null || categoryId.isBlank()) {
                continue;
            }
            try {
                categoryQueryApi.validateCategoryAccess(categoryId, merchantId);
                accessibleCategoryIds.add(categoryId);
            } catch (BusinessException inaccessibleCategory) {
                // Bỏ qua Category ngoài phạm vi/không tồn tại: không lộ existence
                // của tenant khác và không chặn các dòng giá hợp lệ còn lại.
            }
        }
        if (accessibleCategoryIds.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<String, String> categoryNames = categoryQueryApi.getCategoryNames(accessibleCategoryIds);
        return categoryNames == null ? Collections.emptyMap() : categoryNames;
    }

    // =========================================================================
    // 1. COMPOSITE PRICING READ API (Merchant & Store Views)
    // =========================================================================

    @Transactional(readOnly = true)
    public Page<PricingRowDto> getPrices(
            PricingView view,
            String storeId,
            String scope,
            String categoryId,
            String status,
            String keyword,
            Pageable pageable) {

        String merchantId = SecurityUtils.getCurrentMerchantId();
        String membershipId = SecurityUtils.getCurrentMembershipId();

        if (view == PricingView.STORE) {
            if (storeId == null || storeId.isBlank()) {
                throw new BusinessException("storeId là bắt buộc khi xem bảng giá theo Cửa hàng", HttpStatus.BAD_REQUEST);
            }
            validateStoreAccess(merchantId, membershipId, storeId);
        }

        Page<ProductSummaryDto> pagedProducts = merchantProductQueryApi.searchProductsForPricing(
                merchantId, storeId, scope, categoryId, status, keyword, pageable);

        if (pagedProducts.isEmpty()) {
            return Page.empty(pageable);
        }

        List<String> productIds = pagedProducts.getContent().stream()
                .map(ProductSummaryDto::productId)
                .toList();

        // 1. Batch Categories
        Set<String> categoryIds = pagedProducts.getContent().stream()
                .map(ProductSummaryDto::categoryId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<String, String> categoryNames = scopedCategoryNames(merchantId, categoryIds);

        // 2. Batch Merchant Base Prices (dòng đơn vị cơ sở)
        Map<String, String> baseUnits = baseUnitsOf(pagedProducts.getContent());
        Map<String, MerchantProductBasePrice> merchantPriceMap = merchantProductBasePriceRepository
                .findByMerchantIdAndMerchantProductIdIn(merchantId, productIds).stream()
                .collect(Collectors.toMap(MerchantProductBasePrice::getMerchantProductId, Function.identity(),
                        (a, b) -> preferBaseUnit(a, b, baseUnits.get(a.getMerchantProductId()),
                                MerchantProductBasePrice::getUnitCode)));

        // 3. Batch Store Override Prices
        Map<String, StoreProductBasePrice> storePriceMap = (view == PricingView.STORE)
                ? storeProductBasePriceRepository.findByMerchantIdAndStoreIdAndMerchantProductIdInAndStatus(merchantId, storeId, productIds, "ACTIVE").stream()
                        .collect(Collectors.toMap(StoreProductBasePrice::getMerchantProductId, Function.identity(),
                                (a, b) -> preferBaseUnit(a, b, baseUnits.get(a.getMerchantProductId()),
                                        StoreProductBasePrice::getUnitCode)))
                : Collections.emptyMap();

        // Nạp batch danh sách đơn vị bán + giá tường minh theo từng quy cách (CP-02).
        Map<String, List<com.posadvance.platform.product.api.UnitOfMeasureApi.SellingUnitOptionDto>> sellingUnitsMap = Collections.emptyMap();
        if (unitOfMeasureApi != null && !productIds.isEmpty()) {
            Map<String, com.posadvance.platform.product.api.UnitOfMeasureApi.BaseUnitPriceInput> baseInputs = new HashMap<>();
            for (ProductSummaryDto p : pagedProducts.getContent()) {
                MerchantProductBasePrice mp = merchantPriceMap.get(p.productId());
                StoreProductBasePrice sp = storePriceMap.get(p.productId());
                boolean mismatch = view == PricingView.STORE && p.storeId() != null && !p.storeId().equals(storeId);
                BigDecimal eff = mismatch ? null
                        : (view == PricingView.STORE ? (sp != null ? sp.getBaseSalePrice() : (mp != null ? mp.getBaseSalePrice() : null))
                                : (mp != null ? mp.getBaseSalePrice() : null));
                baseInputs.put(p.productId(), new com.posadvance.platform.product.api.UnitOfMeasureApi.BaseUnitPriceInput(
                        p.unitCode(), eff, "VND"));
            }
            sellingUnitsMap = unitOfMeasureApi.listSellingUnitOptionsBatch(
                    merchantId, view == PricingView.STORE ? storeId : null, baseInputs);
        }
        final var resolvedSellingUnitsMap = sellingUnitsMap;

        return pagedProducts.map(p -> {
            String catName = p.categoryId() != null ? categoryNames.getOrDefault(p.categoryId(), "") : "";
            MerchantProductBasePrice mPrice = merchantPriceMap.get(p.productId());
            StoreProductBasePrice sPrice = storePriceMap.get(p.productId());

            BigDecimal mBasePrice = (mPrice != null) ? mPrice.getBaseSalePrice() : null;
            BigDecimal sBasePrice = (sPrice != null) ? sPrice.getBaseSalePrice() : null;

            BigDecimal effectivePrice;
            String priceSource;
            boolean hasOverride;
            String priceStatus;
            LocalDateTime priceUpdatedAt;

            String resolvedStoreId = p.storeId();

            if (view == PricingView.STORE) {
                boolean storeRestrictionMismatch = p.storeId() != null && !p.storeId().equals(storeId);
                if (storeRestrictionMismatch) {
                    // Fail-closed: sản phẩm bị giới hạn cho Store khác không được bán hoặc lấy giá tại Store hiện tại.
                    resolvedStoreId = p.storeId();
                    effectivePrice = null;
                    hasOverride = false;
                    priceSource = "STORE_SCOPE_MISMATCH";
                    priceStatus = null;
                    priceUpdatedAt = null;
                } else {
                    resolvedStoreId = storeId;
                    if (sPrice != null) {
                        effectivePrice = sBasePrice;
                        hasOverride = true;
                        priceSource = "STORE_OVERRIDE";
                        priceStatus = sPrice.getStatus();
                        priceUpdatedAt = sPrice.getUpdatedAt();
                    } else if (mPrice != null) {
                        effectivePrice = mBasePrice;
                        hasOverride = false;
                        priceSource = "MERCHANT_BASE";
                        priceStatus = mPrice.getStatus();
                        priceUpdatedAt = mPrice.getUpdatedAt();
                    } else {
                        effectivePrice = null;
                        hasOverride = false;
                        priceSource = "NONE";
                        priceStatus = null;
                        priceUpdatedAt = null;
                    }
                }
            } else {
                effectivePrice = mBasePrice;
                hasOverride = false;
                priceSource = (mBasePrice != null) ? "MERCHANT_BASE" : "NONE";
                priceStatus = (mPrice != null) ? mPrice.getStatus() : null;
                priceUpdatedAt = (mPrice != null) ? mPrice.getUpdatedAt() : null;
            }

            return new PricingRowDto(
                    p.productId(),
                    p.name(),
                    p.sku(),
                    p.unitCode(),
                    p.categoryId(),
                    catName,
                    resolvedStoreId,
                    p.isActive() ? "ACTIVE" : "INACTIVE",
                    mBasePrice,
                    sBasePrice,
                    effectivePrice,
                    "VND",
                    priceSource,
                    hasOverride,
                    priceStatus,
                    priceUpdatedAt,
                    p.storeId(),
                    p.productKind(),
                    p.trackInventory(),
                    p.vatClassification(),
                    resolvedSellingUnitsMap.getOrDefault(p.productId(), List.of())
            );
        });
    }

    // =========================================================================
    // 2. MULTI-STORE PRICE MATRIX (Max 10 Stores)
    // =========================================================================

    @Transactional(readOnly = true)
    public Page<PriceMatrixRowDto> getPriceMatrix(
            List<String> storeIds, String categoryId, String keyword, Pageable pageable) {
        return getPriceMatrix(storeIds, categoryId, keyword, pageable, null, null, null);
    }

    @Transactional(readOnly = true)
    public Page<PriceMatrixRowDto> getPriceMatrix(
            List<String> storeIds,
            String categoryId,
            String keyword,
            Pageable pageable,
            String merchantFilter, String contextType, String contextId) {

        PricingWorkingContext context = context(contextType, contextId);
        String merchantId = resolveReadMerchant(context, merchantFilter);
        if (merchantId == null) {
            return Page.empty(pageable);
        }
        if (storeIds == null || storeIds.isEmpty()) {
            throw new BusinessException("Danh sách Điểm Kinh Doanh không được để trống", HttpStatus.BAD_REQUEST);
        }
        if (storeIds.size() > 10) {
            throw new BusinessException("Chỉ được phép so sánh tối đa 10 Điểm Kinh Doanh trong ma trận giá", HttpStatus.BAD_REQUEST);
        }
        for (String sid : storeIds) {
            if (context.isStore() && !context.storeId().equals(sid)) {
                throw new BusinessException(
                        "Không tìm thấy Điểm Kinh Doanh trong ngữ cảnh này.",
                        HttpStatus.NOT_FOUND, "PRICE_STORE_NOT_FOUND");
            }
            requireStoreInMerchant(merchantId, sid);
        }

        Map<String, String> storeNames = new HashMap<>();
        for (String sid : storeIds) {
            merchantQueryApi.findStoreById(sid).ifPresent(s -> storeNames.put(s.storeId(), s.storeName()));
        }

        Page<ProductSummaryDto> pagedProducts = merchantProductQueryApi.searchProductsForPricing(
                merchantId, null, null, categoryId, null, keyword, pageable);

        if (pagedProducts.isEmpty()) {
            return Page.empty(pageable);
        }

        List<String> productIds = pagedProducts.getContent().stream()
                .map(ProductSummaryDto::productId)
                .toList();

        // 1. Batch Categories
        Set<String> categoryIds = pagedProducts.getContent().stream()
                .map(ProductSummaryDto::categoryId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<String, String> categoryNames = scopedCategoryNames(merchantId, categoryIds);

        // 2. Batch Merchant Prices (dòng đơn vị cơ sở)
        Map<String, String> baseUnits = baseUnitsOf(pagedProducts.getContent());
        Map<String, MerchantProductBasePrice> merchantPriceMap = merchantProductBasePriceRepository
                .findByMerchantIdAndMerchantProductIdIn(merchantId, productIds).stream()
                .collect(Collectors.toMap(MerchantProductBasePrice::getMerchantProductId, Function.identity(),
                        (a, b) -> preferBaseUnit(a, b, baseUnits.get(a.getMerchantProductId()),
                                MerchantProductBasePrice::getUnitCode)));

        // 3. Batch Store Override Prices across all requested stores
        List<StoreProductBasePrice> storePrices = storeProductBasePriceRepository
                .findByMerchantIdAndStoreIdInAndMerchantProductIdInAndStatus(merchantId, storeIds, productIds, "ACTIVE");

        Map<String, StoreProductBasePrice> storePriceKeyMap = storePrices.stream()
                .collect(Collectors.toMap(sp -> sp.getMerchantProductId() + "_" + sp.getStoreId(), Function.identity(),
                        (a, b) -> preferBaseUnit(a, b, baseUnits.get(a.getMerchantProductId()),
                                StoreProductBasePrice::getUnitCode)));

        return pagedProducts.map(p -> {
            String catName = p.categoryId() != null ? categoryNames.getOrDefault(p.categoryId(), "") : "";
            MerchantProductBasePrice mPrice = merchantPriceMap.get(p.productId());
            BigDecimal mBasePrice = (mPrice != null) ? mPrice.getBaseSalePrice() : null;

            Map<String, StorePriceCellDto> cellMap = new LinkedHashMap<>();
            for (String sid : storeIds) {
                String sName = storeNames.getOrDefault(sid, sid);
                // Sản phẩm bị giới hạn cho Điểm khác: không áp dụng tại Điểm này,
                // phân biệt với chưa cấu hình giá; status để null vì không phải
                // trạng thái ngưng hoạt động của sản phẩm hay Điểm Kinh Doanh.
                if (p.storeId() != null && !p.storeId().equals(sid)) {
                    cellMap.put(sid, new StorePriceCellDto(sid, sName, null, false, "NOT_APPLICABLE", null));
                    continue;
                }

                StoreProductBasePrice sp = storePriceKeyMap.get(p.productId() + "_" + sid);
                if (sp != null) {
                    cellMap.put(sid, new StorePriceCellDto(sid, sName, sp.getBaseSalePrice(), true, "STORE_OVERRIDE", sp.getStatus()));
                } else if (mBasePrice != null) {
                    cellMap.put(sid, new StorePriceCellDto(sid, sName, mBasePrice, false, "MERCHANT_BASE", "ACTIVE"));
                } else {
                    cellMap.put(sid, new StorePriceCellDto(sid, sName, null, false, "NOT_CONFIGURED", null));
                }
            }

            return new PriceMatrixRowDto(
                    p.productId(),
                    p.name(),
                    p.sku(),
                    p.unitCode(),
                    p.categoryId(),
                    catName,
                    p.storeId(),
                    mBasePrice,
                    cellMap
            );
        });
    }

    // =========================================================================
    // 3. BULK PRICE OPERATIONS (Preview & Commit with All-Or-Nothing semantics)
    // =========================================================================

    @Transactional(readOnly = true)
    public BulkPricePreviewResponse previewBulkAdjustment(BulkPriceAdjustmentRequest request) {
        return previewBulkAdjustment(request, null, null);
    }

    @Transactional(readOnly = true)
    public BulkPricePreviewResponse previewBulkAdjustment(BulkPriceAdjustmentRequest request,
            String contextType, String contextId) {
        if (request != null && request.items() != null && !request.items().isEmpty()) {
            return previewBulkItems(request, contextType, contextId);
        }
        PricingWorkingContext context = context(contextType, contextId);
        context.requireWritable();
        CurrentActorContext actor = requireBulkAuthority(request);
        return calculateBulkPreview(request, actor.merchantId());
    }

    private BulkPricePreviewResponse calculateBulkPreview(BulkPriceAdjustmentRequest request, String merchantId) {
        boolean isStoreScope = "STORE".equalsIgnoreCase(request.scope());
        Map<String, ProductSummaryDto> productMap = merchantProductQueryApi.getProductSummariesByIds(request.productIds());

        // Batch fetch existing prices (bulk hiện hữu chỉnh giá đơn vị cơ sở)
        Map<String, String> baseUnits = baseUnitsOf(productMap.values());
        Map<String, MerchantProductBasePrice> merchantPrices = merchantProductBasePriceRepository
                .findByMerchantIdAndMerchantProductIdIn(merchantId, request.productIds()).stream()
                .collect(Collectors.toMap(MerchantProductBasePrice::getMerchantProductId, Function.identity(),
                        (a, b) -> preferBaseUnit(a, b, baseUnits.get(a.getMerchantProductId()),
                                MerchantProductBasePrice::getUnitCode)));

        Map<String, StoreProductBasePrice> storePrices = isStoreScope
                ? storeProductBasePriceRepository.findByMerchantIdAndStoreIdAndMerchantProductIdInAndStatus(
                        merchantId, request.storeId(), request.productIds(), "ACTIVE").stream()
                        .collect(Collectors.toMap(StoreProductBasePrice::getMerchantProductId, Function.identity(),
                                (a, b) -> preferBaseUnit(a, b, baseUnits.get(a.getMerchantProductId()),
                                        StoreProductBasePrice::getUnitCode)))
                : Collections.emptyMap();

        List<BulkPriceItemPreviewDto> items = new ArrayList<>();
        int validCount = 0;
        int invalidCount = 0;

        for (String pid : request.productIds()) {
            ProductSummaryDto prod = productMap.get(pid);
            if (prod == null || !merchantId.equals(prod.merchantId()) || !pid.equals(prod.productId())) {
                items.add(new BulkPriceItemPreviewDto(pid, "Không tìm thấy", "", null, null, null, null, false, "Sản phẩm không tồn tại"));
                invalidCount++;
                continue;
            }

            // Scope invariant check
            if (prod.storeId() != null) {
                if (!isStoreScope || !prod.storeId().equals(request.storeId())) {
                    items.add(new BulkPriceItemPreviewDto(pid, prod.name(), prod.sku(), null, null, null, null, false,
                            "Sản phẩm thuộc riêng Store " + prod.storeId() + ", không thể cấu hình ở phạm vi này"));
                    invalidCount++;
                    continue;
                }
            }

            // Resolve current price
            BigDecimal currentPrice = null;
            if (isStoreScope) {
                StoreProductBasePrice sp = storePrices.get(pid);
                if (sp != null) {
                    currentPrice = sp.getBaseSalePrice();
                } else {
                    MerchantProductBasePrice mp = merchantPrices.get(pid);
                    if (mp != null) currentPrice = mp.getBaseSalePrice();
                }
            } else {
                MerchantProductBasePrice mp = merchantPrices.get(pid);
                if (mp != null) currentPrice = mp.getBaseSalePrice();
            }

            if (currentPrice == null && request.adjustmentType() != BulkAdjustmentType.SET_FIXED_PRICE) {
                items.add(new BulkPriceItemPreviewDto(pid, prod.name(), prod.sku(), null, null, null, null, false,
                        "Sản phẩm chưa có giá gốc, chỉ có thể dùng thiết lập giá cố định (SET_FIXED_PRICE)"));
                invalidCount++;
                continue;
            }

            BigDecimal newPrice = calculateNewPrice(currentPrice, request.adjustmentType(), request.adjustmentValue(), request.roundingMode());

            if (newPrice == null || newPrice.signum() < 0) {
                items.add(new BulkPriceItemPreviewDto(pid, prod.name(), prod.sku(), currentPrice, newPrice, null, null, false,
                        "Giá mới tính toán (" + newPrice + ") không được âm (giá 0 hợp lệ)"));
                invalidCount++;
                continue;
            }

            BigDecimal diffAmount = (currentPrice != null) ? newPrice.subtract(currentPrice) : BigDecimal.ZERO;
            BigDecimal diffPercent = (currentPrice != null && currentPrice.compareTo(BigDecimal.ZERO) > 0)
                    ? diffAmount.divide(currentPrice, 4, RoundingMode.HALF_UP).multiply(BigDecimal.valueOf(100)).setScale(2, RoundingMode.HALF_UP)
                    : BigDecimal.ZERO;

            items.add(new BulkPriceItemPreviewDto(pid, prod.name(), prod.sku(), currentPrice, newPrice, diffAmount, diffPercent, true, null));
            validCount++;
        }

        return new BulkPricePreviewResponse(items.size(), validCount, invalidCount, items);
    }

    @Transactional(rollbackFor = Exception.class)
    public BulkPriceCommitResponse commitBulkAdjustment(BulkPriceAdjustmentRequest request) {
        return commitBulkAdjustment(request, null, null);
    }

    @Transactional(rollbackFor = Exception.class)
    public BulkPriceCommitResponse commitBulkAdjustment(BulkPriceAdjustmentRequest request,
            String contextType, String contextId) {
        if (request != null && request.items() != null && !request.items().isEmpty()) {
            return commitBulkItems(request, contextType, contextId);
        }
        PricingWorkingContext bulkContext = context(contextType, contextId);
        bulkContext.requireWritable();
        CurrentActorContext actor = requireBulkAuthority(request);
        String merchantId = actor.merchantId();
        String membershipId = actor.membershipId();
        BulkPricePreviewResponse preview = calculateBulkPreview(request, merchantId);
        if (preview.invalidCount() > 0) {
            throw new BusinessException("Thao tác hàng loạt thất bại: Có " + preview.invalidCount() + " sản phẩm không hợp lệ", HttpStatus.BAD_REQUEST);
        }

        // Retain the post-preview authority check, now fail-closed and bound to the same actor/target.
        if (!actor.equals(requireBulkAuthority(request))) {
            throw bulkAccessDenied();
        }

        boolean isStoreScope = "STORE".equalsIgnoreCase(request.scope());
        Map<String, ProductSummaryDto> productMap =
                merchantProductQueryApi.getProductSummariesByIds(request.productIds());

        // Commit 2b: khóa Product FOR SHARE (resolveUnitCode xác
        // minh từng cặp) trước advisory lock Pricing, thứ tự tăng
        // dần productId như bulk items (một scope Điểm/Chuỗi).
        if (pricingWriteSupport != null) {
            List<PricingWriteSupport.BulkKey> lockKeys = new ArrayList<>();
            for (String pid : request.productIds().stream().sorted().toList()) {
                ProductSummaryDto summary = productMap.get(pid);
                String unit = pricingUnitResolver != null
                        ? pricingUnitResolver.resolveUnitCode(merchantId, pid, null,
                                summary != null ? summary.unitCode() : null)
                        : PricingUnitResolver.normalize(
                                summary != null ? summary.unitCode() : null);
                if (unit != null) {
                    lockKeys.add(new PricingWriteSupport.BulkKey(
                            isStoreScope ? request.storeId() : null, pid, unit));
                }
            }
            lockKeys.sort(PricingWriteSupport.BULK_ORDER);
            pricingWriteSupport.advisoryLockAll(merchantId, lockKeys);
        }

        for (BulkPriceItemPreviewDto item : preview.items().stream()
                .sorted(java.util.Comparator.comparing(BulkPriceItemPreviewDto::productId)).toList()) {
            ProductSummaryDto summary = productMap.get(item.productId());
            String unitCode = pricingUnitResolver != null
                    ? pricingUnitResolver.resolveUnitCode(merchantId, item.productId(), null,
                            summary != null ? summary.unitCode() : null)
                    : PricingUnitResolver.normalize(summary != null ? summary.unitCode() : null);
            if (unitCode == null) {
                throw new BusinessException(
                        "PRICE_BASE_UNIT_UNRESOLVED: Không xác định được đơn vị cơ sở của sản phẩm "
                                + item.productId(), HttpStatus.BAD_REQUEST);
            }
            if (isStoreScope) {
                Optional<StoreProductBasePrice> existing = storeProductBasePriceRepository
                        .findByMerchantIdAndStoreIdAndProductIdAndUnitCode(
                                merchantId, request.storeId(), item.productId(), unitCode);
                StoreProductBasePrice priceEntity;
                if (existing.isPresent()) {
                    priceEntity = existing.get();
                    priceEntity.setProductId(item.productId());
                    priceEntity.setUnitCode(unitCode);
                    priceEntity.setBaseSalePrice(item.newPrice());
                    priceEntity.setStatus("ACTIVE");
                    priceEntity.setUpdatedByMembershipId(membershipId);
                } else {
                    priceEntity = StoreProductBasePrice.builder()
                            .merchantId(merchantId)
                            .storeId(request.storeId())
                            .merchantProductId(item.productId())
                            .productId(item.productId())
                            .unitCode(unitCode)
                            .baseSalePrice(item.newPrice())
                            .currencyCode("VND")
                            .status("ACTIVE")
                            .updatedByMembershipId(membershipId)
                            .build();
                }
                storeProductBasePriceRepository.save(priceEntity);
                if (pricingAuditWriter != null) {
                    pricingAuditWriter.record(merchantId, request.storeId(), item.productId(),
                            unitCode, "STORE_BASE", "BULK", membershipId, item.currentPrice(),
                            item.newPrice(), "VND", (LocalDateTime) null, null, request.reason());
                }

                // Audit Trail
                priceHistoryService.recordHistory(
                        PriceScope.STORE_PRODUCT,
                        null,
                        merchantId,
                        request.storeId(),
                        item.productId(),
                        priceEntity.getId(),
                        PriceChangeType.BULK_UPDATE,
                        item.currentPrice(),
                        item.newPrice(),
                        null,
                        null,
                        null,
                        null,
                        request.reason() != null && !request.reason().isBlank() ? request.reason() : "Cập nhật giá hàng loạt tại Store " + request.storeId(),
                        membershipId,
                        LocalDateTime.now()
                );
            } else {
                Optional<MerchantProductBasePrice> existing = merchantProductBasePriceRepository
                        .findByMerchantIdAndProductIdAndUnitCode(merchantId, item.productId(), unitCode);
                MerchantProductBasePrice priceEntity;
                if (existing.isPresent()) {
                    priceEntity = existing.get();
                    priceEntity.setProductId(item.productId());
                    priceEntity.setUnitCode(unitCode);
                    priceEntity.setBaseSalePrice(item.newPrice());
                    priceEntity.setStatus("ACTIVE");
                    priceEntity.setUpdatedByMembershipId(membershipId);
                } else {
                    priceEntity = MerchantProductBasePrice.builder()
                            .merchantId(merchantId)
                            .merchantProductId(item.productId())
                            .productId(item.productId())
                            .unitCode(unitCode)
                            .baseSalePrice(item.newPrice())
                            .currencyCode("VND")
                            .pricingMode(PricingMode.MANUAL)
                            .status("ACTIVE")
                            .updatedByMembershipId(membershipId)
                            .build();
                }
                merchantProductBasePriceRepository.save(priceEntity);
                if (pricingAuditWriter != null) {
                    pricingAuditWriter.record(merchantId, null, item.productId(),
                            unitCode, "MERCHANT_BASE", "BULK", membershipId, item.currentPrice(),
                            item.newPrice(), "VND", (LocalDateTime) null, null, request.reason());
                }

                // Audit Trail
                priceHistoryService.recordHistory(
                        PriceScope.MERCHANT_PRODUCT,
                        null,
                        merchantId,
                        null,
                        item.productId(),
                        priceEntity.getId(),
                        PriceChangeType.BULK_UPDATE,
                        item.currentPrice(),
                        item.newPrice(),
                        null,
                        null,
                        null,
                        null,
                        request.reason() != null && !request.reason().isBlank() ? request.reason() : "Cập nhật giá hàng loạt Merchant",
                        membershipId,
                        LocalDateTime.now()
                );
            }
        }

        log.info("Merchant {} thực hiện cập nhật giá hàng loạt {} sản phẩm thành công, scope={}",
                merchantId, preview.items().size(), request.scope());

        return new BulkPriceCommitResponse(
                preview.items().size(),
                LocalDateTime.now(),
                "SUCCESS",
                "Đã cập nhật thành công " + preview.items().size() + " giá sản phẩm."
        );
    }

    private CurrentActorContext requireBulkAuthority(BulkPriceAdjustmentRequest request) {
        if (request == null || !("MERCHANT".equalsIgnoreCase(request.scope()) || "STORE".equalsIgnoreCase(request.scope()))
                || request.productIds() == null || request.productIds().isEmpty()
                || request.productIds().stream().anyMatch(id -> id == null || id.isBlank())
                || new java.util.HashSet<>(request.productIds()).size() != request.productIds().size()
                || request.productIds().size() > 100
                || request.adjustmentType() == null || request.adjustmentValue() == null
                || request.adjustmentValue().signum() < 0
                || (request.adjustmentValue().signum() == 0
                        && request.adjustmentType() != BulkAdjustmentType.SET_FIXED_PRICE)) {
            throw new BusinessException("Yêu cầu cập nhật giá hàng loạt không hợp lệ", HttpStatus.BAD_REQUEST);
        }
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()
                || authentication instanceof AnonymousAuthenticationToken) {
            throw bulkAccessDenied();
        }
        try {
            CurrentActorContext actor = actors.current();
            if (actor == null || blank(actor.keycloakUserId()) || blank(actor.membershipId())
                    || blank(actor.merchantId()) || blank(actor.membershipType()) || authorizationApi == null) {
                throw bulkAccessDenied();
            }
            boolean storeScope = "STORE".equalsIgnoreCase(request.scope());
            String storeId = storeScope ? request.storeId() : null;
            if (storeScope) {
                if (blank(storeId) || !merchantQueryApi.isStoreActive(actor.merchantId(), storeId)) {
                    throw bulkAccessDenied();
                }
                var access = authorizationApi.checkStoreAccess(actor.keycloakUserId(), storeId);
                if (access == null || !access.allowed()) throw bulkAccessDenied();
            }
            String permission = CatalogPermissions.BULK_PRICE_MANAGEMENT;
            var decision = authorizationApi.authorize(permission, "PRICE", null, actor.merchantId(), storeId);
            if (decision == null || !decision.allowed()
                    || !actor.merchantId().equals(decision.merchantId())
                    || !actor.membershipId().equals(decision.membershipId())
                    || !actor.membershipType().equals(decision.membershipType())) {
                throw bulkAccessDenied();
            }
            return actor;
        } catch (RuntimeException ex) {
            throw bulkAccessDenied();
        }
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }

    private static BusinessException bulkAccessDenied() {
        return new BusinessException("Không có quyền cập nhật giá trong phạm vi này", HttpStatus.FORBIDDEN);
    }

    // =========================================================================
    // 4. PRICE HISTORY READ API (Hydrated with Product & Store context)
    // =========================================================================

    @Transactional(readOnly = true)
    public Page<PriceHistoryDetailDto> getPriceHistory(
            String productId, String storeId, PriceScope priceScope,
            PriceChangeType changeType, LocalDateTime fromDate,
            LocalDateTime toDate, Pageable pageable) {
        return getPriceHistory(productId, storeId, priceScope, changeType,
                fromDate, toDate, pageable, null, null, null);
    }

    @Transactional(readOnly = true)
    public Page<PriceHistoryDetailDto> getPriceHistory(
            String productId,
            String storeId,
            PriceScope priceScope,
            PriceChangeType changeType,
            LocalDateTime fromDate,
            LocalDateTime toDate,
            Pageable pageable,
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
        if (effectiveStoreId != null && !effectiveStoreId.isBlank()) {
            requireStoreInMerchant(merchantId, effectiveStoreId);
        }
        storeId = effectiveStoreId;

        Page<ProductPriceHistory> historyPage = productPriceHistoryRepository.searchHistory(
                merchantId, storeId, productId, null, priceScope, changeType, fromDate, toDate, pageable);

        if (historyPage.isEmpty()) {
            return Page.empty(pageable);
        }

        // 1. Batch Product Summaries
        Set<String> productIds = historyPage.getContent().stream()
                .map(h -> h.getMerchantProductId() != null ? h.getMerchantProductId() : h.getProductId())
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());

        Map<String, ProductSummaryDto> productMap = productIds.isEmpty() ? Collections.emptyMap() :
                merchantProductQueryApi.getProductSummariesByIds(productIds);

        // 2. Batch Store Names (Zero N+1)
        Set<String> storeIds = historyPage.getContent().stream()
                .map(ProductPriceHistory::getStoreId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());

        Map<String, StoreQueryDto> storeMap = storeIds.isEmpty() ? Collections.emptyMap() :
                merchantQueryApi.findStoresByIds(storeIds);

        // 3. Batch Membership Names (Zero N+1)
        Set<String> membershipIds = historyPage.getContent().stream()
                .map(ProductPriceHistory::getChangedByMembershipId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());

        Map<String, MembershipQueryDto> membershipMap = membershipIds.isEmpty() ? Collections.emptyMap() :
                merchantQueryApi.findMembershipsByIds(membershipIds);

        return historyPage.map(h -> {
            String pid = h.getMerchantProductId() != null ? h.getMerchantProductId() : h.getProductId();
            ProductSummaryDto prod = pid != null ? productMap.get(pid) : null;
            String prodName = prod != null ? prod.name() : (pid != null ? "SP: " + pid : "-");
            String sku = prod != null ? prod.sku() : "-";

            String storeName = h.getStoreId() != null
                    ? (storeMap.containsKey(h.getStoreId()) ? storeMap.get(h.getStoreId()).storeName() : h.getStoreId())
                    : "Toàn chuỗi (Merchant)";
            String changerName = h.getChangedByMembershipId() != null
                    ? (membershipMap.containsKey(h.getChangedByMembershipId()) ? membershipMap.get(h.getChangedByMembershipId()).membershipType() : h.getChangedByMembershipId())
                    : "Hệ thống";

            BigDecimal oldPrice = h.getOldPrice();
            BigDecimal newPrice = h.getNewPrice();
            BigDecimal diff = (newPrice != null && oldPrice != null) ? newPrice.subtract(oldPrice) : null;

            return new PriceHistoryDetailDto(
                    h.getId(),
                    h.getPriceScope(),
                    pid,
                    prodName,
                    sku,
                    h.getStoreId(),
                    storeName,
                    h.getChangeType(),
                    oldPrice,
                    newPrice,
                    diff,
                    h.getReason(),
                    h.getChangedByMembershipId(),
                    changerName,
                    h.getEffectiveAt(),
                    h.getCreatedAt()
            );
        });
    }

    // --- Bulk theo cặp sản phẩm/đơn vị (Commit 2b) ---

    record SortedBulkItem(BulkPriceAdjustmentRequest.BulkPriceItem item,
            PricingWriteSupport.BulkKey key) {
    }

    /**
     * Chuẩn hóa + sắp xếp bulk items: tối đa 100, trùng
     * (storeId, productId, unitCode) 400 DUPLICATE_BULK_KEY, thứ
     * tự khóa store_id nullsFirst -> product_id -> unit_code.
     */
    static List<SortedBulkItem> sortBulkItems(
            List<BulkPriceAdjustmentRequest.BulkPriceItem> items) {
        if (items == null || items.isEmpty()) {
            throw new BusinessException("Danh sách bulk không được rỗng.",
                    HttpStatus.BAD_REQUEST, "BULK_ITEMS_REQUIRED");
        }
        if (items.size() > 100) {
            throw new BusinessException(
                    "Bulk tối đa 100 cặp sản phẩm/đơn vị mỗi lô (đang gửi "
                            + items.size() + ").",
                    HttpStatus.BAD_REQUEST, "BULK_LIMIT_EXCEEDED");
        }
        List<SortedBulkItem> sorted = new ArrayList<>();
        Set<PricingWriteSupport.BulkKey> seen = new HashSet<>();
        for (var item : items) {
            if (item == null || item.productId() == null || item.productId().isBlank()
                    || item.unitCode() == null || item.unitCode().isBlank()) {
                throw new BusinessException(
                        "Mỗi dòng bulk cần đủ sản phẩm và đơn vị.",
                        HttpStatus.BAD_REQUEST, "BULK_ITEM_KEY_REQUIRED");
            }
            PricingWriteSupport.requirePrice(item.newPrice());
            var key = new PricingWriteSupport.BulkKey(
                    item.storeId() == null || item.storeId().isBlank()
                            ? null : item.storeId().trim(),
                    item.productId().trim(),
                    item.unitCode().trim().toUpperCase(Locale.ROOT));
            if (!seen.add(key)) {
                throw new BusinessException(
                        "Trùng cặp bulk (Điểm=" + key.storeId() + ", sản phẩm="
                                + key.productId() + ", đơn vị=" + key.unitCode()
                                + ") trong cùng lô.",
                        HttpStatus.BAD_REQUEST, "DUPLICATE_BULK_KEY",
                        Map.of("storeId", key.storeId() == null ? "" : key.storeId(),
                                "productId", key.productId(),
                                "unitCode", key.unitCode()));
            }
            sorted.add(new SortedBulkItem(item, key));
        }
        sorted.sort(Comparator.comparing(SortedBulkItem::key,
                PricingWriteSupport.BULK_ORDER));
        return sorted;
    }

    @Transactional(readOnly = true)
    public BulkPricePreviewResponse previewBulkItems(
            BulkPriceAdjustmentRequest request, String contextType, String contextId) {
        PricingWorkingContext context = context(contextType, contextId);
        context.requireWritable();
        List<SortedBulkItem> sorted = sortBulkItems(request.items());
        String merchantId = context.merchantId();
        for (String storeId : sorted.stream().map(i -> i.key().storeId())
                .filter(Objects::nonNull).distinct().toList()) {
            requireStoreInMerchant(merchantId, storeId);
        }
        if (pricingUnitResolver != null) {
            pricingUnitResolver.validateProductUnits(merchantId, sorted.stream()
                    .map(i -> new ProductCatalogQueryApi.ProductUomKey(
                            i.key().productId(), i.key().unitCode())).toList());
        }
        Map<String, ProductSummaryDto> summaries = merchantProductQueryApi
                .getProductSummariesByIds(sorted.stream()
                        .map(i -> i.key().productId()).distinct().toList());
        List<BulkPriceItemPreviewDto> previews = new ArrayList<>();
        for (SortedBulkItem sortedItem : sorted) {
            var key = sortedItem.key();
            BigDecimal current = currentBasePrice(merchantId, key);
            Long currentVersion = currentBaseVersion(merchantId, key);
            PricingWriteSupport.requireExpectedVersion(
                    sortedItem.item().expectedVersion(), currentVersion,
                    "Giá cặp " + key.productId() + "/" + key.unitCode());
            ProductSummaryDto summary = summaries.get(key.productId());
            BigDecimal diff = current == null ? null
                    : sortedItem.item().newPrice().subtract(current);
            BigDecimal diffPercent = current != null && current.signum() > 0
                    ? diff.divide(current, 4, RoundingMode.HALF_UP)
                            .multiply(BigDecimal.valueOf(100))
                            .setScale(2, RoundingMode.HALF_UP)
                    : null;
            previews.add(new BulkPriceItemPreviewDto(key.productId(),
                    summary == null ? "" : summary.name(),
                    summary == null ? "" : summary.sku(),
                    current, sortedItem.item().newPrice(), diff, diffPercent,
                    true, null, key.storeId(), key.unitCode()));
        }
        return new BulkPricePreviewResponse(previews.size(), previews.size(), 0, previews);
    }

    private BigDecimal currentBasePrice(String merchantId, PricingWriteSupport.BulkKey key) {
        if (key.storeId() == null) {
            return merchantProductBasePriceRepository
                    .findByMerchantIdAndProductIdAndUnitCode(
                            merchantId, key.productId(), key.unitCode())
                    .map(MerchantProductBasePrice::getBaseSalePrice).orElse(null);
        }
        return storeProductBasePriceRepository
                .findByMerchantIdAndStoreIdAndProductIdAndUnitCode(
                        merchantId, key.storeId(), key.productId(), key.unitCode())
                .map(StoreProductBasePrice::getBaseSalePrice).orElse(null);
    }

    private Long currentBaseVersion(String merchantId, PricingWriteSupport.BulkKey key) {
        if (key.storeId() == null) {
            return merchantProductBasePriceRepository
                    .findByMerchantIdAndProductIdAndUnitCode(
                            merchantId, key.productId(), key.unitCode())
                    .map(MerchantProductBasePrice::getVersion).orElse(null);
        }
        return storeProductBasePriceRepository
                .findByMerchantIdAndStoreIdAndProductIdAndUnitCode(
                        merchantId, key.storeId(), key.productId(), key.unitCode())
                .map(StoreProductBasePrice::getVersion).orElse(null);
    }

    /**
     * Commit bulk items nguyên tử toàn lô: khóa Product (productId
     * tăng dần FOR SHARE) trước advisory lock Pricing đúng thứ tự
     * bulk, một cặp lỗi rollback cả lô và trả rõ cặp lỗi, audit
     * BULK cùng transaction từng cặp.
     */
    @Transactional(rollbackFor = Exception.class)
    public BulkPriceCommitResponse commitBulkItems(
            BulkPriceAdjustmentRequest request, String contextType, String contextId) {
        PricingWorkingContext context = context(contextType, contextId);
        context.requireWritable();
        String merchantId = context.merchantId();
        String membershipId = context.membershipId();
        List<SortedBulkItem> sorted = sortBulkItems(request.items());
        for (String storeId : sorted.stream().map(i -> i.key().storeId())
                .filter(Objects::nonNull).distinct().toList()) {
            requireStoreInMerchant(merchantId, storeId);
        }
        // Quyền bulk song song legacy: PRICING_MANAGE/PRICE_MANAGEMENT/
        // BULK_PRICE_MANAGEMENT qua annotation controller; ở service
        // chốt lại BULK_PRICE_MANAGEMENT như đường cũ khi có actor.
        requireBulkPermission(merchantId, sorted);
        if (pricingUnitResolver != null) {
            pricingUnitResolver.validateProductUnits(merchantId, sorted.stream()
                    .map(i -> new ProductCatalogQueryApi.ProductUomKey(
                            i.key().productId(), i.key().unitCode())).toList());
        }
        if (pricingWriteSupport != null) {
            pricingWriteSupport.advisoryLockAll(merchantId,
                    sorted.stream().map(SortedBulkItem::key).toList());
        }
        String correlationId = java.util.UUID.randomUUID().toString();
        for (SortedBulkItem sortedItem : sorted) {
            var key = sortedItem.key();
            try {
                if (key.storeId() == null) {
                    MerchantProductBasePrice entity = merchantProductBasePriceRepository
                            .findByMerchantIdAndProductIdAndUnitCode(
                                    merchantId, key.productId(), key.unitCode())
                            .orElse(null);
                    PricingWriteSupport.requireExpectedVersion(
                            sortedItem.item().expectedVersion(),
                            entity == null ? null : entity.getVersion(),
                            "Giá cặp " + key.productId() + "/" + key.unitCode());
                    BigDecimal oldPrice = entity == null ? null : entity.getBaseSalePrice();
                    if (entity == null) {
                        entity = MerchantProductBasePrice.builder()
                                .merchantId(merchantId)
                                .merchantProductId(key.productId())
                                .productId(key.productId()).unitCode(key.unitCode())
                                .baseSalePrice(sortedItem.item().newPrice())
                                .currencyCode("VND").pricingMode(PricingMode.MANUAL)
                                .status("ACTIVE").updatedByMembershipId(membershipId)
                                .build();
                    } else {
                        entity.setProductId(key.productId());
                        entity.setUnitCode(key.unitCode());
                        entity.setBaseSalePrice(sortedItem.item().newPrice());
                        entity.setPricingMode(PricingMode.MANUAL);
                        entity.setStatus("ACTIVE");
                        entity.setUpdatedByMembershipId(membershipId);
                    }
                    merchantProductBasePriceRepository.saveAndFlush(entity);
                    auditBulk(merchantId, null, key, "MERCHANT_BASE", membershipId,
                            oldPrice, sortedItem.item().newPrice(),
                            request.reason(), context, correlationId);
                } else {
                    StoreProductBasePrice entity = storeProductBasePriceRepository
                            .findByMerchantIdAndStoreIdAndProductIdAndUnitCode(
                                    merchantId, key.storeId(), key.productId(), key.unitCode())
                            .orElse(null);
                    PricingWriteSupport.requireExpectedVersion(
                            sortedItem.item().expectedVersion(),
                            entity == null ? null : entity.getVersion(),
                            "Giá cặp " + key.productId() + "/" + key.unitCode());
                    BigDecimal oldPrice = entity == null ? null : entity.getBaseSalePrice();
                    if (entity == null) {
                        entity = StoreProductBasePrice.builder()
                                .merchantId(merchantId).storeId(key.storeId())
                                .merchantProductId(key.productId())
                                .productId(key.productId()).unitCode(key.unitCode())
                                .baseSalePrice(sortedItem.item().newPrice())
                                .currencyCode("VND").status("ACTIVE")
                                .updatedByMembershipId(membershipId).build();
                    } else {
                        entity.setProductId(key.productId());
                        entity.setUnitCode(key.unitCode());
                        entity.setBaseSalePrice(sortedItem.item().newPrice());
                        entity.setStatus("ACTIVE");
                        entity.setUpdatedByMembershipId(membershipId);
                    }
                    storeProductBasePriceRepository.saveAndFlush(entity);
                    auditBulk(merchantId, key.storeId(), key, "STORE_BASE", membershipId,
                            oldPrice, sortedItem.item().newPrice(),
                            request.reason(), context, correlationId);
                }
            } catch (org.springframework.dao.DataIntegrityViolationException ex) {
                throw PricingWriteSupport.mapFlushConflict(ex, false, null, null);
            }
        }
        return new BulkPriceCommitResponse(sorted.size(), LocalDateTime.now(), "SUCCESS",
                "Đã cập nhật thành công " + sorted.size() + " giá sản phẩm/đơn vị.");
    }

    private void auditBulk(String merchantId, String storeId,
            PricingWriteSupport.BulkKey key, String tier, String membershipId,
            BigDecimal oldPrice, BigDecimal newPrice, String reason,
            PricingWorkingContext context, String correlationId) {
        if (pricingAuditWriter != null) {
            pricingAuditWriter.record(merchantId, storeId, key.productId(), key.unitCode(),
                    tier, "BULK", membershipId, oldPrice, newPrice, "VND",
                    (LocalDateTime) null, null, reason,
                    context.type(), context.contextId(), correlationId);
        }
    }

    private void requireBulkPermission(String merchantId, List<SortedBulkItem> sorted) {
        // Annotation controller đã gác PRICING_MANAGE song song legacy;
        // service chốt thêm theo từng Điểm đích khi có AuthorizationApi.
        if (authorizationApi == null || actors == null) {
            return;
        }
        CurrentActorContext actor = actors.current();
        if (actor == null) {
            throw bulkAccessDenied();
        }
        Set<String> storeIds = sorted.stream().map(i -> i.key().storeId())
                .collect(Collectors.toSet());
        for (String storeId : storeIds) {
            var decision = authorizationApi.authorize(
                    CatalogPermissions.BULK_PRICE_MANAGEMENT, "PRICE", null,
                    merchantId, storeId);
            if (decision == null || !decision.allowed()) {
                // PRICING_MANAGE là mã đích song song legacy (2b).
                decision = authorizationApi.authorize(
                        CatalogPermissions.PRICING_MANAGE, "PRICE", null,
                        merchantId, storeId);
            }
            if (decision == null || !decision.allowed()) {
                decision = authorizationApi.authorize(
                        CatalogPermissions.PRICE_MANAGEMENT, "PRICE", null,
                        merchantId, storeId);
            }
            if (decision == null || !decision.allowed()
                    || !merchantId.equals(decision.merchantId())
                    || !actor.membershipId().equals(decision.membershipId())) {
                throw bulkAccessDenied();
            }
        }
    }

    // =========================================================================
    // 5. BẢNG GIÁ THEO WORKINGCONTEXT + CẶP SẢN PHẨM/ĐƠN VỊ (Commit 2b)
    // =========================================================================

    /**
     * Danh sách bảng giá theo context, mỗi dòng một cặp
     * (sản phẩm, đơn vị): lọc literal tên/SKU/mã đơn vị + Category +
     * Điểm + Chuỗi con + trạng thái giá ALL/CONFIGURED/
     * NOT_CONFIGURED/SCHEDULED trước phân trang, giá hiệu lực +
     * badge tầng + lịch sắp tới từng cặp.
     *
     * <p>Module boundary NOT_CONFIGURED: giá ở catalog_schema, sản
     * phẩm/đơn vị ở product_schema nên không anti-join cross-schema
     * từ Pricing. Nền candidate do Product owning API phân trang
     * phía DB (lọc keyword/category + COUNT cùng điều kiện); với
     * bộ lọc trạng thái giá, Pricing quét candidate theo chunk 500
     * khóa (bộ nhớ giới hạn, không nạp toàn bộ danh mục), kiểm tra
     * configured/scheduled theo lô trong module mình, đếm total
     * đúng và chỉ giữ lát trang yêu cầu. ALL đi thẳng một trang
     * candidate.</p>
     *
     * <p>Ma trận: Hệ Thống chỉ xem lọc Chuỗi con (chưa chọn rỗng),
     * Chuỗi quản trị mình + Điểm thuộc mình (anh em 404), Điểm chỉ
     * đọc chính mình.</p>
     */
    @Transactional(readOnly = true)
    public Page<PricingRowDto> getPricesByContext(
            String merchantFilter, String storeId, String categoryId,
            String priceStatus, String keyword, Pageable pageable,
            String contextType, String contextId) {
        PricingWorkingContext context = context(contextType, contextId);
        String merchantId = resolveReadMerchant(context, merchantFilter);
        int page = Math.max(0, pageable.getPageNumber());
        int size = Math.min(Math.max(1, pageable.getPageSize()), 100);
        if (merchantId == null) {
            return new org.springframework.data.domain.PageImpl<>(
                    List.of(), PageRequestOf(page, size), 0);
        }
        String effectiveStoreId = storeId == null || storeId.isBlank()
                ? null : storeId.trim();
        if (context.isStore()) {
            if (effectiveStoreId != null && !context.storeId().equals(effectiveStoreId)) {
                throw new BusinessException(
                        "Không tìm thấy Điểm Kinh Doanh trong ngữ cảnh này.",
                        HttpStatus.NOT_FOUND, "PRICE_STORE_NOT_FOUND");
            }
            effectiveStoreId = context.storeId();
        }
        if (effectiveStoreId != null) {
            requireStoreInMerchant(merchantId, effectiveStoreId);
        }
        if (productCatalogQueryApi == null || pricingQueryApi == null) {
            throw new BusinessException("PRICE_PROVIDER_UNAVAILABLE",
                    HttpStatus.SERVICE_UNAVAILABLE);
        }
        String filter = priceStatus == null || priceStatus.isBlank()
                ? "ALL" : priceStatus.trim().toUpperCase(Locale.ROOT);
        if (!Set.of("ALL", "CONFIGURED", "NOT_CONFIGURED", "SCHEDULED").contains(filter)) {
            throw new BusinessException(
                    "Trạng thái giá lọc không hợp lệ: " + priceStatus
                            + " (ALL/CONFIGURED/NOT_CONFIGURED/SCHEDULED).",
                    HttpStatus.BAD_REQUEST, "PRICE_STATUS_FILTER_INVALID");
        }
        java.time.Instant now = java.time.Instant.now();
        List<ProductCatalogQueryApi.ProductUnitCandidate> pageCandidates;
        long total;
        if ("ALL".equals(filter)) {
            var result = productCatalogQueryApi.pageProductUnitCandidates(
                    new ProductCatalogQueryApi.ProductUnitCandidateQuery(
                            merchantId, keyword, categoryId, page, size));
            pageCandidates = result.content();
            total = result.totalElements();
        } else {
            // Quét chunk candidate: total đúng, bộ nhớ giới hạn.
            int chunkSize = 500;
            long matched = 0;
            long from = (long) page * size;
            long to = from + size;
            List<ProductCatalogQueryApi.ProductUnitCandidate> slice = new ArrayList<>();
            for (int chunkPage = 0; ; chunkPage++) {
                var chunk = productCatalogQueryApi.pageProductUnitCandidates(
                        new ProductCatalogQueryApi.ProductUnitCandidateQuery(
                                merchantId, keyword, categoryId, chunkPage, chunkSize));
                if (chunk.content().isEmpty()) {
                    break;
                }
                Set<PricingQueryApi.ProductUnitKey> matching =
                        matchingKeys(merchantId, effectiveStoreId, chunk.content(), filter, now);
                for (var candidate : chunk.content()) {
                    var key = new PricingQueryApi.ProductUnitKey(
                            candidate.productId(), candidate.unitCode());
                    if (!matching.contains(key)) {
                        continue;
                    }
                    if (matched >= from && matched < to) {
                        slice.add(candidate);
                    }
                    matched++;
                }
                if ((long) (chunkPage + 1) * chunkSize >= chunk.totalElements()) {
                    break;
                }
            }
            pageCandidates = slice;
            total = matched;
        }
        List<PricingRowDto> rows = toPricingRows(
                context, merchantId, effectiveStoreId, pageCandidates, now);
        return new org.springframework.data.domain.PageImpl<>(
                rows, PageRequestOf(page, size), total);
    }

    private static Pageable PageRequestOf(int page, int size) {
        return org.springframework.data.domain.PageRequest.of(page, size);
    }

    /** Khóa khớp bộ lọc trạng thái giá trong một chunk candidate. */
    private Set<PricingQueryApi.ProductUnitKey> matchingKeys(String merchantId,
            String storeId,
            List<ProductCatalogQueryApi.ProductUnitCandidate> candidates,
            String filter, java.time.Instant now) {
        List<PricingQueryApi.ProductUnitKey> keys = candidates.stream()
                .map(c -> new PricingQueryApi.ProductUnitKey(c.productId(), c.unitCode()))
                .toList();
        if ("SCHEDULED".equals(filter)) {
            return upcomingSchedules(merchantId, storeId, keys, now).keySet();
        }
        Map<PricingQueryApi.ProductUnitKey, PricingQueryApi.EffectivePriceView> effective =
                pricingQueryApi.resolveEffectivePrices(merchantId, storeId, keys, now);
        Set<PricingQueryApi.ProductUnitKey> result = new HashSet<>();
        for (var key : keys) {
            var view = effective.get(key);
            boolean configured = view != null && view.configured();
            if (("CONFIGURED".equals(filter) && configured)
                    || ("NOT_CONFIGURED".equals(filter) && !configured)) {
                result.add(key);
            }
        }
        return result;
    }

    /** Lịch sắp tới gần nhất từng cặp (một query lô, tầng Điểm ưu tiên khi trùng mốc). */
    private Map<PricingQueryApi.ProductUnitKey, ScheduledProductPricing> upcomingSchedules(
            String merchantId, String storeId,
            Collection<PricingQueryApi.ProductUnitKey> keys, java.time.Instant now) {
        if (keys == null || keys.isEmpty() || scheduledPricingRepository == null) {
            return Map.of();
        }
        Set<String> productIds = keys.stream()
                .map(PricingQueryApi.ProductUnitKey::productId).collect(Collectors.toSet());
        Set<String> unitCodes = keys.stream()
                .map(PricingQueryApi.ProductUnitKey::unitCode).collect(Collectors.toSet());
        Map<PricingQueryApi.ProductUnitKey, ScheduledProductPricing> result = new HashMap<>();
        for (ScheduledProductPricing schedule : scheduledPricingRepository
                .findUpcomingByProductIdsAndUnitCodes(merchantId, storeId,
                        productIds, unitCodes, now,
                        LocalDateTime.ofInstant(now, PricingAuditWriter.PRICING_ZONE))) {
            String productId = schedule.getProductId() != null
                    ? schedule.getProductId() : schedule.getMerchantProductId();
            var key = new PricingQueryApi.ProductUnitKey(productId, schedule.getUnitCode());
            if (!keys.contains(key)) {
                continue;
            }
            ScheduledProductPricing current = result.get(key);
            if (current == null
                    || schedule.getStartsAt().isBefore(current.getStartsAt())
                    || (schedule.getStartsAt().equals(current.getStartsAt())
                            && schedule.getStoreId() != null && current.getStoreId() == null)) {
                result.put(key, schedule);
            }
        }
        return result;
    }

    private List<PricingRowDto> toPricingRows(PricingWorkingContext context,
            String merchantId, String storeId,
            List<ProductCatalogQueryApi.ProductUnitCandidate> candidates,
            java.time.Instant now) {
        if (candidates.isEmpty()) {
            return List.of();
        }
        List<PricingQueryApi.ProductUnitKey> keys = candidates.stream()
                .map(c -> new PricingQueryApi.ProductUnitKey(c.productId(), c.unitCode()))
                .toList();
        Set<String> productIds = keys.stream()
                .map(PricingQueryApi.ProductUnitKey::productId).collect(Collectors.toSet());
        Set<String> unitCodes = keys.stream()
                .map(PricingQueryApi.ProductUnitKey::unitCode).collect(Collectors.toSet());
        Map<PricingQueryApi.ProductUnitKey, MerchantProductBasePrice> merchantBase = new HashMap<>();
        for (MerchantProductBasePrice price : merchantProductBasePriceRepository
                .findActiveByProductIdsAndUnitCodes(merchantId, productIds, unitCodes)) {
            String pid = price.getProductId() != null ? price.getProductId()
                    : price.getMerchantProductId();
            merchantBase.put(new PricingQueryApi.ProductUnitKey(pid, price.getUnitCode()), price);
        }
        Map<PricingQueryApi.ProductUnitKey, StoreProductBasePrice> storeBase = new HashMap<>();
        if (storeId != null) {
            for (StoreProductBasePrice price : storeProductBasePriceRepository
                    .findActiveByStoreIdsAndProductIdsAndUnitCodes(
                            merchantId, List.of(storeId), productIds, unitCodes)) {
                String pid = price.getProductId() != null ? price.getProductId()
                        : price.getMerchantProductId();
                storeBase.put(new PricingQueryApi.ProductUnitKey(pid, price.getUnitCode()), price);
            }
        }
        Map<PricingQueryApi.ProductUnitKey, PricingQueryApi.EffectivePriceView> effective =
                pricingQueryApi.resolveEffectivePrices(merchantId, storeId, keys, now);
        Map<PricingQueryApi.ProductUnitKey, ScheduledProductPricing> next =
                upcomingSchedules(merchantId, storeId, keys, now);
        boolean writable = context.isMerchant();
        List<PricingRowDto> rows = new ArrayList<>();
        for (var candidate : candidates) {
            var key = new PricingQueryApi.ProductUnitKey(
                    candidate.productId(), candidate.unitCode());
            var view = effective.get(key);
            boolean configured = view != null && view.configured();
            String tier = configured && view.appliedTier() != null
                    ? view.appliedTier().name() : null;
            MerchantProductBasePrice mb = merchantBase.get(key);
            StoreProductBasePrice sb = storeBase.get(key);
            ScheduledProductPricing schedule = next.get(key);
            PricingRowDto.NextSchedule nextSchedule = schedule == null ? null
                    : new PricingRowDto.NextSchedule(schedule.getId(), schedule.getStoreId(),
                            schedule.getBaseSalePrice(), schedule.getStartsAt(),
                            schedule.getEndsAt(), schedule.getStatus().name(),
                            PricingWriteSupport.displayStatus(
                                    schedule.getStatus(), schedule.getEndsAt(), now),
                            schedule.getVersion());
            rows.add(new PricingRowDto(
                    candidate.productId(), candidate.name(), candidate.sku(),
                    candidate.unitCode(), candidate.categoryId(), candidate.categoryName(),
                    storeId, candidate.productStatus(),
                    mb == null ? null : mb.getBaseSalePrice(),
                    sb == null ? null : sb.getBaseSalePrice(),
                    configured ? view.price() : null,
                    configured ? view.currency() : "VND",
                    tier != null ? tier : "NONE",
                    tier != null && tier.startsWith("STORE_"),
                    configured ? "CONFIGURED" : "PRICE_NOT_CONFIGURED",
                    mb != null ? mb.getUpdatedAt() : sb != null ? sb.getUpdatedAt() : null,
                    null, candidate.productKind(), candidate.trackInventory(),
                    candidate.vatClassificationCode(), List.of(),
                    merchantId, configured, tier,
                    configured ? "CONFIGURED" : "PRICE_NOT_CONFIGURED",
                    writable, writable, context.disabledReason(), nextSchedule,
                    mb == null ? null : mb.getVersion(),
                    sb == null ? null : sb.getVersion()));
        }
        return rows;
    }

    /** Lịch sử audit theo cặp (sản phẩm, đơn vị) theo context (2b). */
    @Transactional(readOnly = true)
    public Page<PricingAuditDto> getPairAuditHistory(String merchantFilter,
            String storeId, String productId, String unitCode, Pageable pageable,
            String contextType, String contextId) {
        PricingWorkingContext context = context(contextType, contextId);
        String merchantId = resolveReadMerchant(context, merchantFilter);
        // Ép sort audit (createdAt DESC, auditId): PricingChangeAudit
        // không có property "id" nên sort caller khai phải bị thay.
        Pageable safePageable = PricePageables.fixedSort(pageable,
                PricePageables.auditSort());
        if (merchantId == null) {
            return Page.empty(safePageable);
        }
        if (productId == null || productId.isBlank()
                || unitCode == null || unitCode.isBlank()) {
            throw new BusinessException(
                    "Thiếu sản phẩm/đơn vị khi xem lịch sử giá.",
                    HttpStatus.BAD_REQUEST, "PRICE_KEY_REQUIRED");
        }
        String effectiveStoreId = storeId == null || storeId.isBlank() ? null : storeId.trim();
        if (context.isStore()) {
            if (effectiveStoreId != null && !context.storeId().equals(effectiveStoreId)) {
                throw new BusinessException(
                        "Không tìm thấy Điểm Kinh Doanh trong ngữ cảnh này.",
                        HttpStatus.NOT_FOUND, "PRICE_STORE_NOT_FOUND");
            }
            effectiveStoreId = context.storeId();
        }
        if (effectiveStoreId != null) {
            requireStoreInMerchant(merchantId, effectiveStoreId);
        }
        if (pricingChangeAuditRepository == null) {
            throw new BusinessException("PRICE_PROVIDER_UNAVAILABLE",
                    HttpStatus.SERVICE_UNAVAILABLE);
        }
        return pricingChangeAuditRepository.findPairHistory(merchantId, effectiveStoreId,
                        productId.trim(),
                        unitCode.trim().toUpperCase(Locale.ROOT), safePageable)
                .map(a -> new PricingAuditDto(a.getAuditId(), a.getMerchantId(),
                        a.getStoreId(), a.getProductId(), a.getUnitCode(),
                        a.getPriceTier(), a.getAction(), a.getActorMembershipId(),
                        a.getContextType(), a.getContextId(), a.getOldPrice(),
                        a.getNewPrice(), a.getCurrencyCode(), a.getStartsAt(),
                        a.getEndsAt(), a.getReason(), a.getCorrelationId(),
                        a.getCreatedAt()));
    }

    // =========================================================================
    // HELPER METHODS
    // =========================================================================

    private BigDecimal applyRounding(BigDecimal price, BulkRoundingMode mode) {
        if (price == null || mode == null || mode == BulkRoundingMode.NONE) {
            return price != null ? price.setScale(2, RoundingMode.HALF_UP) : null;
        }
        long roundUnit;
        switch (mode) {
            case ROUND_TO_100 -> roundUnit = 100L;
            case ROUND_TO_500 -> roundUnit = 500L;
            case ROUND_TO_1000 -> roundUnit = 1000L;
            default -> { return price.setScale(2, RoundingMode.HALF_UP); }
        }
        BigDecimal unit = BigDecimal.valueOf(roundUnit);
        BigDecimal divided = price.divide(unit, 0, RoundingMode.HALF_UP);
        return divided.multiply(unit).setScale(2, RoundingMode.HALF_UP);
    }

    private BigDecimal calculateNewPrice(BigDecimal currentPrice, BulkAdjustmentType type, BigDecimal value, BulkRoundingMode roundingMode) {
        BigDecimal calculated;
        switch (type) {
            case SET_FIXED_PRICE -> calculated = value;
            case PERCENTAGE_INCREASE -> {
                if (currentPrice == null) return null;
                BigDecimal multiplier = BigDecimal.ONE.add(value.divide(BigDecimal.valueOf(100), 6, RoundingMode.HALF_UP));
                calculated = currentPrice.multiply(multiplier);
            }
            case PERCENTAGE_DECREASE -> {
                if (currentPrice == null) return null;
                BigDecimal multiplier = BigDecimal.ONE.subtract(value.divide(BigDecimal.valueOf(100), 6, RoundingMode.HALF_UP));
                calculated = currentPrice.multiply(multiplier);
            }
            case FIXED_AMOUNT_INCREASE -> {
                if (currentPrice == null) return null;
                calculated = currentPrice.add(value);
            }
            case FIXED_AMOUNT_DECREASE -> {
                if (currentPrice == null) return null;
                calculated = currentPrice.subtract(value);
            }
            default -> throw new IllegalArgumentException("Loại điều chỉnh giá không hợp lệ: " + type);
        }
        return applyRounding(calculated, roundingMode);
    }

    private void validateStoreAccess(String merchantId, String membershipId, String storeId) {
        if (storeId == null || storeId.isBlank()) {
            throw new BusinessException("Mã định danh Store không được để trống", HttpStatus.BAD_REQUEST);
        }
        if (!merchantQueryApi.isStoreActive(merchantId, storeId)) {
            throw new BusinessException(
                    "Không tìm thấy Điểm Kinh Doanh thuộc Chuỗi Kinh Doanh này.",
                    HttpStatus.NOT_FOUND, "PRICE_STORE_NOT_FOUND");
        }
        if (!SecurityUtils.isMerchantOwner() && !SecurityUtils.isGroupOwner() && !SecurityUtils.isSystemAdmin()) {
            if (!merchantQueryApi.isStoreAssignedAndActive(membershipId, storeId)) {
                throw new BusinessException("Bạn không có quyền quản trị giá tại Điểm Kinh Doanh này", HttpStatus.FORBIDDEN);
            }
        }
    }
}
