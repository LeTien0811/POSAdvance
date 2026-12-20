package com.posadvance.platform.product.internal.customer;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.posadvance.platform.authorization.api.workspace.WorkspaceContextHeaders;
import com.posadvance.platform.catalog.api.product.ProductPricingInitializationApi;
import com.posadvance.platform.category.api.CategoryQueryApi;
import com.posadvance.platform.category.api.ProductCategoryAssignmentQueryApi;
import com.posadvance.platform.category.api.ProductCategoryAssignmentWriteApi;
import com.posadvance.platform.category.api.dto.CategorySummaryView;
import com.posadvance.platform.category.api.dto.ProductCategoryDto;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.inventory.api.InventoryTransactionQueryApi;
import com.posadvance.platform.media.api.MediaAssetApi;
import com.posadvance.platform.merchant.api.merchant.MerchantStoreAssignmentApi;
import com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi;
import com.posadvance.platform.order.api.OrderTransactionQueryApi;
import com.posadvance.platform.price.api.enums.PriceTaxBasis;
import com.posadvance.platform.product.api.UnitOfMeasureApi;
import com.posadvance.platform.product.api.UnitOfMeasureApi.ProductUnitConversionDto;
import com.posadvance.platform.product.api.UnitOfMeasureApi.UnitDto;
import com.posadvance.platform.product.api.VatClassificationApi;
import com.posadvance.platform.product.api.dto.ProductCreateRequest;
import com.posadvance.platform.product.api.dto.ProductUpdateRequest;
import com.posadvance.platform.product.api.enums.ProductKind;
import com.posadvance.platform.product.api.spi.ProductInventoryLookupSpi;
import com.posadvance.platform.product.internal.entity.MerchantProductAssignment;
import com.posadvance.platform.product.internal.entity.Product;
import com.posadvance.platform.product.internal.repository.MerchantProductAssignmentRepository;
import com.posadvance.platform.product.internal.repository.ProductRepository;
import com.posadvance.platform.product.internal.service.ProductAuditWriter;
import com.posadvance.platform.product.internal.service.ProductCapabilityService;
import com.posadvance.platform.product.internal.uom.UnitOfMeasureStore;

import lombok.RequiredArgsConstructor;

/**
 * Backend Customer Product (Dot 3B Commit 2c, ke hoach muc 5.4/7/8).
 *
 * <p>Ma tran WorkingContext (header X-Context-Type/Id cua tab, xac
 * thuc qua WorkspaceContextHeaders, khong tin merchantId client):
 * He Thong Kinh Doanh (GROUP) chi xem loc Chuoi con, ghi 403;
 * Chuoi Kinh Doanh (MERCHANT) CRUD/adopt/da don vi/anh/store-setting
 * cho Diem thuoc minh, san pham Chuoi anh em 404; Diem Kinh Doanh
 * (STORE) doc catalog ke thua ACTIVE + chinh store setting cua
 * chinh minh (quyen STORE_PRODUCT_OVERRIDE chot o controller),
 * Diem anh em 403.</p>
 *
 * <p>Pipeline tao/adopt/sua mot transaction, thu tu khoa toan cuc
 * Category -&gt; UOM -&gt; VAT -&gt; MediaAsset -&gt; Product -&gt;
 * Assignment -&gt; ProductUom -&gt; StoreSetting; Category/UOM/VAT
 * khoa FOR SHARE qua API module so huu. Tu tao dong base + mac dinh
 * ban/nhap. Bon ma 409 phan biet ca check truoc lan vi pham rang
 * buoc luc flush: PRODUCT_ALREADY_ADOPTED, PRODUCT_SKU_ALREADY_EXISTS,
 * PRODUCT_BARCODE_ALREADY_EXISTS (template_code la cua System 2b).
 * expectedVersion thieu 400 lech 409 o PUT/PATCH status/da don vi.
 * Audit product_change_audit cung transaction, reason tuy chon
 * toi da 500 o Customer.</p>
 */
@Service
@RequiredArgsConstructor
public class CustomerProductService {

    private static final Set<String> IMAGE_ACTIONS = Set.of("ATTACH", "KEEP", "REMOVE");

    private final ProductRepository products;
    private final MerchantProductAssignmentRepository assignments;
    private final CategoryQueryApi categoryQueryApi;
    private final ProductCategoryAssignmentQueryApi categoryAssignmentQueryApi;
    private final ProductCategoryAssignmentWriteApi categoryAssignmentWriteApi;
    private final UnitOfMeasureApi unitOfMeasureApi;
    private final VatClassificationApi vatClassificationApi;
    private final MediaAssetApi mediaAssetApi;
    private final ProductCapabilityService capabilityService;
    private final ProductPricingInitializationApi pricingInitializationApi;
    private final ProductInventoryLookupSpi inventoryLookup;
    private final InventoryTransactionQueryApi inventoryTransactions;
    private final OrderTransactionQueryApi orderTransactions;
    private final OrganizationBranchApi branches;
    private final MerchantStoreAssignmentApi merchantStores;
    private final CurrentActorContextProvider actorProvider;
    private final ProductAuditWriter auditWriter;
    private final UnitOfMeasureStore unitStore;
    private final JdbcTemplate jdbc;

    // --- DTO ---

    public record ProductView(
            String productId, String merchantId, String name, String description,
            String sku, String barcode, String categoryId, String categoryName,
            String baseUomCode, String unitCode, String baseUomName,
            String vatClassificationCode, String vatClassification,
            String productKind, boolean trackInventory, String imageUrl,
            String status, String sourceProductId, Long version,
            long conversionCount, LocalDateTime createdAt, LocalDateTime updatedAt,
            String unitDisplayName, String sourceTemplateId,
            String inventoryTrackingMode, String pickingPolicy, String turnoverActivityCode) {
    }

    public record PagedProducts(List<ProductView> content, long totalElements,
            int page, int size) {
    }

    /** Chi tiet phang (tuong thich FE cu) + units/conversions + co khoa. */
    public record ProductDetailView(
            String productId, String merchantId, String name, String description,
            String sku, String barcode, String categoryId, String categoryName,
            String baseUomCode, String unitCode, String baseUomName,
            String unitDisplayName, String vatClassificationCode,
            String vatClassification, String productKind, boolean trackInventory,
            String imageUrl, String status, String sourceProductId,
            String sourceTemplateId, Long version, long conversionCount,
            List<ProductUnitConversionDto> units,
            List<ProductUnitConversionDto> conversions,
            boolean hasTransaction, boolean baseUomLocked, boolean productKindLocked,
            BigDecimal stockOnHand, LocalDateTime createdAt,
            LocalDateTime updatedAt, String inventoryTrackingMode, String pickingPolicy, String turnoverActivityCode) {

        static ProductDetailView from(ProductView v,
                List<ProductUnitConversionDto> units, boolean hasTransaction,
                BigDecimal stockOnHand) {
            return new ProductDetailView(v.productId(), v.merchantId(), v.name(),
                    v.description(), v.sku(), v.barcode(), v.categoryId(),
                    v.categoryName(), v.baseUomCode(), v.unitCode(), v.baseUomName(),
                    v.unitDisplayName(), v.vatClassificationCode(),
                    v.vatClassification(), v.productKind(), v.trackInventory(),
                    v.imageUrl(), v.status(), v.sourceProductId(),
                    v.sourceTemplateId(), v.version(), v.conversionCount(), units,
                    units, hasTransaction, hasTransaction, hasTransaction,
                    stockOnHand, v.createdAt(), v.updatedAt(), v.inventoryTrackingMode(), v.pickingPolicy(), v.turnoverActivityCode());
        }
    }

    public record TemplateView(
            String templateId, String templateCode, String name, String description,
            String categoryId, String categoryName, String baseUomCode,
            String unitCode, String baseUomName, String vatClassificationCode,
            String vatClassification, String productKind, String imageUrl,
            String businessActivityCode, String status, boolean alreadyAdopted,
            String unitDisplayName) {
    }

    /** Adopt mot buoc: truong thieu lay pre-fill tu mau, con thieu bat khai. */
    public record AdoptRequest(
            String templateId, String sourceProductId, String name, String description,
            String sku, String barcode, String categoryId,
            String baseUomCode, String unitCode,
            String vatClassificationCode, String vatClassification,
            String productKind, Boolean trackInventory,
            String imageAction, String imagePublicId, String imageSecureUrl,
            BigDecimal initialPrice, String priceTaxBasis, String currencyCode,
            String reason) {
    }

    public record StatusRequest(String status, Long expectedVersion, String reason) {

        /** expectedVersion bat buoc o service (thieu 400, lech 409). */
        public Long requireExpectedVersion() {
            return expectedVersion;
        }
    }

    public record StatusResult(ProductView product, BigDecimal stockOnHand,
            String stockWarning) {
    }

    public record UnitRequest(
            String uomCode, String sellingUnitCode, BigDecimal conversionFactor,
            String barcode, Boolean isDefaultSelling, Boolean isDefaultPurchasing,
            Long expectedVersion, String reason, Long version, String status) {

        /** expectedVersion bat buoc; version la alias contract cu. */
        public Long requireExpectedVersion() {
            return expectedVersion != null ? expectedVersion : version;
        }
    }

    public record UnitStatusRequest(String status, Long expectedVersion,
            String replacementDefaultSellingUomCode,
            String replacementDefaultPurchasingUomCode, String reason) {

        /** expectedVersion bat buoc o service (thieu 400, lech 409). */
        public Long requireExpectedVersion() {
            return expectedVersion;
        }
    }

    public record StoreSettingView(
            String storeId, String merchantProductId, String productId,
            boolean sellingEnabled, boolean posVisible, Integer displayOrder,
            String localNote, long version) {
    }

    public record StoreSettingRequest(
            String storeId, String merchantProductId, String productId,
            Boolean sellingEnabled, Boolean posVisible, Integer displayOrder,
            String localNote, Long expectedVersion, String reason) {
    }

    /** Ngu canh da xac thuc cua tab. */
    record Ctx(String type, String contextId, String merchantId, String groupId,
            String storeId, String membershipId) {
        boolean isGroup() { return "GROUP".equals(type); }
        boolean isMerchant() { return "MERCHANT".equals(type); }
        boolean isStore() { return "STORE".equals(type); }
    }

    // --- Danh sach / chi tiet / thu vien mau ---

    /**
     * Capability Hàng hóa/Dịch vụ của Chuỗi trong WorkingContext của
     * tab (header X-Context-Type/Id đã validate qua resolve()).
     * Ngữ cảnh Hệ Thống Kinh Doanh phải chọn Chuỗi con qua merchantId
     * và Chuỗi đó phải thuộc Hệ Thống (resolveReadMerchant chốt
     * scope, không tin merchantId client tùy tiện); Chuỗi/Điểm lấy
     * đúng merchant của context, bỏ qua merchantId truyền kèm.
     */
    @Transactional(readOnly = true)
    public ProductCapabilityService.ProductKindCapability capabilities(
            String contextType, String contextId, String merchantId) {
        Ctx ctx = resolve(contextType, contextId);
        String targetMerchantId = resolveReadMerchant(ctx, merchantId);
        if (targetMerchantId == null || targetMerchantId.isBlank()) {
            throw err("PRODUCT_ACCESS_DENIED", HttpStatus.FORBIDDEN,
                    "Hãy chọn Chuỗi Kinh Doanh để xem hoạt động kinh doanh "
                            + "được phép tạo sản phẩm.");
        }
        return capabilityService.resolveForMerchant(targetMerchantId);
    }

    @Transactional(readOnly = true)
    public PagedProducts list(String contextType, String contextId, String keyword,
            String categoryId, String status, String productKind, String merchantId,
            String storeId, int page, int size) {
        Ctx ctx = resolve(contextType, contextId);
        int validPage = Math.max(0, page);
        int validSize = Math.min(Math.max(1, size), 100);
        String targetMerchant = resolveReadMerchant(ctx, merchantId);
        if (targetMerchant == null) {
            // GROUP chua chon Chuoi con: khong tron so lieu cac Chuoi.
            return new PagedProducts(List.of(), 0, validPage, validSize);
        }
        if (ctx.isStore() && storeId != null && !storeId.isBlank()
                && !storeId.trim().equals(ctx.storeId())) {
            throw err("STORE_SCOPE_DENIED", HttpStatus.FORBIDDEN);
        }
        String statusFilter = ctx.isStore() ? "ACTIVE" : normalizeStatusFilter(status);
        String kindFilter = normalizeKindFilter(productKind);
        String kw = keyword == null || keyword.isBlank()
                ? null : keyword.trim().toLowerCase(Locale.ROOT);

        StringBuilder where = new StringBuilder("""
                FROM product_schema.products p
                JOIN product_schema.merchant_product_assignment mpa
                  ON mpa.product_id = p.product_id AND mpa.merchant_id = ?
                WHERE p.initial_product = false
                """);
        List<Object> params = new ArrayList<>();
        params.add(targetMerchant);
        if (statusFilter != null) {
            where.append(" AND p.status = ?");
            params.add(statusFilter);
        }
        if (kindFilter != null) {
            if ("UNCLASSIFIED".equals(kindFilter)) {
                where.append(" AND p.product_kind IS NULL");
            } else {
                where.append(" AND p.product_kind = ?");
                params.add(kindFilter);
            }
        }
        if (categoryId != null && !categoryId.isBlank()
                && !"ALL".equalsIgnoreCase(categoryId.trim())) {
            List<String> ids = categoryAssignmentQueryApi
                    .getByCategoryId(categoryId.trim()).stream()
                    .map(ProductCategoryDto::productId).distinct().toList();
            if (ids.isEmpty()) {
                where.append(" AND 1=0");
            } else {
                where.append(" AND p.product_id IN (")
                        .append("?,".repeat(ids.size()).replaceAll(",$", ""))
                        .append(")");
                params.addAll(ids);
            }
        }
        if (kw != null) {
            // Tim literal locate(): %/_ trong tu khoa khong thanh wildcard.
            where.append("""
                     AND (position(cast(? as varchar) in lower(p.name)) > 0
                       OR position(cast(? as varchar) in lower(coalesce(mpa.sku, ''))) > 0
                       OR EXISTS (SELECT 1 FROM product_schema.product_unit_conversions bc
                                  WHERE bc.product_id = p.product_id
                                    AND bc.merchant_id = mpa.merchant_id
                                    AND position(cast(? as varchar) in lower(coalesce(bc.barcode, ''))) > 0))
                    """);
            params.add(kw);
            params.add(kw);
            params.add(kw);
        }
        // Loc truoc phan trang: count va trang cung where/params.
        Long total = jdbc.queryForObject("SELECT count(*) " + where, Long.class,
                params.toArray());
        List<Object> selectParams = new ArrayList<>(params);
        selectParams.add(validSize);
        selectParams.add(validPage * validSize);
        List<String> productIds = jdbc.query(
                "SELECT p.product_id " + where
                        + " ORDER BY p.name ASC, p.product_id ASC LIMIT ? OFFSET ?",
                (rs, i) -> rs.getString(1), selectParams.toArray());
        return new PagedProducts(toViews(targetMerchant, productIds),
                total == null ? 0 : total, validPage, validSize);
    }

    @Transactional(readOnly = true)
    public ProductDetailView detail(String contextType, String contextId,
            String productId, String merchantId) {
        Ctx ctx = resolve(contextType, contextId);
        String targetMerchant = resolveDetailMerchant(ctx, productId, merchantId);
        Product product = requireOwned(targetMerchant, productId);
        if (ctx.isStore() && !"ACTIVE".equals(product.getStatus())) {
            throw err("PRODUCT_NOT_FOUND", HttpStatus.NOT_FOUND);
        }
        boolean hasTx = hasTransaction(targetMerchant, product.getProductId());
        return ProductDetailView.from(
                toViews(targetMerchant, List.of(product.getProductId())).get(0),
                unitStore.listConversions(targetMerchant, product.getProductId(), false),
                hasTx, stockOnHand(targetMerchant, product.getProductId()));
    }

    /** Thu vien mau: products.initial_product=true ACTIVE (khong con bang mau rieng). */
    @Transactional(readOnly = true)
    public List<TemplateView> templates(String contextType, String contextId,
            String keyword, String businessActivityCode) {
        Ctx ctx = resolve(contextType, contextId);
        String merchantId = ctx.isGroup() ? null : ctx.merchantId();
        String kw = keyword == null || keyword.isBlank()
                ? null : keyword.trim().toLowerCase(Locale.ROOT);
        StringBuilder sql = new StringBuilder("""
                SELECT p.product_id, p.template_code, p.name, p.description,
                       p.base_uom_code, p.vat_classification_code, p.product_kind,
                       p.image_url, p.business_activity_code, p.status,
                       EXISTS (SELECT 1 FROM product_schema.merchant_product_assignment mpa
                               WHERE mpa.merchant_id = ?
                                 AND mpa.source_product_id = p.product_id) AS adopted
                FROM product_schema.products p
                WHERE p.initial_product = true AND p.status = 'ACTIVE'
                """);
        List<Object> params = new ArrayList<>();
        params.add(merchantId == null ? "" : merchantId);
        if (businessActivityCode != null && !businessActivityCode.isBlank()) {
            sql.append(" AND p.business_activity_code = ?");
            params.add(businessActivityCode.trim());
        }
        if (kw != null) {
            sql.append(" AND (position(cast(? as varchar) in lower(p.name)) > 0"
                    + " OR position(cast(? as varchar) in lower(coalesce(p.template_code, ''))) > 0)");
            params.add(kw);
            params.add(kw);
        }
        sql.append(" ORDER BY p.name ASC, p.template_code ASC LIMIT 200");
        List<TemplateView> rows = jdbc.query(sql.toString(), (rs, i) -> new TemplateView(
                rs.getString("product_id"), rs.getString("template_code"),
                rs.getString("name"), rs.getString("description"), null, null,
                rs.getString("base_uom_code"), rs.getString("base_uom_code"), null,
                rs.getString("vat_classification_code"),
                Product.legacyFromVatCode(rs.getString("vat_classification_code")),
                rs.getString("product_kind"), rs.getString("image_url"),
                rs.getString("business_activity_code"), rs.getString("status"),
                merchantId != null && rs.getBoolean("adopted"), null),
                params.toArray());
        Map<String, String> catByProduct = categoryByProduct(
                rows.stream().map(TemplateView::templateId).toList());
        Map<String, CategorySummaryView> cats = categoryQueryApi
                .findSystemSummariesByIds(catByProduct.values());
        Map<String, UnitDto> uoms = unitOfMeasureApi.findSystemSummariesByCodes(
                rows.stream().map(TemplateView::baseUomCode)
                        .filter(c -> c != null && !c.isBlank()).distinct().toList());
        return rows.stream().map(t -> {
            String catId = catByProduct.get(t.templateId());
            CategorySummaryView cat = catId == null ? null : cats.get(catId);
            UnitDto uom = t.baseUomCode() == null ? null : uoms.get(t.baseUomCode());
            return new TemplateView(t.templateId(), t.templateCode(), t.name(),
                    t.description(), catId, cat == null ? null : cat.name(),
                    t.baseUomCode(), t.unitCode(),
                    uom == null ? null : uom.displayName(),
                    t.vatClassificationCode(), t.vatClassification(), t.productKind(),
                    t.imageUrl(), t.businessActivityCode(), t.status(),
                    t.alreadyAdopted(),
                    uom == null ? null : uom.displayName());
        }).toList();
    }

    // --- Tao moi / adopt mot buoc ---

    @Transactional
    public ProductView create(String contextType, String contextId,
            ProductCreateRequest request) {
        Ctx ctx = requireMerchantWrite(contextType, contextId);
        if (request == null) {
            throw err("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        String reason = optionalReason(request.reason());
        String name = requireName(request.name());
        String categoryId = requireCategoryId(request.categoryId());
        String sku = trimToNull(request.sku());
        if (sku == null) {
            sku = generateSku(ctx.merchantId());
        }
        String barcode = trimToNull(request.barcode());
        validateSkuBarcode(sku, barcode);
        ProductKind kind = resolveKind(ctx.merchantId(), request.productKind(),
                request.trackInventory());
        boolean track = resolveTrack(kind, request.trackInventory());
        String trackingMode = request.inventoryTrackingMode();
        String pickingPolicy = request.pickingPolicy();
        String turnoverActivityCode = request.turnoverActivityCode();
        if (turnoverActivityCode != null && (kind != ProductKind.GOODS || !"DISTRIBUTION_GOODS".equals(turnoverActivityCode)))
            throw err("TURNOVER_ACTIVITY_UNSUPPORTED", HttpStatus.BAD_REQUEST);
        validateLotConfiguration(track, kind, trackingMode, pickingPolicy);
        String imageAction = normalizeImageAction(request.imageAction(), "REMOVE");
        if ("KEEP".equals(imageAction)) {
            throw err("PRODUCT_IMAGE_KEEP_NOT_ALLOWED_ON_CREATE", HttpStatus.BAD_REQUEST);
        }
        String imagePublicId = requireImagePublicId(imageAction, request.imagePublicId());
        validateInitialPrice(request.initialPrice());
        requireSkuBarcodeFree(ctx.merchantId(), sku, barcode, null, null);

        String productId = UUID.randomUUID().toString();
        // Thu tu khoa Category -> UOM -> VAT -> Media -> Product ->
        // Assignment -> ProductUom.
        categoryQueryApi.lockAndValidateSelectableCategory(
                ctx.merchantId(), categoryId, false);
        String baseUom = lockUom(ctx.merchantId(),
                firstNonBlank(request.baseUomCode(), request.unitCode()));
        String vatCode = lockVat(firstNonBlank(request.vatClassificationCode(),
                request.vatClassification() == null
                        ? null : request.vatClassification().name()));
        String imageUrl = attachImage(imageAction, imagePublicId, ctx, productId);
        Product saved = insertProduct(ctx, productId, name,
                trimToNull(request.description()), imageUrl, baseUom, vatCode,
                kind, sku, barcode, track, null, categoryId, "CREATE", reason, trackingMode, pickingPolicy, turnoverActivityCode);
        createInitialPriceIfDeclared(ctx, saved.getProductId(), request.initialPrice(),
                request.priceTaxBasis(), request.currencyCode());
        return toViews(ctx.merchantId(), List.of(saved.getProductId())).get(0);
    }

    @Transactional
    public ProductView adopt(String contextType, String contextId, AdoptRequest request) {
        Ctx ctx = requireMerchantWrite(contextType, contextId);
        if (request == null) {
            throw err("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        String templateId = firstNonBlank(request.templateId(), request.sourceProductId());
        if (templateId == null) {
            throw err("TEMPLATE_NOT_FOUND", HttpStatus.NOT_FOUND);
        }
        String reason = optionalReason(request.reason());
        Product template = products.findByProductId(templateId)
                .filter(p -> p.isTemplate() && "ACTIVE".equals(p.getStatus()))
                .orElseThrow(() -> err("TEMPLATE_NOT_FOUND", HttpStatus.NOT_FOUND));
        if (assignments.existsByMerchantIdAndSourceProductId(
                ctx.merchantId(), template.getProductId())) {
            throw err("PRODUCT_ALREADY_ADOPTED", HttpStatus.CONFLICT);
        }
        String name = request.name() == null || request.name().isBlank()
                ? template.getName() : requireName(request.name());
        String description = request.description() == null
                ? template.getDescription() : trimToNull(request.description());
        String categoryId = trimToNull(request.categoryId());
        if (categoryId == null) {
            categoryId = categoryByProduct(List.of(template.getProductId()))
                    .get(template.getProductId());
        }
        categoryId = requireCategoryId(categoryId);
        String sku = trimToNull(request.sku());
        if (sku == null) {
            sku = generateSku(ctx.merchantId());
        }
        String barcode = trimToNull(request.barcode());
        validateSkuBarcode(sku, barcode);
        // Pre-fill UOM/VAT/kind tu mau neu da khai; thieu bat Merchant khai du.
        String requestedKind = firstNonBlank(request.productKind(),
                template.getProductKind());
        ProductKind kind = resolveKind(ctx.merchantId(),
                requestedKind == null ? null : parseKind(requestedKind),
                request.trackInventory());
        boolean track = resolveTrack(kind, request.trackInventory());
        String imageAction = normalizeImageAction(request.imageAction(), "KEEP");
        String imagePublicId = requireImagePublicId(imageAction, request.imagePublicId());
        validateInitialPrice(request.initialPrice());
        requireSkuBarcodeFree(ctx.merchantId(), sku, barcode, null, null);

        String productId = UUID.randomUUID().toString();
        categoryQueryApi.lockAndValidateSelectableCategory(
                ctx.merchantId(), categoryId, false);
        String baseUom = lockUom(ctx.merchantId(), firstNonBlank(
                request.baseUomCode(), request.unitCode(), template.getBaseUomCode()));
        String vatCode = lockVat(firstNonBlank(request.vatClassificationCode(),
                request.vatClassification(), template.getVatClassificationCode()));
        // Anh ke thua read-only: KEEP giu secure_url cua mau, khong
        // verifyAndAttach lai media SYSTEM; ATTACH la anh Merchant moi.
        String imageUrl = switch (imageAction) {
            case "ATTACH" -> attachImage(imageAction, imagePublicId, ctx, productId);
            case "REMOVE" -> null;
            default -> template.getImageUrl();
        };
        Product saved = insertProduct(ctx, productId, name, description, imageUrl,
                baseUom, vatCode, kind, sku, barcode, track,
                template.getProductId(), categoryId, "ADOPT", reason, null, null, null);
        // Adopt khong tu tao ton/giao dich; gia chi khi Merchant khai.
        createInitialPriceIfDeclared(ctx, saved.getProductId(), request.initialPrice(),
                parsePriceBasis(request.priceTaxBasis()), request.currencyCode());
        return toViews(ctx.merchantId(), List.of(saved.getProductId())).get(0);
    }

    static void validateLotConfiguration(boolean track, ProductKind kind, String mode, String policy) {
        if (mode == null && policy == null) return;
        if (!track || kind != ProductKind.GOODS || !"LOT_TRACKED".equals(mode)
                || (!"FEFO".equals(policy) && !"FIFO".equals(policy))) {
            throw new BusinessException("PRODUCT_LOT_CONFIGURATION_INVALID", HttpStatus.BAD_REQUEST);
        }
    }

    private Product insertProduct(Ctx ctx, String productId, String name,
            String description, String imageUrl, String baseUom, String vatCode,
            ProductKind kind, String sku, String barcode, boolean track,
            String sourceProductId, String categoryId, String action, String reason,
            String inventoryTrackingMode, String pickingPolicy, String turnoverActivityCode) {
        Product saved;
        try {
            saved = products.saveAndFlush(Product.builder()
                    .productId(productId)
                    .initialProduct(false)
                    .name(name)
                    .description(description)
                    .imageUrl(imageUrl)
                    .baseUomCode(baseUom)
                    .vatClassificationCode(vatCode)
                    .productKind(kind.name())
                    .status("ACTIVE")
                    .build());
            assignments.saveAndFlush(MerchantProductAssignment.builder()
                    .merchantId(ctx.merchantId())
                    .productId(productId)
                    .trackInventory(track)
                    .inventoryTrackingMode(inventoryTrackingMode)
                    .pickingPolicy(pickingPolicy)
                    .turnoverActivityCode(turnoverActivityCode)
                    .sourceProductId(sourceProductId)
                    .sku(sku)
                    .createdBy(ctx.membershipId())
                    .updatedBy(ctx.membershipId())
                    .build());
        } catch (DataIntegrityViolationException ex) {
            throw conflictFromFlush(ex, sku, barcode, sourceProductId);
        }
        try {
            // Dong base + mac dinh ban/nhap; barcode nam tren dong base.
            unitStore.upsertBaseConversion(ctx.merchantId(), productId, baseUom,
                    barcode, ctx.membershipId());
        } catch (DuplicateKeyException ex) {
            throw err("PRODUCT_BARCODE_ALREADY_EXISTS", HttpStatus.CONFLICT);
        }
        categoryAssignmentWriteApi.upsertMerchantProductCategory(
                ctx.merchantId(), productId, categoryId, ctx.membershipId());
        auditWriter.write(ctx.membershipId(), "CUSTOMER", ctx.type(), ctx.contextId(),
                ctx.merchantId(), action, null, null, saved, categoryId, reason,
                Map.of(), auditDetail(sku, barcode, baseUom, sourceProductId));
        return saved;
    }

    // --- Sua / trang thai ---

    @Transactional
    public ProductView update(String contextType, String contextId, String productId,
            ProductUpdateRequest request) {
        Ctx ctx = requireMerchantWrite(contextType, contextId);
        if (request == null || productId == null || productId.isBlank()) {
            throw err("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        if (request.requireExpectedVersion() == null) {
            throw err("PRODUCT_EXPECTED_VERSION_REQUIRED", HttpStatus.BAD_REQUEST);
        }
        String reason = optionalReason(request.reason());
        Product existing = requireOwned(ctx.merchantId(), productId);
        MerchantProductAssignment existingAssignment = assignments
                .findByMerchantIdAndProductId(ctx.merchantId(), existing.getProductId())
                .orElseThrow(() -> err("PRODUCT_NOT_FOUND", HttpStatus.NOT_FOUND));
        String beforeCategoryId = categoryByProduct(List.of(existing.getProductId()))
                .get(existing.getProductId());
        String categoryId = trimToNull(request.categoryId()) == null
                ? beforeCategoryId : request.categoryId().trim();
        categoryId = requireCategoryId(categoryId);
        String name = request.name() == null ? existing.getName()
                : requireName(request.name());
        String description = request.description() == null
                ? existing.getDescription() : trimToNull(request.description());
        String sku = request.sku() == null ? existingAssignment.getSku()
                : trimToNull(request.sku());
        String currentBarcode = unitStore.findBaseBarcode(
                ctx.merchantId(), existing.getProductId());
        String barcode = request.barcode() == null ? currentBarcode
                : trimToNull(request.barcode());
        validateSkuBarcode(sku, barcode);
        requireSkuBarcodeFree(ctx.merchantId(), sku, barcode,
                existing.getProductId(), existing.getBaseUomCode());

        boolean hasTx = hasTransaction(ctx.merchantId(), existing.getProductId());
        String requestedBase = firstNonBlank(request.baseUomCode(), request.unitCode());
        boolean baseChanged = requestedBase != null
                && !requestedBase.equalsIgnoreCase(existing.getBaseUomCode());
        if (baseChanged && hasTx) {
            throw err("PRODUCT_BASE_UOM_LOCKED_BY_TRANSACTION", HttpStatus.CONFLICT);
        }
        ProductKind existingKind = existing.getProductKind() == null ? null
                : parseKind(existing.getProductKind());
        ProductKind kind = request.productKind() == null ? existingKind
                : request.productKind();
        if (kind == null) {
            throw err("PRODUCT_KIND_REQUIRED", HttpStatus.BAD_REQUEST);
        }
        if (request.productKind() != null && request.productKind() != existingKind) {
            if (hasTx) {
                throw err("PRODUCT_KIND_LOCKED_BY_TRANSACTION", HttpStatus.CONFLICT);
            }
            if (!capabilityService.resolveForMerchant(ctx.merchantId()).supports(kind)) {
                throw err("PRODUCT_KIND_NOT_ALLOWED_BY_CAPABILITY",
                        HttpStatus.BAD_REQUEST);
            }
        }
        boolean track = resolveTrack(kind, request.trackInventory() == null
                ? existingAssignment.getTrackInventory() : request.trackInventory());
        if (kind == ProductKind.SERVICE) {
            track = false;
            // SERVICE khong da don vi: con dong phu ACTIVE thi chan chuyen.
            if (existingKind != ProductKind.SERVICE && countActiveNonBaseUnits(
                    ctx.merchantId(), existing.getProductId()) > 0) {
                throw err("PRODUCT_SERVICE_MULTI_UNIT_NOT_ALLOWED",
                        HttpStatus.CONFLICT);
            }
        }
        String imageAction = normalizeImageAction(request.imageAction(), "KEEP");
        String imagePublicId = requireImagePublicId(imageAction, request.imagePublicId());
        String requestedVat = firstNonBlank(request.vatClassificationCode(),
                request.vatClassification());

        // Khoa Category -> UOM -> VAT -> Media -> Product -> Assignment
        // -> ProductUom. Tham chieu khong doi khong khoa-validate lai.
        if (!categoryId.equals(beforeCategoryId)) {
            categoryQueryApi.lockAndValidateSelectableCategory(
                    ctx.merchantId(), categoryId, false);
        }
        String baseUom = baseChanged
                ? lockUom(ctx.merchantId(), requestedBase) : existing.getBaseUomCode();
        String vatCode = requestedVat == null
                || Product.vatCodeFromLegacy(requestedVat)
                        .equalsIgnoreCase(existing.getVatClassificationCode())
                ? existing.getVatClassificationCode() : lockVat(requestedVat);
        String attachedUrl = attachImage(imageAction, imagePublicId, ctx,
                existing.getProductId());

        Product product = lockOwned(ctx.merchantId(), productId);
        requireExpectedVersion(request.expectedVersion(), product.getVersion());
        MerchantProductAssignment assignment = assignments
                .findByMerchantIdAndProductIdForUpdate(
                        ctx.merchantId(), product.getProductId())
                .orElseThrow(() -> err("PRODUCT_NOT_FOUND", HttpStatus.NOT_FOUND));
        if (assignment.getInventoryTrackingMode() != null && (!track || kind != ProductKind.GOODS)) {
            throw err("PRODUCT_LOT_TRACKING_LOCKED", HttpStatus.CONFLICT);
        }
        Product before = copyOf(product);
        String beforeSku = assignment.getSku();
        product.setName(name);
        product.setDescription(description);
        product.setBaseUomCode(baseUom);
        product.setVatClassificationCode(vatCode);
        product.setProductKind(kind.name());
        switch (imageAction) {
            case "ATTACH" -> product.setImageUrl(attachedUrl);
            case "REMOVE" -> product.setImageUrl(null);
            default -> { /* KEEP: giu anh DB, bo qua URL client. */ }
        }
        if (request.status() != null && !request.status().isBlank()) {
            product.setStatus(normalizeStatus(request.status()));
        }
        Product saved;
        try {
            saved = products.saveAndFlush(product);
            assignment.setSku(sku);
            assignment.setTrackInventory(track);
            assignment.setUpdatedBy(ctx.membershipId());
            assignments.saveAndFlush(assignment);
        } catch (DataIntegrityViolationException ex) {
            throw conflictFromFlush(ex, sku, barcode, null);
        }
        if (baseChanged) {
            swapBaseUnit(ctx, product.getProductId(), existing.getBaseUomCode(),
                    baseUom, barcode);
        } else if (!java.util.Objects.equals(barcode, currentBarcode)) {
            try {
                if (unitStore.updateBaseBarcode(ctx.merchantId(),
                        product.getProductId(), barcode, ctx.membershipId()) == 0) {
                    unitStore.upsertBaseConversion(ctx.merchantId(),
                            product.getProductId(), baseUom, barcode,
                            ctx.membershipId());
                }
            } catch (DuplicateKeyException ex) {
                throw err("PRODUCT_BARCODE_ALREADY_EXISTS", HttpStatus.CONFLICT);
            }
        }
        if (!categoryId.equals(beforeCategoryId)) {
            categoryAssignmentWriteApi.upsertMerchantProductCategory(
                    ctx.merchantId(), product.getProductId(), categoryId,
                    ctx.membershipId());
        }
        auditWriter.write(ctx.membershipId(), "CUSTOMER", ctx.type(), ctx.contextId(),
                ctx.merchantId(), "UPDATE", before, beforeCategoryId, saved, categoryId,
                reason, auditDetail(beforeSku, currentBarcode, before.getBaseUomCode(), null),
                auditDetail(sku, barcode, baseUom, null));
        return toViews(ctx.merchantId(), List.of(saved.getProductId())).get(0);
    }

    @Transactional
    public StatusResult changeStatus(String contextType, String contextId,
            String productId, StatusRequest request) {
        Ctx ctx = requireMerchantWrite(contextType, contextId);
        if (request == null || productId == null || productId.isBlank()) {
            throw err("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        if (request.requireExpectedVersion() == null) {
            throw err("PRODUCT_EXPECTED_VERSION_REQUIRED", HttpStatus.BAD_REQUEST);
        }
        String target = normalizeStatus(request.status());
        String reason = optionalReason(request.reason());
        Product product = lockOwned(ctx.merchantId(), productId);
        requireExpectedVersion(request.expectedVersion(), product.getVersion());
        BigDecimal stock = stockOnHand(ctx.merchantId(), product.getProductId());
        String warning = "INACTIVE".equals(target) && stock != null
                && stock.signum() != 0
                ? "San pham con ton kho " + stock.toPlainString()
                        + " tren cac Diem Kinh Doanh; ngung ban khong xoa ton."
                : null;
        if (target.equals(product.getStatus())) {
            return new StatusResult(
                    toViews(ctx.merchantId(), List.of(product.getProductId())).get(0),
                    stock, warning);
        }
        Product before = copyOf(product);
        String categoryId = categoryByProduct(List.of(product.getProductId()))
                .get(product.getProductId());
        product.setStatus(target);
        Product saved = products.saveAndFlush(product);
        // Kich hoat lai khong tu bat lai store setting da tat tuong minh.
        auditWriter.write(ctx.membershipId(), "CUSTOMER", ctx.type(), ctx.contextId(),
                ctx.merchantId(), "STATUS", before, categoryId, saved, categoryId,
                reason, Map.of("stockOnHand", stock == null ? "" : stock.toPlainString()),
                Map.of("stockOnHand", stock == null ? "" : stock.toPlainString(),
                        "stockWarning", warning == null ? "" : warning));
        return new StatusResult(
                toViews(ctx.merchantId(), List.of(saved.getProductId())).get(0),
                stock, warning);
    }

    /**
     * Doi base truoc giao dich cung transaction. Chi co dong base:
     * doi ma dong base. Nhieu dong: ma base moi phai la dong da co,
     * he so tinh lai f/f_newBase; dong cu va dong ket qua < 1 bi
     * ngung (base la don vi nho nhat, he so cam < 1), mac dinh
     * chuyen ve base moi. Base moi khong thap phan ma he so tinh lai
     * khong nguyen thi chan truoc khi ghi.
     */
    private void swapBaseUnit(Ctx ctx, String productId, String oldBase,
            String newBase, String barcode) {
        List<Map<String, Object>> rows = lockUnitRows(ctx.merchantId(), productId);
        Map<String, Object> oldRow = rows.stream()
                .filter(r -> Boolean.TRUE.equals(r.get("is_base"))).findFirst()
                .orElse(null);
        if (rows.size() <= 1) {
            try {
                if (oldRow == null) {
                    unitStore.upsertBaseConversion(ctx.merchantId(), productId,
                            newBase, barcode, ctx.membershipId());
                } else {
                    jdbc.update("""
                            UPDATE product_schema.product_unit_conversions
                            SET selling_unit_code = ?, base_unit_code = ?,
                                conversion_factor = 1, status = 'ACTIVE',
                                is_base = true, barcode = ?,
                                version = version + 1, updated_by = ?,
                                updated_at = now()
                            WHERE merchant_id = ? AND product_id = ? AND is_base
                            """, newBase, newBase, barcode, ctx.membershipId(),
                            ctx.merchantId(), productId);
                }
            } catch (DuplicateKeyException ex) {
                throw err("PRODUCT_BARCODE_ALREADY_EXISTS", HttpStatus.CONFLICT);
            }
            ensureDefaults(ctx.merchantId(), productId, ctx.membershipId());
            return;
        }
        Map<String, Object> newRow = rows.stream()
                .filter(r -> newBase.equalsIgnoreCase(
                        (String) r.get("selling_unit_code")))
                .findFirst().orElseThrow(() -> err(
                        "PRODUCT_BASE_UOM_CHANGE_REQUIRES_UNIT_ROW",
                        HttpStatus.BAD_REQUEST));
        BigDecimal newBaseFactor = (BigDecimal) newRow.get("conversion_factor");
        if (newBaseFactor == null || newBaseFactor.signum() <= 0) {
            throw err("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        // Tinh truoc toan bo he so moi, chan som neu khong nguyen.
        Map<String, BigDecimal> recalculated = new LinkedHashMap<>();
        for (Map<String, Object> row : rows) {
            String code = (String) row.get("selling_unit_code");
            if (code.equalsIgnoreCase(newBase)
                    || Boolean.TRUE.equals(row.get("is_base"))) {
                continue;
            }
            BigDecimal factor = ((BigDecimal) row.get("conversion_factor"))
                    .divide(newBaseFactor, 10, java.math.RoundingMode.HALF_UP)
                    .stripTrailingZeros();
            if (factor.compareTo(BigDecimal.ONE) >= 0) {
                validateFactorAgainstBase(ctx.merchantId(), newBase, factor);
                recalculated.put(code, factor);
            }
        }
        boolean wasDefaultSelling = rows.stream().anyMatch(r ->
                Boolean.TRUE.equals(r.get("is_default_selling"))
                        && (Boolean.TRUE.equals(r.get("is_base"))
                            || !recalculated.containsKey(
                                    (String) r.get("selling_unit_code"))
                                && !newBase.equalsIgnoreCase(
                                        (String) r.get("selling_unit_code"))));
        boolean wasDefaultPurchasing = rows.stream().anyMatch(r ->
                Boolean.TRUE.equals(r.get("is_default_purchasing"))
                        && (Boolean.TRUE.equals(r.get("is_base"))
                            || !recalculated.containsKey(
                                    (String) r.get("selling_unit_code"))
                                && !newBase.equalsIgnoreCase(
                                        (String) r.get("selling_unit_code"))));
        // Xa co + ngung dong cu/dong < 1 truoc (CHECK + partial unique).
        for (Map<String, Object> row : rows) {
            String code = (String) row.get("selling_unit_code");
            if (code.equalsIgnoreCase(newBase)) {
                continue;
            }
            if (Boolean.TRUE.equals(row.get("is_base"))
                    || !recalculated.containsKey(code)) {
                jdbc.update("""
                        UPDATE product_schema.product_unit_conversions
                        SET status = 'INACTIVE', is_base = false,
                            is_default_selling = false,
                            is_default_purchasing = false, barcode = NULL,
                            base_unit_code = ?, version = version + 1,
                            updated_by = ?, updated_at = now()
                        WHERE merchant_id = ? AND product_id = ?
                          AND upper(selling_unit_code) = upper(?)
                        """, newBase, ctx.membershipId(), ctx.merchantId(),
                        productId, code);
            } else {
                jdbc.update("""
                        UPDATE product_schema.product_unit_conversions
                        SET conversion_factor = ?, base_unit_code = ?,
                            version = version + 1, updated_by = ?,
                            updated_at = now()
                        WHERE merchant_id = ? AND product_id = ?
                          AND upper(selling_unit_code) = upper(?)
                        """, recalculated.get(code), newBase, ctx.membershipId(),
                        ctx.merchantId(), productId, code);
            }
        }
        try {
            jdbc.update("""
                    UPDATE product_schema.product_unit_conversions
                    SET is_base = true, base_unit_code = ?, conversion_factor = 1,
                        status = 'ACTIVE', barcode = ?,
                        is_default_selling = is_default_selling OR ?,
                        is_default_purchasing = is_default_purchasing OR ?,
                        version = version + 1, updated_by = ?, updated_at = now()
                    WHERE merchant_id = ? AND product_id = ?
                      AND upper(selling_unit_code) = upper(?)
                    """, newBase, barcode, wasDefaultSelling, wasDefaultPurchasing,
                    ctx.membershipId(), ctx.merchantId(), productId, newBase);
        } catch (DuplicateKeyException ex) {
            throw err("PRODUCT_BARCODE_ALREADY_EXISTS", HttpStatus.CONFLICT);
        }
        ensureDefaults(ctx.merchantId(), productId, ctx.membershipId());
    }

    // --- Da don vi Muc 2 ---

    @Transactional(readOnly = true)
    public List<ProductUnitConversionDto> listUnits(String contextType,
            String contextId, String productId, String merchantId, boolean activeOnly) {
        Ctx ctx = resolve(contextType, contextId);
        String targetMerchant = resolveDetailMerchant(ctx, productId, merchantId);
        Product product = requireOwned(targetMerchant, productId);
        if (ctx.isStore() && !"ACTIVE".equals(product.getStatus())) {
            throw err("PRODUCT_NOT_FOUND", HttpStatus.NOT_FOUND);
        }
        return unitStore.listConversions(targetMerchant, product.getProductId(),
                activeOnly);
    }

    @Transactional
    public ProductUnitConversionDto createUnit(String contextType, String contextId,
            String productId, UnitRequest request) {
        Ctx ctx = requireMerchantWrite(contextType, contextId);
        if (request == null) {
            throw err("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        String reason = optionalReason(request.reason());
        Product existing = requireOwned(ctx.merchantId(), productId);
        requireGoodsForMultiUnit(existing);
        String code = requireUnitCode(firstNonBlank(request.uomCode(),
                request.sellingUnitCode()));
        if (code.equalsIgnoreCase(existing.getBaseUomCode())) {
            throw err("SELLING_UNIT_SAME_AS_BASE_UNIT", HttpStatus.BAD_REQUEST);
        }
        BigDecimal factor = requireFactor(request.conversionFactor());
        String barcode = trimToNull(request.barcode());
        validateSkuBarcode(null, barcode);
        // Khoa UOM truoc Product/ProductUom theo thu tu toan cuc.
        UnitDto unit = unitOfMeasureApi.lockAndValidateSelectableUom(
                ctx.merchantId(), code, false);
        validateFactorAgainstBase(ctx.merchantId(), existing.getBaseUomCode(), factor);
        Product product = lockOwned(ctx.merchantId(), productId);
        requireGoodsForMultiUnit(product);
        lockAssignment(ctx, product.getProductId());
        List<Map<String, Object>> rows = lockUnitRows(ctx.merchantId(),
                product.getProductId());
        if (rows.stream().anyMatch(r -> code.equalsIgnoreCase(
                (String) r.get("selling_unit_code")))) {
            throw err("PRODUCT_UNIT_ALREADY_EXISTS", HttpStatus.CONFLICT);
        }
        if (barcode != null && unitStore.existsActiveBarcodeExcludingUnit(
                ctx.merchantId(), barcode, product.getProductId(), code)) {
            throw err("PRODUCT_BARCODE_ALREADY_EXISTS", HttpStatus.CONFLICT);
        }
        boolean defSelling = Boolean.TRUE.equals(request.isDefaultSelling());
        boolean defPurchasing = Boolean.TRUE.equals(request.isDefaultPurchasing());
        if (defSelling) {
            clearDefault(ctx, product.getProductId(), "is_default_selling");
        }
        if (defPurchasing) {
            clearDefault(ctx, product.getProductId(), "is_default_purchasing");
        }
        UUID id = UUID.randomUUID();
        try {
            jdbc.update("""
                    INSERT INTO product_schema.product_unit_conversions
                        (id, merchant_id, product_id, selling_unit_code, base_unit_code,
                         conversion_factor, conversion_source, status, version,
                         created_by, updated_by, created_at, updated_at,
                         is_base, barcode, is_default_selling, is_default_purchasing)
                    VALUES (?, ?, ?, ?, ?, ?, 'MERCHANT_PACKAGING', 'ACTIVE', 0,
                            ?, ?, now(), now(), false, ?, ?, ?)
                    """, id, ctx.merchantId(), product.getProductId(), unit.code(),
                    product.getBaseUomCode(), factor, ctx.membershipId(),
                    ctx.membershipId(), barcode, defSelling, defPurchasing);
        } catch (DuplicateKeyException ex) {
            throw err(barcode != null
                    && unitStore.existsActiveBarcodeExcludingUnit(ctx.merchantId(),
                            barcode, product.getProductId(), code)
                    ? "PRODUCT_BARCODE_ALREADY_EXISTS" : "PRODUCT_UNIT_ALREADY_EXISTS",
                    HttpStatus.CONFLICT);
        }
        ensureBaseRow(ctx, product);
        ensureDefaults(ctx.merchantId(), product.getProductId(), ctx.membershipId());
        auditUnit(ctx, product, "UOM_CREATE", reason, Map.of(),
                unitDetail(code, factor, barcode, defSelling, defPurchasing, "ACTIVE"));
        return findUnit(ctx.merchantId(), product.getProductId(), unit.code());
    }

    @Transactional
    public ProductUnitConversionDto updateUnit(String contextType, String contextId,
            String productId, String uomCode, UnitRequest request) {
        Ctx ctx = requireMerchantWrite(contextType, contextId);
        if (request == null) {
            throw err("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        if (request.requireExpectedVersion() == null) {
            throw err("PRODUCT_EXPECTED_VERSION_REQUIRED", HttpStatus.BAD_REQUEST);
        }
        String reason = optionalReason(request.reason());
        Product existing = requireOwned(ctx.merchantId(), productId);
        String code = resolveUnitCode(ctx.merchantId(), existing.getProductId(),
                uomCode);
        // Doi ma don vi cua dong khong ho tro: PUT theo uomCode la dinh danh.
        String requestedCode = firstNonBlank(request.uomCode(),
                request.sellingUnitCode());
        if (requestedCode != null && !requestedCode.equalsIgnoreCase(code)) {
            throw err("PRODUCT_UNIT_CODE_IMMUTABLE", HttpStatus.BAD_REQUEST);
        }
        boolean isBaseRow = code.equalsIgnoreCase(existing.getBaseUomCode());
        if (!isBaseRow) {
            requireGoodsForMultiUnit(existing);
        }
        // Khoa UOM khi kich hoat lai/doi he so; dong base chi sua barcode/mac dinh.
        boolean reactivating = false;
        List<Map<String, Object>> preRows = unitRows(ctx.merchantId(),
                existing.getProductId());
        Map<String, Object> pre = preRows.stream()
                .filter(r -> code.equalsIgnoreCase((String) r.get("selling_unit_code")))
                .findFirst().orElseThrow(() -> err(
                        "PRODUCT_UNIT_NOT_FOUND", HttpStatus.NOT_FOUND));
        reactivating = !"ACTIVE".equals(pre.get("status"));
        if (reactivating || request.conversionFactor() != null) {
            unitOfMeasureApi.lockAndValidateSelectableUom(ctx.merchantId(), code, false);
        }
        Product product = lockOwned(ctx.merchantId(), productId);
        lockAssignment(ctx, product.getProductId());
        List<Map<String, Object>> rows = lockUnitRows(ctx.merchantId(),
                product.getProductId());
        Map<String, Object> row = rows.stream()
                .filter(r -> code.equalsIgnoreCase((String) r.get("selling_unit_code")))
                .findFirst().orElseThrow(() -> err(
                        "PRODUCT_UNIT_NOT_FOUND", HttpStatus.NOT_FOUND));
        requireExpectedVersion(request.requireExpectedVersion(),
                ((Number) row.get("version")).longValue());
        boolean base = Boolean.TRUE.equals(row.get("is_base"));
        BigDecimal oldFactor = (BigDecimal) row.get("conversion_factor");
        BigDecimal factor = request.conversionFactor() == null ? oldFactor
                : requireFactor(request.conversionFactor());
        if (base && factor.compareTo(BigDecimal.ONE) != 0) {
            throw err("PRODUCT_BASE_UNIT_FACTOR_MUST_BE_ONE", HttpStatus.BAD_REQUEST);
        }
        if (factor.compareTo(oldFactor) != 0) {
            if (orderTransactions.hasAnyTransactionForProductUom(
                    ctx.merchantId(), product.getProductId(), code)
                    || inventoryTransactions.hasAnyTransactionForProductUom(
                            ctx.merchantId(), product.getProductId(), code)) {
                throw err("PRODUCT_UNIT_FACTOR_LOCKED_BY_TRANSACTION",
                        HttpStatus.CONFLICT);
            }
            validateFactorAgainstBase(ctx.merchantId(), product.getBaseUomCode(),
                    factor);
        }
        String barcode = request.barcode() == null ? (String) row.get("barcode")
                : trimToNull(request.barcode());
        validateSkuBarcode(null, barcode);
        if (barcode != null && unitStore.existsActiveBarcodeExcludingUnit(
                ctx.merchantId(), barcode, product.getProductId(), code)) {
            throw err("PRODUCT_BARCODE_ALREADY_EXISTS", HttpStatus.CONFLICT);
        }
        boolean defSelling = request.isDefaultSelling() == null
                ? Boolean.TRUE.equals(row.get("is_default_selling"))
                : request.isDefaultSelling();
        boolean defPurchasing = request.isDefaultPurchasing() == null
                ? Boolean.TRUE.equals(row.get("is_default_purchasing"))
                : request.isDefaultPurchasing();
        // Mac dinh chi tren dong ACTIVE; PUT kich hoat lai dong INACTIVE.
        if (defSelling) {
            clearDefault(ctx, product.getProductId(), "is_default_selling");
        }
        if (defPurchasing) {
            clearDefault(ctx, product.getProductId(), "is_default_purchasing");
        }
        try {
            jdbc.update("""
                    UPDATE product_schema.product_unit_conversions
                    SET conversion_factor = ?, barcode = ?, status = 'ACTIVE',
                        is_default_selling = ?, is_default_purchasing = ?,
                        version = version + 1, updated_by = ?, updated_at = now()
                    WHERE merchant_id = ? AND product_id = ?
                      AND upper(selling_unit_code) = upper(?)
                    """, factor, barcode, defSelling, defPurchasing,
                    ctx.membershipId(), ctx.merchantId(), product.getProductId(), code);
        } catch (DuplicateKeyException ex) {
            throw err("PRODUCT_BARCODE_ALREADY_EXISTS", HttpStatus.CONFLICT);
        }
        ensureDefaults(ctx.merchantId(), product.getProductId(), ctx.membershipId());
        auditUnit(ctx, product, "UOM_UPDATE", reason,
                unitDetail(code, oldFactor, (String) row.get("barcode"),
                        Boolean.TRUE.equals(row.get("is_default_selling")),
                        Boolean.TRUE.equals(row.get("is_default_purchasing")),
                        (String) row.get("status")),
                unitDetail(code, factor, barcode, defSelling, defPurchasing, "ACTIVE"));
        return findUnit(ctx.merchantId(), product.getProductId(), code);
    }

    @Transactional
    public ProductUnitConversionDto changeUnitStatus(String contextType,
            String contextId, String productId, String uomCode,
            UnitStatusRequest request) {
        Ctx ctx = requireMerchantWrite(contextType, contextId);
        if (request == null) {
            throw err("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        if (request.requireExpectedVersion() == null) {
            throw err("PRODUCT_EXPECTED_VERSION_REQUIRED", HttpStatus.BAD_REQUEST);
        }
        String target = normalizeStatus(request.status());
        String reason = optionalReason(request.reason());
        Product existing = requireOwned(ctx.merchantId(), productId);
        String code = resolveUnitCode(ctx.merchantId(), existing.getProductId(),
                uomCode);
        if ("ACTIVE".equals(target)) {
            unitOfMeasureApi.lockAndValidateSelectableUom(ctx.merchantId(), code, false);
        }
        Product product = lockOwned(ctx.merchantId(), productId);
        lockAssignment(ctx, product.getProductId());
        List<Map<String, Object>> rows = lockUnitRows(ctx.merchantId(),
                product.getProductId());
        Map<String, Object> row = rows.stream()
                .filter(r -> code.equalsIgnoreCase((String) r.get("selling_unit_code")))
                .findFirst().orElseThrow(() -> err(
                        "PRODUCT_UNIT_NOT_FOUND", HttpStatus.NOT_FOUND));
        requireExpectedVersion(request.requireExpectedVersion(),
                ((Number) row.get("version")).longValue());
        if (target.equals(row.get("status"))) {
            return findUnit(ctx.merchantId(), product.getProductId(), code);
        }
        if ("INACTIVE".equals(target)) {
            if (Boolean.TRUE.equals(row.get("is_base"))) {
                throw err("PRODUCT_BASE_UNIT_CANNOT_BE_INACTIVATED",
                        HttpStatus.CONFLICT);
            }
            // Chuyen mac dinh ve thay the/base va xoa co tren dong bi
            // ngung cung transaction (CHECK INACTIVE khong giu co).
            transferDefault(ctx, product, rows, row, "is_default_selling",
                    request.replacementDefaultSellingUomCode());
            transferDefault(ctx, product, rows, row, "is_default_purchasing",
                    request.replacementDefaultPurchasingUomCode());
            jdbc.update("""
                    UPDATE product_schema.product_unit_conversions
                    SET status = 'INACTIVE', is_default_selling = false,
                        is_default_purchasing = false,
                        version = version + 1, updated_by = ?, updated_at = now()
                    WHERE merchant_id = ? AND product_id = ?
                      AND upper(selling_unit_code) = upper(?)
                    """, ctx.membershipId(), ctx.merchantId(),
                    product.getProductId(), code);
        } else {
            requireGoodsForMultiUnit(product);
            String barcode = (String) row.get("barcode");
            if (barcode != null && unitStore.existsActiveBarcodeExcludingUnit(
                    ctx.merchantId(), barcode, product.getProductId(), code)) {
                throw err("PRODUCT_BARCODE_ALREADY_EXISTS", HttpStatus.CONFLICT);
            }
            try {
                jdbc.update("""
                        UPDATE product_schema.product_unit_conversions
                        SET status = 'ACTIVE', version = version + 1,
                            updated_by = ?, updated_at = now()
                        WHERE merchant_id = ? AND product_id = ?
                          AND upper(selling_unit_code) = upper(?)
                        """, ctx.membershipId(), ctx.merchantId(),
                        product.getProductId(), code);
            } catch (DuplicateKeyException ex) {
                throw err("PRODUCT_BARCODE_ALREADY_EXISTS", HttpStatus.CONFLICT);
            }
        }
        ensureDefaults(ctx.merchantId(), product.getProductId(), ctx.membershipId());
        auditUnit(ctx, product, "UOM_STATUS", reason,
                unitDetail(code, (BigDecimal) row.get("conversion_factor"),
                        (String) row.get("barcode"),
                        Boolean.TRUE.equals(row.get("is_default_selling")),
                        Boolean.TRUE.equals(row.get("is_default_purchasing")),
                        (String) row.get("status")),
                Map.of("uomCode", code, "status", target));
        return findUnit(ctx.merchantId(), product.getProductId(), code);
    }

    // --- Store setting bon truong ---

    @Transactional(readOnly = true)
    public List<StoreSettingView> listStoreSettings(String contextType,
            String contextId, String storeId, String merchantId) {
        Ctx ctx = resolve(contextType, contextId);
        String targetMerchant = resolveReadMerchant(ctx, merchantId);
        if (targetMerchant == null) {
            return List.of();
        }
        String targetStore = requireStoreForRead(ctx, targetMerchant, storeId);
        return jdbc.query("""
                SELECT store_id, product_id, selling_enabled, pos_visible,
                       display_order, local_note, version
                FROM catalog_schema.store_product_selling_settings
                WHERE merchant_id = ? AND store_id = ? ORDER BY product_id
                """, (rs, i) -> new StoreSettingView(rs.getString(1), rs.getString(2),
                        rs.getString(2), rs.getBoolean(3), rs.getBoolean(4),
                        rs.getObject(5, Integer.class), rs.getString(6),
                        rs.getLong(7)),
                targetMerchant, targetStore);
    }

    @Transactional
    public StoreSettingView updateStoreSetting(String contextType, String contextId,
            StoreSettingRequest request) {
        Ctx ctx = resolve(contextType, contextId);
        if (ctx.isGroup()) {
            throw err("PRODUCT_CONTEXT_READ_ONLY", HttpStatus.FORBIDDEN);
        }
        if (request == null) {
            throw err("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        String reason = optionalReason(request.reason());
        String productId = firstNonBlank(request.productId(),
                request.merchantProductId());
        if (productId == null) {
            throw err("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        String storeId = trimToNull(request.storeId());
        if (ctx.isStore()) {
            // Diem chi chinh setting cua chinh minh; anh em 403.
            if (storeId != null && !storeId.equals(ctx.storeId())) {
                throw err("STORE_SCOPE_DENIED", HttpStatus.FORBIDDEN);
            }
            storeId = ctx.storeId();
        }
        if (storeId == null) {
            throw err("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        if (!merchantStores.existsActiveStoreForMerchant(ctx.merchantId(), storeId)) {
            // Diem cua Chuoi anh em: 404 khong lo ton tai.
            throw err("STORE_NOT_FOUND", HttpStatus.NOT_FOUND);
        }
        Product existing = requireOwned(ctx.merchantId(), productId);
        boolean selling = request.sellingEnabled() == null
                || request.sellingEnabled();
        boolean posVisible = request.posVisible() == null || request.posVisible();
        String localNote = trimToNull(request.localNote());
        if (localNote != null && localNote.length() > 500) {
            throw err("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        // Khoa Product -> Assignment -> StoreSetting.
        Product product = lockOwned(ctx.merchantId(), productId);
        lockAssignment(ctx, product.getProductId());
        if (selling && !"ACTIVE".equals(product.getStatus())) {
            throw err("PRODUCT_INACTIVE_CANNOT_ENABLE_SELLING", HttpStatus.CONFLICT);
        }
        List<Map<String, Object>> current = jdbc.queryForList("""
                SELECT selling_enabled, pos_visible, display_order, local_note, version
                FROM catalog_schema.store_product_selling_settings
                WHERE merchant_id = ? AND store_id = ? AND product_id = ?
                FOR UPDATE
                """, ctx.merchantId(), storeId, product.getProductId());
        Map<String, Object> before = current.isEmpty() ? Map.of() : current.get(0);
        if (request.expectedVersion() != null) {
            long currentVersion = before.isEmpty() ? 0L
                    : ((Number) before.get("version")).longValue();
            if (request.expectedVersion() != currentVersion) {
                throw err("PRODUCT_VERSION_CONFLICT", HttpStatus.CONFLICT);
            }
        }
        jdbc.update("""
                INSERT INTO catalog_schema.store_product_selling_settings
                    (merchant_id, store_id, product_id, selling_enabled, pos_visible,
                     display_order, local_note, version, updated_by_membership_id)
                VALUES (?, ?, ?, ?, ?, ?, ?, 0, ?)
                ON CONFLICT (merchant_id, store_id, product_id)
                DO UPDATE SET selling_enabled = EXCLUDED.selling_enabled,
                              pos_visible = EXCLUDED.pos_visible,
                              display_order = EXCLUDED.display_order,
                              local_note = EXCLUDED.local_note,
                              version = catalog_schema.store_product_selling_settings.version + 1,
                              updated_by_membership_id = EXCLUDED.updated_by_membership_id,
                              updated_at = now()
                """, ctx.merchantId(), storeId, product.getProductId(), selling,
                posVisible, request.displayOrder(), localNote, ctx.membershipId());
        String categoryId = categoryByProduct(List.of(product.getProductId()))
                .get(product.getProductId());
        auditWriter.write(ctx.membershipId(), "CUSTOMER", ctx.type(), ctx.contextId(),
                ctx.merchantId(), "STORE_SETTING", product, categoryId, product,
                categoryId, reason,
                storeDetail(storeId, before),
                storeDetail(storeId, selling, posVisible, request.displayOrder(),
                        localNote));
        return listStoreSettingsInternal(ctx.merchantId(), storeId).stream()
                .filter(s -> s.productId().equals(product.getProductId()))
                .findFirst().orElseThrow();
    }

    private List<StoreSettingView> listStoreSettingsInternal(String merchantId,
            String storeId) {
        return jdbc.query("""
                SELECT store_id, product_id, selling_enabled, pos_visible,
                       display_order, local_note, version
                FROM catalog_schema.store_product_selling_settings
                WHERE merchant_id = ? AND store_id = ? ORDER BY product_id
                """, (rs, i) -> new StoreSettingView(rs.getString(1), rs.getString(2),
                        rs.getString(2), rs.getBoolean(3), rs.getBoolean(4),
                        rs.getObject(5, Integer.class), rs.getString(6),
                        rs.getLong(7)),
                merchantId, storeId);
    }

    private String requireStoreForRead(Ctx ctx, String merchantId, String storeId) {
        String target = trimToNull(storeId);
        if (ctx.isStore()) {
            if (target != null && !target.equals(ctx.storeId())) {
                throw err("STORE_SCOPE_DENIED", HttpStatus.FORBIDDEN);
            }
            return ctx.storeId();
        }
        if (target == null) {
            throw err("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        if (!merchantStores.existsActiveStoreForMerchant(merchantId, target)) {
            throw err("STORE_NOT_FOUND", HttpStatus.NOT_FOUND);
        }
        return target;
    }

    // --- Ngu canh / pham vi ---

    private Ctx resolve(String contextType, String contextId) {
        CurrentActorContext actor = actorProvider.current();
        if (actor == null || actor.membershipId() == null
                || actor.membershipId().isBlank()) {
            throw err("PRODUCT_ACCESS_DENIED", HttpStatus.FORBIDDEN);
        }
        var resolved = WorkspaceContextHeaders.resolve(
                actor, contextType, contextId, branches);
        return switch (resolved.contextType()) {
            case "GROUP" -> {
                if (resolved.groupId() == null || resolved.groupId().isBlank()) {
                    throw err("PRODUCT_ACCESS_DENIED", HttpStatus.FORBIDDEN);
                }
                yield new Ctx("GROUP", resolved.groupId(), null,
                        resolved.groupId(), null, actor.membershipId());
            }
            case "STORE" -> {
                if (isBlank(resolved.merchantId()) || isBlank(resolved.storeId())) {
                    throw err("PRODUCT_ACCESS_DENIED", HttpStatus.FORBIDDEN);
                }
                yield new Ctx("STORE", resolved.storeId(), resolved.merchantId(),
                        resolved.groupId(), resolved.storeId(), actor.membershipId());
            }
            case "MERCHANT" -> {
                if (isBlank(resolved.merchantId())) {
                    throw err("PRODUCT_ACCESS_DENIED", HttpStatus.FORBIDDEN);
                }
                yield new Ctx("MERCHANT", resolved.merchantId(),
                        resolved.merchantId(), resolved.groupId(), null,
                        actor.membershipId());
            }
            default -> throw err("PRODUCT_ACCESS_DENIED", HttpStatus.FORBIDDEN);
        };
    }

    /** Ghi catalog chi cap Chuoi; He Thong/Diem 403 (nhin thay nhung cam ghi). */
    private Ctx requireMerchantWrite(String contextType, String contextId) {
        Ctx ctx = resolve(contextType, contextId);
        if (!ctx.isMerchant()) {
            throw err("PRODUCT_CONTEXT_READ_ONLY", HttpStatus.FORBIDDEN);
        }
        return ctx;
    }

    /** Merchant doc: GROUP loc Chuoi con (null = chua chon), con lai cua minh. */
    private String resolveReadMerchant(Ctx ctx, String merchantId) {
        if (!ctx.isGroup()) {
            return ctx.merchantId();
        }
        String target = trimToNull(merchantId);
        if (target == null) {
            return null;
        }
        if (!branches.findActiveMerchantIdsInGroup(ctx.groupId()).contains(target)) {
            throw err("PRODUCT_NOT_FOUND", HttpStatus.NOT_FOUND);
        }
        return target;
    }

    /** Merchant cua mot san pham: GROUP suy tu assignment neu thuoc Chuoi con. */
    private String resolveDetailMerchant(Ctx ctx, String productId, String merchantId) {
        if (!ctx.isGroup()) {
            return ctx.merchantId();
        }
        String filtered = resolveReadMerchant(ctx, merchantId);
        if (filtered != null) {
            return filtered;
        }
        if (productId == null || productId.isBlank()) {
            throw err("PRODUCT_NOT_FOUND", HttpStatus.NOT_FOUND);
        }
        List<String> owners = jdbc.queryForList("""
                SELECT merchant_id FROM product_schema.merchant_product_assignment
                WHERE product_id = ?
                """, String.class, productId.trim());
        List<String> children = branches.findActiveMerchantIdsInGroup(ctx.groupId());
        return owners.stream().filter(children::contains).findFirst()
                .orElseThrow(() -> err("PRODUCT_NOT_FOUND", HttpStatus.NOT_FOUND));
    }

    private Product requireOwned(String merchantId, String productId) {
        if (productId == null || productId.isBlank()) {
            throw err("PRODUCT_NOT_FOUND", HttpStatus.NOT_FOUND);
        }
        Product product = products.findByProductId(productId.trim())
                .orElseThrow(() -> err("PRODUCT_NOT_FOUND", HttpStatus.NOT_FOUND));
        if (product.isTemplate() || !assignments.existsByMerchantIdAndProductId(
                merchantId, product.getProductId())) {
            // Chuoi anh em / mau SYSTEM: 404 anti-enumeration.
            throw err("PRODUCT_NOT_FOUND", HttpStatus.NOT_FOUND);
        }
        return product;
    }

    private Product lockOwned(String merchantId, String productId) {
        Product product = products.findByProductIdForUpdate(productId.trim())
                .orElseThrow(() -> err("PRODUCT_NOT_FOUND", HttpStatus.NOT_FOUND));
        if (product.isTemplate() || !assignments.existsByMerchantIdAndProductId(
                merchantId, product.getProductId())) {
            throw err("PRODUCT_NOT_FOUND", HttpStatus.NOT_FOUND);
        }
        return product;
    }

    private MerchantProductAssignment lockAssignment(Ctx ctx, String productId) {
        return assignments.findByMerchantIdAndProductIdForUpdate(
                ctx.merchantId(), productId)
                .orElseThrow(() -> err("PRODUCT_NOT_FOUND", HttpStatus.NOT_FOUND));
    }

    // --- View theo lo ---

    private List<ProductView> toViews(String merchantId, List<String> productIds) {
        if (productIds.isEmpty()) {
            return List.of();
        }
        String placeholders = "?,".repeat(productIds.size()).replaceAll(",$", "");
        List<Object> params = new ArrayList<>();
        params.add(merchantId);
        params.addAll(productIds);
        Map<String, Map<String, Object>> rows = new LinkedHashMap<>();
        jdbc.query("""
                SELECT p.product_id, p.name, p.description, mpa.sku,
                       (SELECT bc.barcode FROM product_schema.product_unit_conversions bc
                        WHERE bc.merchant_id = mpa.merchant_id
                          AND bc.product_id = p.product_id AND bc.is_base) AS barcode,
                       p.base_uom_code, p.vat_classification_code, p.product_kind,
                       COALESCE(mpa.track_inventory, true) AS track_inventory,
                       mpa.inventory_tracking_mode, mpa.picking_policy, mpa.turnover_activity_code,
                       p.image_url, p.status, mpa.source_product_id, p.version,
                       (SELECT count(*) FROM product_schema.product_unit_conversions c
                        WHERE c.merchant_id = mpa.merchant_id
                          AND c.product_id = p.product_id
                          AND c.status = 'ACTIVE' AND NOT c.is_base) AS conv_count,
                       p.created_at, p.updated_at
                FROM product_schema.products p
                JOIN product_schema.merchant_product_assignment mpa
                  ON mpa.product_id = p.product_id AND mpa.merchant_id = ?
                WHERE p.product_id IN (%s)
                """.formatted(placeholders), rs -> {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("name", rs.getString("name"));
            row.put("description", rs.getString("description"));
            row.put("sku", rs.getString("sku"));
            row.put("barcode", rs.getString("barcode"));
            row.put("baseUomCode", rs.getString("base_uom_code"));
            row.put("vatCode", rs.getString("vat_classification_code"));
            row.put("kind", rs.getString("product_kind"));
            row.put("track", rs.getBoolean("track_inventory"));
            row.put("inventoryTrackingMode", rs.getString("inventory_tracking_mode"));
            row.put("pickingPolicy", rs.getString("picking_policy"));
            row.put("turnoverActivityCode", rs.getString("turnover_activity_code"));
            row.put("imageUrl", rs.getString("image_url"));
            row.put("status", rs.getString("status"));
            row.put("source", rs.getString("source_product_id"));
            row.put("version", rs.getObject("version", Long.class));
            row.put("convCount", rs.getLong("conv_count"));
            row.put("createdAt", rs.getTimestamp("created_at") == null ? null
                    : rs.getTimestamp("created_at").toLocalDateTime());
            row.put("updatedAt", rs.getTimestamp("updated_at") == null ? null
                    : rs.getTimestamp("updated_at").toLocalDateTime());
            rows.put(rs.getString("product_id"), row);
        }, params.toArray());
        Map<String, String> catByProduct = categoryByProduct(productIds);
        Map<String, CategorySummaryView> cats = categoryQueryApi
                .findSummariesByIdsForMerchant(merchantId, catByProduct.values());
        Map<String, UnitDto> uoms = unitOfMeasureApi.findSummariesByCodes(merchantId,
                rows.values().stream().map(r -> (String) r.get("baseUomCode"))
                        .filter(c -> c != null && !c.isBlank()).distinct().toList());
        List<ProductView> views = new ArrayList<>();
        for (String productId : productIds) {
            Map<String, Object> r = rows.get(productId);
            if (r == null) {
                continue;
            }
            String catId = catByProduct.get(productId);
            CategorySummaryView cat = catId == null ? null : cats.get(catId);
            String baseUom = (String) r.get("baseUomCode");
            UnitDto uom = baseUom == null ? null : uoms.get(baseUom);
            views.add(new ProductView(productId, merchantId, (String) r.get("name"),
                    (String) r.get("description"), (String) r.get("sku"),
                    (String) r.get("barcode"), catId,
                    cat == null ? null : cat.name(), baseUom, baseUom,
                    uom == null ? null : uom.displayName(),
                    (String) r.get("vatCode"),
                    Product.legacyFromVatCode((String) r.get("vatCode")),
                    (String) r.get("kind"), Boolean.TRUE.equals(r.get("track")),
                    (String) r.get("imageUrl"), (String) r.get("status"),
                    (String) r.get("source"), (Long) r.get("version"),
                    (Long) r.get("convCount"), (LocalDateTime) r.get("createdAt"),
                    (LocalDateTime) r.get("updatedAt"),
                    uom == null ? null : uom.displayName(),
                    (String) r.get("source"),
                    (String) r.get("inventoryTrackingMode"), (String) r.get("pickingPolicy"), (String) r.get("turnoverActivityCode")));
        }
        return views;
    }

    private Map<String, String> categoryByProduct(List<String> productIds) {
        Map<String, String> result = new LinkedHashMap<>();
        if (productIds.isEmpty()) {
            return result;
        }
        for (ProductCategoryDto dto
                : categoryAssignmentQueryApi.getByProductIds(productIds)) {
            result.putIfAbsent(dto.productId(), dto.categoryId());
        }
        return result;
    }

    // --- Khoa/validate tham chieu ---

    private String lockUom(String merchantId, String rawCode) {
        String code = requireUnitCode(rawCode);
        // SYSTEM ACTIVE + merchant_units ACTIVE cua dung Chuoi, FOR SHARE.
        return unitOfMeasureApi.lockAndValidateSelectableUom(
                merchantId, code, false).code();
    }

    private String lockVat(String rawCode) {
        String code = trimToNull(rawCode);
        if (code == null) {
            throw err("PRODUCT_VAT_REQUIRED", HttpStatus.BAD_REQUEST);
        }
        if (code.length() > 32) {
            throw err("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        return vatClassificationApi.lockAndValidateActiveVat(
                Product.vatCodeFromLegacy(code)).code();
    }

    private String attachImage(String imageAction, String imagePublicId, Ctx ctx,
            String productId) {
        if (!"ATTACH".equals(imageAction)) {
            return null;
        }
        return mediaAssetApi.verifyAndAttach("MERCHANT", ctx.merchantId(),
                imagePublicId, "PRODUCT", productId).secureUrl();
    }

    private ProductKind resolveKind(String merchantId, ProductKind requested,
            Boolean trackInventory) {
        var capability = capabilityService.resolveForMerchant(merchantId);
        if (!capability.configured()) {
            throw err("BUSINESS_CAPABILITY_UNCONFIGURED", HttpStatus.CONFLICT,
                    "Chuỗi Kinh Doanh chưa cấu hình hoạt động kinh doanh "
                            + "bán Hàng hóa hoặc cung cấp Dịch vụ. Bổ sung "
                            + "hoạt động kinh doanh rồi thử lại.");
        }
        ProductKind kind = requested != null ? requested : capability.defaultKind();
        if (kind == null) {
            throw err("PRODUCT_KIND_REQUIRED", HttpStatus.BAD_REQUEST);
        }
        if (!capability.supports(kind)) {
            throw err(
                    "PRODUCT_KIND_NOT_ALLOWED_BY_CAPABILITY",
                    HttpStatus.BAD_REQUEST,
                    "Chuỗi Kinh Doanh đang cấu hình hoạt động "
                            + capability.activityGroupCodes()
                            + " nên chưa được tạo loại sản phẩm " + kind
                            + ". Bổ sung hoạt động kinh doanh tương ứng "
                            + "(bán Hàng hóa hoặc cung cấp Dịch vụ) rồi thử lại.");
        }
        if (kind == ProductKind.SERVICE && Boolean.TRUE.equals(trackInventory)) {
            throw err("SERVICE_INVENTORY_NOT_ALLOWED", HttpStatus.BAD_REQUEST);
        }
        return kind;
    }

    private boolean resolveTrack(ProductKind kind, Boolean requested) {
        if (kind == ProductKind.SERVICE) {
            if (Boolean.TRUE.equals(requested)) {
                throw err("SERVICE_INVENTORY_NOT_ALLOWED", HttpStatus.BAD_REQUEST);
            }
            return false;
        }
        return requested == null || requested;
    }

    private void requireGoodsForMultiUnit(Product product) {
        if ("SERVICE".equals(product.getProductKind())) {
            throw err("PRODUCT_SERVICE_MULTI_UNIT_NOT_ALLOWED", HttpStatus.CONFLICT);
        }
    }

    /** SKU de trong thi he thong tu sinh duy nhat trong Chuoi. */
    private String generateSku(String merchantId) {
        for (int attempt = 0; attempt < 20; attempt++) {
            String candidate = "SP-" + UUID.randomUUID().toString()
                    .replace("-", "").substring(0, 10)
                    .toUpperCase(Locale.ROOT);
            if (!assignments.existsSkuIgnoreCase(merchantId, candidate, null)) {
                return candidate;
            }
        }
        throw err("PRODUCT_SKU_ALREADY_EXISTS", HttpStatus.CONFLICT);
    }

    private void requireSkuBarcodeFree(String merchantId, String sku, String barcode,
            String excludeProductId, String excludeBaseCode) {
        if (sku != null && assignments.existsSkuIgnoreCase(
                merchantId, sku, excludeProductId)) {
            throw err("PRODUCT_SKU_ALREADY_EXISTS", HttpStatus.CONFLICT);
        }
        if (barcode != null && unitStore.existsActiveBarcodeExcludingUnit(
                merchantId, barcode,
                excludeProductId == null ? "" : excludeProductId,
                excludeBaseCode == null ? "" : excludeBaseCode)) {
            throw err("PRODUCT_BARCODE_ALREADY_EXISTS", HttpStatus.CONFLICT);
        }
    }

    /**
     * Vi pham rang buoc luc flush -> dung ma 409, khong 500.
     * Khong query lai repository trong catch: transaction da bi
     * PostgreSQL abort sau unique violation, query tiep se nem loi
     * khac va che mat ma 409. Chon ma theo ten constraint trong
     * cause (uk_mpa_merchant_sku / uk_mpa_merchant_source /
     * uk_puc_merchant_barcode o V5_143); khong nhan dien duoc thi
     * theo nguon goc thao tac, rieng loi integrity khong lien quan
     * SKU/barcode/adopt thi nem lai nguyen ban de lo nguyen nhan.
     */
    private BusinessException conflictFromFlush(
            DataIntegrityViolationException ex, String sku, String barcode,
            String sourceProductId) {
        String cause = String.valueOf(ex.getMostSpecificCause().getMessage())
                .toLowerCase(Locale.ROOT);
        if (cause.contains("uk_mpa_merchant_sku")) {
            return err("PRODUCT_SKU_ALREADY_EXISTS", HttpStatus.CONFLICT);
        }
        if (cause.contains("uk_mpa_merchant_source")) {
            return err("PRODUCT_ALREADY_ADOPTED", HttpStatus.CONFLICT);
        }
        if (cause.contains("uk_puc_merchant_barcode")) {
            return err("PRODUCT_BARCODE_ALREADY_EXISTS", HttpStatus.CONFLICT);
        }
        if (!cause.contains("duplicate key") && !cause.contains("unique")) {
            throw ex;
        }
        if (sourceProductId != null) {
            return err("PRODUCT_ALREADY_ADOPTED", HttpStatus.CONFLICT);
        }
        if (sku != null) {
            return err("PRODUCT_SKU_ALREADY_EXISTS", HttpStatus.CONFLICT);
        }
        if (barcode != null) {
            return err("PRODUCT_BARCODE_ALREADY_EXISTS", HttpStatus.CONFLICT);
        }
        throw ex;
    }

    private void createInitialPriceIfDeclared(Ctx ctx, String productId,
            BigDecimal initialPrice, PriceTaxBasis basis, String currencyCode) {
        if (initialPrice == null) {
            return;
        }
        pricingInitializationApi.createInitialPrice(ctx.merchantId(),
                new ProductPricingInitializationApi.CreateInitialPriceCommand(
                        productId, null, initialPrice,
                        currencyCode == null || currencyCode.isBlank()
                                ? "VND" : currencyCode.trim().toUpperCase(Locale.ROOT),
                        (basis == null ? PriceTaxBasis.INCLUSIVE_TAX : basis).name(),
                        ctx.membershipId()));
    }

    private boolean hasTransaction(String merchantId, String productId) {
        return inventoryTransactions.hasAnyTransactionForProduct(merchantId, productId)
                || orderTransactions.hasAnyTransactionForProduct(merchantId, productId);
    }

    private BigDecimal stockOnHand(String merchantId, String productId) {
        Map<String, BigDecimal> totals = inventoryLookup
                .getMerchantTotalOnHandQuantities(merchantId, List.of(productId));
        return totals == null ? null : totals.get(productId);
    }

    // --- Dong quy doi (ProductUom) ---

    private List<Map<String, Object>> unitRows(String merchantId, String productId) {
        return jdbc.queryForList("""
                SELECT selling_unit_code, base_unit_code, conversion_factor, status,
                       version, is_base, barcode, is_default_selling,
                       is_default_purchasing
                FROM product_schema.product_unit_conversions
                WHERE merchant_id = ? AND product_id = ?
                ORDER BY selling_unit_code
                """, merchantId, productId);
    }

    /** Khoa dong quy doi tang dan theo ma (thu tu ProductUom). */
    private List<Map<String, Object>> lockUnitRows(String merchantId, String productId) {
        return jdbc.queryForList("""
                SELECT selling_unit_code, base_unit_code, conversion_factor, status,
                       version, is_base, barcode, is_default_selling,
                       is_default_purchasing
                FROM product_schema.product_unit_conversions
                WHERE merchant_id = ? AND product_id = ?
                ORDER BY selling_unit_code
                FOR UPDATE
                """, merchantId, productId);
    }

    /** Segment PUT/PATCH la uomCode; UUID conversionId cu cung chap nhan. */
    private String resolveUnitCode(String merchantId, String productId,
            String segment) {
        String value = trimToNull(segment);
        if (value == null) {
            throw err("PRODUCT_UNIT_NOT_FOUND", HttpStatus.NOT_FOUND);
        }
        try {
            UUID id = UUID.fromString(value);
            List<String> codes = jdbc.queryForList("""
                    SELECT selling_unit_code FROM product_schema.product_unit_conversions
                    WHERE merchant_id = ? AND product_id = ? AND id = ?
                    """, String.class, merchantId, productId, id);
            if (!codes.isEmpty()) {
                return codes.get(0).toUpperCase(Locale.ROOT);
            }
        } catch (IllegalArgumentException ignored) {
            // Khong phai UUID: la uomCode.
        }
        return requireUnitCode(value);
    }

    private ProductUnitConversionDto findUnit(String merchantId, String productId,
            String code) {
        return unitStore.listConversions(merchantId, productId, false).stream()
                .filter(u -> u.sellingUnitCode().equalsIgnoreCase(code))
                .findFirst()
                .orElseThrow(() -> err("PRODUCT_UNIT_NOT_FOUND", HttpStatus.NOT_FOUND));
    }

    private long countActiveNonBaseUnits(String merchantId, String productId) {
        Long count = jdbc.queryForObject("""
                SELECT count(*) FROM product_schema.product_unit_conversions
                WHERE merchant_id = ? AND product_id = ?
                  AND status = 'ACTIVE' AND NOT is_base
                """, Long.class, merchantId, productId);
        return count == null ? 0 : count;
    }

    private void ensureBaseRow(Ctx ctx, Product product) {
        boolean hasBase = unitRows(ctx.merchantId(), product.getProductId()).stream()
                .anyMatch(r -> Boolean.TRUE.equals(r.get("is_base")));
        if (!hasBase && product.getBaseUomCode() != null) {
            unitStore.upsertBaseConversion(ctx.merchantId(), product.getProductId(),
                    product.getBaseUomCode(), null, ctx.membershipId());
        }
    }

    /** Dung mot mac dinh ban/nhap: thieu thi tra ve dong base ACTIVE. */
    private void ensureDefaults(String merchantId, String productId, String actorId) {
        for (String column : List.of("is_default_selling", "is_default_purchasing")) {
            jdbc.update("""
                    UPDATE product_schema.product_unit_conversions c
                    SET %s = true, version = version + 1, updated_by = ?, updated_at = now()
                    WHERE c.merchant_id = ? AND c.product_id = ? AND c.is_base
                      AND c.status = 'ACTIVE'
                      AND NOT EXISTS (SELECT 1 FROM product_schema.product_unit_conversions d
                                      WHERE d.merchant_id = c.merchant_id
                                        AND d.product_id = c.product_id
                                        AND d.status = 'ACTIVE' AND d.%s)
                    """.formatted(column, column), actorId, merchantId, productId);
        }
    }

    private void clearDefault(Ctx ctx, String productId, String column) {
        jdbc.update("""
                UPDATE product_schema.product_unit_conversions
                SET %s = false, version = version + 1, updated_by = ?, updated_at = now()
                WHERE merchant_id = ? AND product_id = ? AND %s
                """.formatted(column, column), ctx.membershipId(), ctx.merchantId(),
                productId);
    }

    /** Ngung dong mac dinh: chuyen ve thay the chi dinh hoac dong base. */
    private void transferDefault(Ctx ctx, Product product,
            List<Map<String, Object>> rows, Map<String, Object> row, String column,
            String replacementCode) {
        if (!Boolean.TRUE.equals(row.get(column))) {
            return;
        }
        String target = trimToNull(replacementCode);
        if (target == null) {
            target = rows.stream()
                    .filter(r -> Boolean.TRUE.equals(r.get("is_base")))
                    .map(r -> (String) r.get("selling_unit_code"))
                    .findFirst().orElse(product.getBaseUomCode());
        }
        String targetCode = target;
        boolean valid = rows.stream().anyMatch(r ->
                targetCode.equalsIgnoreCase((String) r.get("selling_unit_code"))
                        && "ACTIVE".equals(r.get("status"))
                        && !targetCode.equalsIgnoreCase(
                                (String) row.get("selling_unit_code")));
        if (!valid) {
            throw err("PRODUCT_UNIT_DEFAULT_REPLACEMENT_INVALID",
                    HttpStatus.BAD_REQUEST);
        }
        clearDefault(ctx, product.getProductId(), column);
        jdbc.update("""
                UPDATE product_schema.product_unit_conversions
                SET %s = true, version = version + 1, updated_by = ?, updated_at = now()
                WHERE merchant_id = ? AND product_id = ?
                  AND upper(selling_unit_code) = upper(?)
                """.formatted(column), ctx.membershipId(), ctx.merchantId(),
                product.getProductId(), targetCode);
    }

    private BigDecimal requireFactor(BigDecimal factor) {
        if (factor == null || factor.compareTo(BigDecimal.ONE) < 0) {
            throw err("PRODUCT_UNIT_FACTOR_MUST_BE_AT_LEAST_ONE",
                    HttpStatus.BAD_REQUEST);
        }
        return factor;
    }

    /** Base khong thap phan (allowFractional=false) thi he so nguyen duong. */
    private void validateFactorAgainstBase(String merchantId, String baseUomCode,
            BigDecimal factor) {
        if (baseUomCode == null) {
            return;
        }
        UnitDto base = unitOfMeasureApi.findSummariesByCodes(
                merchantId, List.of(baseUomCode)).get(baseUomCode);
        if (base != null && !base.allowFractional()
                && factor.stripTrailingZeros().scale() > 0) {
            throw err("PRODUCT_UNIT_FACTOR_MUST_BE_INTEGER",
                    HttpStatus.BAD_REQUEST);
        }
    }

    private void auditUnit(Ctx ctx, Product product, String action, String reason,
            Map<String, Object> before, Map<String, Object> after) {
        String categoryId = categoryByProduct(List.of(product.getProductId()))
                .get(product.getProductId());
        auditWriter.write(ctx.membershipId(), "CUSTOMER", ctx.type(), ctx.contextId(),
                ctx.merchantId(), action, product, categoryId, product, categoryId,
                reason, before, after);
    }

    private Map<String, Object> unitDetail(String code, BigDecimal factor,
            String barcode, boolean defSelling, boolean defPurchasing, String status) {
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("uomCode", code);
        detail.put("conversionFactor", factor == null ? "" : factor.toPlainString());
        detail.put("barcode", barcode == null ? "" : barcode);
        detail.put("isDefaultSelling", defSelling);
        detail.put("isDefaultPurchasing", defPurchasing);
        detail.put("unitStatus", status);
        return detail;
    }

    private Map<String, Object> auditDetail(String sku, String barcode, String baseUom,
            String sourceProductId) {
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("sku", sku == null ? "" : sku);
        detail.put("barcode", barcode == null ? "" : barcode);
        detail.put("baseUomCode", baseUom == null ? "" : baseUom);
        detail.put("sourceProductId", sourceProductId == null ? "" : sourceProductId);
        return detail;
    }

    private Map<String, Object> storeDetail(String storeId, Map<String, Object> row) {
        if (row.isEmpty()) {
            return Map.of("storeId", storeId);
        }
        return storeDetail(storeId, Boolean.TRUE.equals(row.get("selling_enabled")),
                Boolean.TRUE.equals(row.get("pos_visible")),
                (Integer) row.get("display_order"), (String) row.get("local_note"));
    }

    private Map<String, Object> storeDetail(String storeId, boolean selling,
            boolean posVisible, Integer displayOrder, String localNote) {
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("storeId", storeId);
        detail.put("sellingEnabled", selling);
        detail.put("posVisible", posVisible);
        detail.put("displayOrder", displayOrder == null ? "" : displayOrder);
        detail.put("localNote", localNote == null ? "" : localNote);
        return detail;
    }

    // --- Validate nho ---

    private void requireExpectedVersion(Long expected, Long current) {
        if (expected == null) {
            throw err("PRODUCT_EXPECTED_VERSION_REQUIRED", HttpStatus.BAD_REQUEST);
        }
        if (!expected.equals(current)) {
            throw err("PRODUCT_VERSION_CONFLICT", HttpStatus.CONFLICT);
        }
    }

    private String requireName(String raw) {
        String name = trimToNull(raw);
        if (name == null || name.length() > 255) {
            throw err("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        return name;
    }

    private String requireCategoryId(String raw) {
        String categoryId = trimToNull(raw);
        if (categoryId == null) {
            throw err("PRODUCT_CATEGORY_REQUIRED", HttpStatus.BAD_REQUEST);
        }
        return categoryId;
    }

    private String requireUnitCode(String raw) {
        String code = trimToNull(raw);
        if (code == null) {
            throw err("PRODUCT_BASE_UOM_REQUIRED", HttpStatus.BAD_REQUEST);
        }
        if (code.length() > 32) {
            throw err("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        return code.toUpperCase(Locale.ROOT);
    }

    private void validateSkuBarcode(String sku, String barcode) {
        if ((sku != null && sku.length() > 64)
                || (barcode != null && barcode.length() > 64)) {
            throw err("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
    }

    private void validateInitialPrice(BigDecimal price) {
        if (price != null && price.signum() <= 0) {
            throw err("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
    }

    private ProductKind parseKind(String raw) {
        try {
            return ProductKind.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw err("PRODUCT_KIND_INVALID", HttpStatus.BAD_REQUEST);
        }
    }

    private PriceTaxBasis parsePriceBasis(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return PriceTaxBasis.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw err("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
    }

    private String normalizeStatus(String raw) {
        String status = trimToNull(raw);
        if (status == null) {
            throw err("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        String normalized = status.toUpperCase(Locale.ROOT);
        if (!"ACTIVE".equals(normalized) && !"INACTIVE".equals(normalized)) {
            throw err("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        return normalized;
    }

    private String normalizeStatusFilter(String raw) {
        if (raw == null || raw.isBlank() || "ALL".equalsIgnoreCase(raw.trim())) {
            return null;
        }
        return normalizeStatus(raw);
    }

    private String normalizeKindFilter(String raw) {
        if (raw == null || raw.isBlank() || "ALL".equalsIgnoreCase(raw.trim())) {
            return null;
        }
        String kind = raw.trim().toUpperCase(Locale.ROOT);
        if (!Set.of("GOODS", "SERVICE", "UNCLASSIFIED").contains(kind)) {
            throw err("INVALID_PRODUCT_KIND_FILTER", HttpStatus.BAD_REQUEST);
        }
        return kind;
    }

    private String normalizeImageAction(String raw, String defaultAction) {
        String action = trimToNull(raw);
        if (action == null) {
            return defaultAction;
        }
        String normalized = action.toUpperCase(Locale.ROOT);
        if (!IMAGE_ACTIONS.contains(normalized)) {
            throw err("PRODUCT_IMAGE_ACTION_INVALID", HttpStatus.BAD_REQUEST);
        }
        return normalized;
    }

    private String requireImagePublicId(String imageAction, String rawPublicId) {
        String publicId = trimToNull(rawPublicId);
        if ("ATTACH".equals(imageAction) && publicId == null) {
            throw err("PRODUCT_IMAGE_PUBLIC_ID_REQUIRED", HttpStatus.BAD_REQUEST);
        }
        if (!"ATTACH".equals(imageAction) && publicId != null) {
            throw err("PRODUCT_IMAGE_ACTION_INVALID", HttpStatus.BAD_REQUEST);
        }
        return publicId;
    }

    private String optionalReason(String raw) {
        String reason = trimToNull(raw);
        if (reason != null && reason.length() > 500) {
            throw err("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        return reason;
    }

    private Product copyOf(Product product) {
        return Product.builder()
                .productId(product.getProductId())
                .initialProduct(product.getInitialProduct())
                .templateCode(product.getTemplateCode())
                .name(product.getName())
                .description(product.getDescription())
                .businessActivityCode(product.getBusinessActivityCode())
                .imageUrl(product.getImageUrl())
                .baseUomCode(product.getBaseUomCode())
                .vatClassificationCode(product.getVatClassificationCode())
                .productKind(product.getProductKind())
                .status(product.getStatus())
                .version(product.getVersion())
                .build();
    }

    private String firstNonBlank(String... values) {
        for (String value : values) {
            String trimmed = trimToNull(value);
            if (trimmed != null) {
                return trimmed;
            }
        }
        return null;
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private BusinessException err(String code, HttpStatus status) {
        return new BusinessException(code, status, code);
    }

    /**
     * Lỗi có thông điệp tiếng Việt cho người dùng: BusinessException
     * 3-arg là (message, status, errorCode) nên message phải đứng
     * trước, mã máy đọc đứng cuối (ErrorResponse.status = mã,
     * ErrorResponse.message = tiếng Việt). Không đảo thứ tự.
     */
    private BusinessException err(String code, HttpStatus status, String message) {
        return new BusinessException(message, status, code);
    }
}
