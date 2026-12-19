package com.posadvance.platform.product.internal.service;

import com.posadvance.platform.category.api.CategoryQueryApi;
import com.posadvance.platform.category.api.ProductCategoryAssignmentQueryApi;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.utils.CleanNewEntityUtils;
import com.posadvance.platform.price.api.enums.PriceTaxBasis;
import com.posadvance.platform.product.api.AtomicProductCreateApi;
import com.posadvance.platform.product.api.ProductType;
import com.posadvance.platform.product.api.UnitOfMeasureApi;
import com.posadvance.platform.product.api.UnitOfMeasureApi.ProductUnitConversionDto;
import com.posadvance.platform.product.api.UnitOfMeasureApi.UnitDto;
import com.posadvance.platform.product.api.enums.ProductKind;
import com.posadvance.platform.product.api.enums.VatClassification;
import com.posadvance.platform.product.internal.entity.MerchantProductAssignment;
import com.posadvance.platform.product.internal.entity.Product;
import com.posadvance.platform.product.internal.repository.MerchantProductAssignmentRepository;
import com.posadvance.platform.product.internal.repository.ProductRepository;
import com.posadvance.platform.product.internal.uom.UnitOfMeasureStore;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Dịch vụ quản trị Product mở rộng cho CP-02:
 * - Tìm kiếm/lọc Product (GOODS / SERVICE / UNCLASSIFIED, Category, Status,
 * SKU/barcode).
 * - Chi tiết Product kèm quy đổi đơn vị và thông tin dependency.
 * - Phân loại sản phẩm lịch sử & kiểm soát thay đổi ProductKind/BaseUnit an
 * toàn (fail-closed khi có dependency).
 * - Tiếp nhận System Product Template sang Merchant trong một transaction
 * nguyên tử.
 */
@Service
@RequiredArgsConstructor
public class ProductManagementService {

    private final ProductRepository productRepository;
    private final MerchantProductAssignmentRepository assignmentRepository;
    private final ProductCategoryAssignmentQueryApi categoryAssignmentQueryApi;
    private final CategoryQueryApi categoryQueryApi;
    private final AtomicProductCreateApi atomicProductCreateApi;
    private final ProductCapabilityService capabilityService;
    private final UnitOfMeasureApi unitOfMeasureApi;
    private final UnitOfMeasureStore unitStore;
    private final CurrentActorContextProvider actorProvider;
    private final JdbcTemplate jdbc;

    public record ProductListItemDto(
            String productId,
            String name,
            String description,
            String sku,
            String barcode,
            String unitCode,
            String unitDisplayName,
            String unitSymbol,
            boolean unitCanonical,
            String categoryId,
            String categoryName,
            String productKind,
            boolean trackInventory,
            String vatClassification,
            String status,
            String sourceTemplateId,
            long conversionCount,
            LocalDateTime updatedAt) {
    }

    public record PagedProducts(List<ProductListItemDto> content, long totalElements, int page, int size) {
    }

    public record ProductDetailDto(
            String productId,
            String name,
            String description,
            String sku,
            String barcode,
            String unitCode,
            String unitDisplayName,
            String unitSymbol,
            boolean unitCanonical,
            String categoryId,
            String categoryName,
            String productKind,
            boolean trackInventory,
            String vatClassification,
            String status,
            String sourceTemplateId,
            UnitOfMeasureStore.ProductDependencyCounts dependencies,
            List<ProductUnitConversionDto> conversions,
            LocalDateTime createdAt,
            LocalDateTime updatedAt,
            Long version) {
    }

    public record SystemProductTemplateDto(
            String templateId,
            String name,
            String description,
            String sku,
            String barcode,
            String unitCode,
            String unitDisplayName,
            String unitSymbol,
            String categoryId,
            String categoryName,
            String productKind,
            String vatClassification,
            String status,
            boolean alreadyAdopted) {
    }

    public record AdoptTemplateCommand(
            String categoryId,
            ProductKind productKind,
            Boolean trackInventory,
            VatClassification vatClassification,
            BigDecimal initialPrice,
            PriceTaxBasis priceTaxBasis,
            String currencyCode,
            String sku,
            String barcode,
            String unitCode) {
    }

    public record UpdateProductWithKindCommand(
            String name,
            String description,
            String sku,
            String barcode,
            String unitCode,
            String status,
            ProductKind productKind,
            Boolean trackInventory,
            ProductType productType) {
        public UpdateProductWithKindCommand(String name, String description, String sku,
                String barcode, String unitCode, String status, ProductKind productKind,
                Boolean trackInventory) {
            this(name, description, sku, barcode, unitCode, status, productKind, trackInventory, null);
        }
    }

    // --- 1. Danh sách & bộ lọc Product ---

    @Transactional(readOnly = true)
    public PagedProducts searchProducts(
            String keyword, String categoryId, String status, String productKind,
            String storeId, int page, int size) {
        CurrentActorContext actor = requireMerchantContext();
        String merchantId = actor.merchantId().trim();
        int validPage = Math.max(0, page);
        int validSize = Math.min(Math.max(1, size), 100);

        StringBuilder where = new StringBuilder("""
                FROM product_schema.products p
                JOIN product_schema.merchant_product_assignment mpa
                  ON mpa.product_id = p.product_id AND mpa.merchant_id = ?
                LEFT JOIN product_schema.units_of_measure u
                  ON u.code = upper(p.base_uom_code)
                WHERE 1=1
                """);
        List<Object> params = new ArrayList<>();
        params.add(merchantId);

        if (status != null && !status.isBlank() && !"ALL".equalsIgnoreCase(status.trim())) {
            where.append(" AND p.status = ?");
            params.add(status.trim().toUpperCase(Locale.ROOT));
        }
        if (categoryId != null && !categoryId.isBlank() && !"ALL".equalsIgnoreCase(categoryId.trim())) {
            // Đường đọc danh sách: validate phạm vi không khóa là đủ
            // (khóa FOR SHARE chỉ ở tạo/sửa/adopt, Commit 2a).
            categoryQueryApi.validateCategoryAccess(categoryId.trim(), merchantId);
            // GET /api/v1/products?categoryId= lọc trên assignment
            // canonical ProductCategoryAssignment qua Projection API của
            // Category (Commit 2a xác nhận: không đọc mirror
            // merchant_products.category_id, không secondaryCategoryIds);
            // count tổng và trang dùng cùng where/params bên dưới nên
            // phân trang/tổng số nhất quán cho modal Phương án C.
            // Ranh giới module: không join schema Category trong SQL Product.
            List<String> categoryProductIds = categoryAssignmentQueryApi.getByCategoryId(categoryId.trim())
                    .stream().map(a -> a.productId()).distinct().toList();
            if (categoryProductIds.isEmpty()) {
                where.append(" AND 1=0");
            } else {
                where.append(" AND p.product_id IN (")
                        .append("?,".repeat(categoryProductIds.size()).replaceAll(",$", ""))
                        .append(")");
                params.addAll(categoryProductIds);
            }
        }
        if (productKind != null && !productKind.isBlank() && !"ALL".equalsIgnoreCase(productKind.trim())) {
            String normalizedKind = productKind.trim().toUpperCase(Locale.ROOT);
            if ("UNCLASSIFIED".equals(normalizedKind) || "NULL".equals(normalizedKind)) {
                where.append(" AND p.product_kind IS NULL");
            } else if ("GOODS".equals(normalizedKind) || "SERVICE".equals(normalizedKind)) {
                where.append(" AND p.product_kind = ?");
                params.add(normalizedKind);
            } else {
                throw new BusinessException("INVALID_PRODUCT_KIND_FILTER", HttpStatus.BAD_REQUEST);
            }
        }
        if (keyword != null && !keyword.isBlank()) {
            String like = "%" + keyword.trim().toLowerCase(Locale.ROOT)
                    .replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
            where.append(
                    " AND (lower(p.name) LIKE ? ESCAPE '\\' OR lower(COALESCE(mpa.sku, '')) LIKE ? ESCAPE '\\' OR EXISTS (SELECT 1 FROM product_schema.product_unit_conversions bc WHERE bc.product_id = p.product_id AND bc.is_base AND lower(COALESCE(bc.barcode, '')) LIKE ? ESCAPE '\\'))");
            params.add(like);
            params.add(like);
            params.add(like);
        }

        Long total = jdbc.queryForObject("SELECT count(*) " + where, Long.class, params.toArray());
        long totalElements = total == null ? 0L : total;

        // Thu tu tham so JDBC theo vi tri xuat hien: conv_count (?) trong
        // SELECT truoc cac ? cua WHERE, roi LIMIT/OFFSET.
        List<Object> selectParams = new ArrayList<>();
        selectParams.add(merchantId);
        selectParams.addAll(params);
        selectParams.add(validSize);
        selectParams.add(validPage * validSize);

        String selectSql = """
                SELECT p.product_id, p.name, p.description, mpa.sku,
                       (SELECT bc.barcode FROM product_schema.product_unit_conversions bc
                        WHERE bc.product_id = p.product_id AND bc.is_base) AS barcode,
                       p.base_uom_code AS unit_code,
                       u.display_name AS unit_display_name, u.symbol AS unit_symbol,
                       (u.code IS NOT NULL) AS unit_canonical,
                       NULL AS category_id, NULL AS category_name, p.product_kind,
                       COALESCE(mpa.track_inventory, true) AS track_inventory,
                       p.vat_classification_code, p.status, mpa.source_product_id, p.updated_at,
                       (SELECT count(*) FROM product_schema.product_unit_conversions puc
                        WHERE puc.merchant_id = ? AND puc.product_id = p.product_id AND puc.status = 'ACTIVE' AND NOT puc.is_base) AS conv_count
                """
                + where + " ORDER BY p.name ASC, p.product_id ASC LIMIT ? OFFSET ?";

        List<ProductListItemDto> items = jdbc.query(selectSql, (rs, rowNum) -> new ProductListItemDto(
                rs.getString("product_id"),
                rs.getString("name"),
                rs.getString("description"),
                rs.getString("sku"),
                rs.getString("barcode"),
                rs.getString("unit_code"),
                rs.getString("unit_display_name"),
                rs.getString("unit_symbol"),
                rs.getBoolean("unit_canonical"),
                rs.getString("category_id"),
                rs.getString("category_name"),
                rs.getString("product_kind"),
                rs.getBoolean("track_inventory"),
                Product.legacyFromVatCode(rs.getString("vat_classification_code")),
                rs.getString("status"),
                rs.getString("source_product_id"),
                rs.getLong("conv_count"),
                rs.getTimestamp("updated_at") == null ? null : rs.getTimestamp("updated_at").toLocalDateTime()),
                selectParams.toArray());

        return new PagedProducts(enrichCategories(items), totalElements, validPage, validSize);
    }

    // --- 2. Chi tiết Product ---

    @Transactional(readOnly = true)
    public ProductDetailDto getProductDetail(String productId) {
        CurrentActorContext actor = requireMerchantContext();
        String merchantId = actor.merchantId().trim();
        Product product = productRepository.findByProductId(productId.trim())
                .orElseThrow(() -> new BusinessException("PRODUCT_NOT_FOUND", HttpStatus.NOT_FOUND));
        MerchantProductAssignment assignment = assignmentRepository
                .findByMerchantIdAndProductId(merchantId, product.getProductId())
                .orElseThrow(() -> new BusinessException("PRODUCT_NOT_FOUND", HttpStatus.NOT_FOUND));

        var cats = categoryAssignmentQueryApi.getByProductIds(List.of(product.getProductId()));
        String categoryId = cats.isEmpty() ? null : cats.getFirst().categoryId();
        String categoryName = categoryId == null ? null
                : categoryQueryApi.getCategoryNames(List.of(categoryId)).get(categoryId);

        Optional<UnitDto> unitOpt = unitOfMeasureApi.findUnit(product.getBaseUomCode());
        var deps = unitStore.productDependencies(merchantId, product.getProductId());
        var conversions = unitStore.listConversions(merchantId, product.getProductId(), false);

        return new ProductDetailDto(
                product.getProductId(),
                product.getName(),
                product.getDescription(),
                assignment.getSku(),
                unitStore.findBaseBarcode(merchantId, product.getProductId()),
                product.getBaseUomCode(),
                unitOpt.map(UnitDto::displayName).orElse(null),
                unitOpt.map(UnitDto::symbol).orElse(null),
                unitOpt.isPresent(),
                categoryId,
                categoryName,
                product.getProductKind(),
                Boolean.TRUE.equals(assignment.getTrackInventory()),
                product.getVatClassification(),
                product.getStatus(),
                assignment.getSourceProductId(),
                deps,
                conversions,
                product.getCreatedAt(),
                product.getUpdatedAt(),
                product.getVersion());
    }

    // --- 3. Sửa Product & Phân loại sản phẩm lịch sử (Reclassification Guard) ---

    @Transactional(rollbackFor = Exception.class)
    public ProductDetailDto updateProduct(String productId, UpdateProductWithKindCommand cmd) {
        if (productId == null || productId.isBlank() || cmd == null) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        CurrentActorContext actor = requireMerchantWriteActor();
        String merchantId = actor.merchantId().trim();
        Product product = productRepository.findByProductId(productId.trim())
                .orElseThrow(() -> new BusinessException("PRODUCT_NOT_FOUND", HttpStatus.NOT_FOUND));
        MerchantProductAssignment assignment = assignmentRepository
                .findByMerchantIdAndProductId(merchantId, product.getProductId())
                .orElseThrow(() -> new BusinessException("PRODUCT_NOT_FOUND", HttpStatus.NOT_FOUND));

        // Base UOM cố định tại thời điểm tạo (DEC-07); không cho đổi đơn vị gốc nếu gửi
        // khác giá trị hiện hành.
        String requestedUnit = CleanNewEntityUtils.cleanField(cmd.unitCode());
        if (requestedUnit != null && !requestedUnit.equalsIgnoreCase(product.getBaseUomCode())) {
            throw new BusinessException("BASE_UNIT_CHANGE_NOT_ALLOWED", HttpStatus.CONFLICT);
        }

        UnitOfMeasureStore.ProductDependencyCounts deps = unitStore.productDependencies(merchantId,
                product.getProductId());
        ProductKind existingKind = (product.getProductKind() == null || product.getProductKind().isBlank())
                ? null
                : ProductKind.valueOf(product.getProductKind().trim().toUpperCase(Locale.ROOT));
        ProductKind targetKind = cmd.productKind() != null ? cmd.productKind() : existingKind;

        // Phân loại sản phẩm lịch sử hoặc đổi ProductKind phải tôn trọng capability và
        // dependency.
        if (cmd.productKind() != null && cmd.productKind() != existingKind) {
            var cap = capabilityService.resolveForMerchant(merchantId);
            if (!cap.supports(cmd.productKind())) {
                throw new BusinessException("PRODUCT_KIND_NOT_ALLOWED_BY_CAPABILITY", HttpStatus.BAD_REQUEST);
            }
            // Nếu đã có lịch sử Order / Inventory / ServiceTask thì chặn đổi loại
            // (fail-closed);
            // riêng sản phẩm lịch sử NULL chưa có phân loại: chỉ cho gán GOODS nếu đã có
            // inventory, chặn gán SERVICE khi đang có tồn kho.
            if (existingKind != null && deps.hasAny()) {
                throw new BusinessException("PRODUCT_RECLASSIFICATION_BLOCKED", HttpStatus.CONFLICT);
            }
            if (cmd.productKind() == ProductKind.SERVICE && deps.inventoryCount() > 0) {
                throw new BusinessException("SERVICE_INVENTORY_DEPENDENCY_BLOCKED", HttpStatus.CONFLICT);
            }
            product.setProductKind(cmd.productKind().name());
        }

        boolean effectiveTrack = cmd.trackInventory() != null
                ? cmd.trackInventory()
                : (cmd.productKind() == ProductKind.SERVICE ? false
                        : Boolean.TRUE.equals(assignment.getTrackInventory()));

        if (targetKind == ProductKind.SERVICE && effectiveTrack) {
            throw new BusinessException("SERVICE_INVENTORY_NOT_ALLOWED", HttpStatus.BAD_REQUEST);
        }
        if (cmd.trackInventory() != null && !cmd.trackInventory().equals(assignment.getTrackInventory())) {
            if (deps.inventoryCount() > 0) {
                throw new BusinessException("TRACK_INVENTORY_CHANGE_BLOCKED", HttpStatus.CONFLICT);
            }
            assignment.setTrackInventory(effectiveTrack);
            assignment.setUpdatedBy(actor.membershipId());
            assignmentRepository.save(assignment);
        } else if (targetKind == ProductKind.SERVICE && Boolean.TRUE.equals(assignment.getTrackInventory())) {
            assignment.setTrackInventory(false);
            assignment.setUpdatedBy(actor.membershipId());
            assignmentRepository.save(assignment);
        }

        String currentBarcode = unitStore.findBaseBarcode(merchantId, product.getProductId());
        String newSku = CleanNewEntityUtils.checkFieldUpdate(cmd.sku(), assignment.getSku());
        String newBarcode = CleanNewEntityUtils.checkFieldUpdate(cmd.barcode(), currentBarcode);
        requireSkuBarcodeUnique(merchantId, product.getProductId(), newSku, newBarcode);

        product.setName(CleanNewEntityUtils.checkFieldUpdate(cmd.name(), product.getName()));
        product.setDescription(CleanNewEntityUtils.checkFieldUpdate(cmd.description(), product.getDescription()));
        assignment.setSku(newSku);
        assignment.setUpdatedBy(actor.membershipId());
        assignmentRepository.save(assignment);
        if (newBarcode == null ? currentBarcode != null : !newBarcode.equals(currentBarcode)) {
            if (unitStore.updateBaseBarcode(merchantId, product.getProductId(),
                    newBarcode, actor.membershipId()) == 0
                    && product.getBaseUomCode() != null) {
                unitStore.upsertBaseConversion(merchantId, product.getProductId(),
                        product.getBaseUomCode(), newBarcode, actor.membershipId());
            }
        }
        product.setStatus(ProductCatalogPolicy.normalizeStatusForWrite(cmd.status(), product.getStatus()));
        if (cmd.productType() != null) {
            jdbc.update("UPDATE product_schema.products SET product_type = ? WHERE product_id = ?",
                    cmd.productType().name(), product.getProductId());
            jdbc.update("UPDATE product_schema.merchant_products SET product_type = ? WHERE product_id = ? AND merchant_id = ?",
                    cmd.productType().name(), product.getProductId(), merchantId);
        }
        productRepository.save(product);

        return getProductDetail(product.getProductId());
    }

    // --- 4. System Product Template Listing & Atomic Adoption ---

    @Transactional(readOnly = true)
    public List<SystemProductTemplateDto> listSystemTemplates(String keyword) {
        CurrentActorContext actor = requireMerchantContext();
        String merchantId = actor.merchantId().trim();
        StringBuilder sql = new StringBuilder("""
                SELECT p.product_id, p.name, p.description, NULL AS sku, NULL AS barcode,
                       p.base_uom_code AS unit_code,
                       u.display_name AS unit_display_name, u.symbol AS unit_symbol,
                       NULL AS category_id, NULL AS category_name, p.product_kind,
                       p.vat_classification_code, p.status,
                       EXISTS (
                           SELECT 1 FROM product_schema.merchant_product_assignment mpa
                           WHERE mpa.merchant_id = ?
                             AND mpa.source_product_id = p.product_id
                       ) AS already_adopted
                FROM product_schema.products p
                LEFT JOIN product_schema.units_of_measure u ON u.code = upper(p.base_uom_code)
                WHERE p.status = 'ACTIVE' AND p.initial_product = true
                """);
        List<Object> params = new ArrayList<>();
        params.add(merchantId);
        if (keyword != null && !keyword.isBlank()) {
            String like = "%" + keyword.trim().toLowerCase(Locale.ROOT)
                    .replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
            sql.append(" AND (lower(p.name) LIKE ? ESCAPE '\\' OR lower(COALESCE(p.template_code, '')) LIKE ? ESCAPE '\\')");
            params.add(like);
            params.add(like);
        }
        sql.append(" ORDER BY p.name ASC LIMIT 100");
        List<SystemProductTemplateDto> templates = jdbc.query(sql.toString(), (rs, rowNum) -> new SystemProductTemplateDto(
                rs.getString("product_id"),
                rs.getString("name"),
                rs.getString("description"),
                rs.getString("sku"),
                rs.getString("barcode"),
                rs.getString("unit_code"),
                rs.getString("unit_display_name"),
                rs.getString("unit_symbol"),
                rs.getString("category_id"),
                rs.getString("category_name"),
                rs.getString("product_kind"),
                Product.legacyFromVatCode(rs.getString("vat_classification_code")),
                rs.getString("status"),
                rs.getBoolean("already_adopted")), params.toArray());
        Map<String, String[]> catByProduct = categoryProjection(
                templates.stream().map(SystemProductTemplateDto::templateId).toList());
        return templates.stream().map(t -> {
            String[] c = catByProduct.get(t.templateId());
            return c == null ? t : new SystemProductTemplateDto(t.templateId(), t.name(), t.description(),
                    t.sku(), t.barcode(), t.unitCode(), t.unitDisplayName(), t.unitSymbol(), c[0], c[1],
                    t.productKind(), t.vatClassification(), t.status(), t.alreadyAdopted());
        }).toList();
    }

    @Transactional(rollbackFor = Exception.class)
    public AtomicProductCreateApi.Result adoptSystemTemplate(String templateId, AdoptTemplateCommand cmd) {
        if (templateId == null || templateId.isBlank() || cmd == null) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        CurrentActorContext actor = requireMerchantWriteActor();
        String merchantId = actor.merchantId().trim();

        Product template = productRepository.findByProductId(templateId.trim())
                .orElseThrow(() -> new BusinessException("TEMPLATE_NOT_FOUND", HttpStatus.NOT_FOUND));
        // Template SYSTEM không thuộc Merchant nào; cấm adopt Product của Merchant
        // khác.
        if (!template.isTemplate() || !"ACTIVE".equalsIgnoreCase(template.getStatus())) {
            throw new BusinessException("TEMPLATE_NOT_FOUND", HttpStatus.NOT_FOUND);
        }

        var capability = capabilityService.resolveForMerchant(merchantId);
        if (!capability.configured()) {
            throw new BusinessException("BUSINESS_CAPABILITY_UNCONFIGURED", HttpStatus.CONFLICT);
        }

        // Xác định ProductKind hợp lệ mà KHÔNG sửa bản ghi template SYSTEM gốc.
        ProductKind resolvedKind;
        if (template.getProductKind() != null && !template.getProductKind().isBlank()) {
            resolvedKind = ProductKind.valueOf(template.getProductKind().trim().toUpperCase(Locale.ROOT));
            if (!capability.supports(resolvedKind)) {
                throw new BusinessException("TEMPLATE_KIND_INCOMPATIBLE_WITH_CAPABILITY", HttpStatus.CONFLICT);
            }
            if (cmd.productKind() != null && cmd.productKind() != resolvedKind) {
                throw new BusinessException("TEMPLATE_KIND_IMMUTABLE", HttpStatus.BAD_REQUEST);
            }
        } else {
            if (cmd.productKind() != null) {
                resolvedKind = cmd.productKind();
            } else if (capability.defaultKind() != null) {
                resolvedKind = capability.defaultKind();
            } else {
                throw new BusinessException("PRODUCT_KIND_REQUIRED", HttpStatus.BAD_REQUEST);
            }
            if (!capability.supports(resolvedKind)) {
                throw new BusinessException("PRODUCT_KIND_NOT_ALLOWED_BY_CAPABILITY", HttpStatus.BAD_REQUEST);
            }
        }

        boolean trackInventory = cmd.trackInventory() != null
                ? cmd.trackInventory()
                : resolvedKind == ProductKind.GOODS;
        if (resolvedKind == ProductKind.SERVICE && trackInventory) {
            throw new BusinessException("SERVICE_INVENTORY_NOT_ALLOWED", HttpStatus.BAD_REQUEST);
        }

        String categoryId = (cmd.categoryId() != null && !cmd.categoryId().isBlank())
                ? cmd.categoryId().trim()
                : categoryAssignmentQueryApi.getByProductIds(List.of(template.getProductId()))
                        .stream().findFirst().map(c -> c.categoryId()).orElse(null);
        if (categoryId == null || categoryId.isBlank()) {
            throw new BusinessException("PRODUCT_CATEGORY_NOT_CONFIGURED", HttpStatus.BAD_REQUEST);
        }

        VatClassification vat = cmd.vatClassification() != null
                ? cmd.vatClassification()
                : (template.getVatClassification() == null || template.getVatClassification().isBlank()
                        ? null
                        : VatClassification.valueOf(template.getVatClassification()));
        if (vat == null) {
            throw new BusinessException("PRODUCT_VAT_NOT_CONFIGURED", HttpStatus.BAD_REQUEST);
        }

        String unitCode = (cmd.unitCode() != null && !cmd.unitCode().isBlank())
                ? cmd.unitCode().trim()
                : template.getBaseUomCode();

        // Tạo bản sao thuộc Merchant nguyên tử (Product + Assignment + Category +
        // InitialPrice).
        AtomicProductCreateApi.Result created = atomicProductCreateApi.create(new AtomicProductCreateApi.Command(
                template.getName(),
                template.getDescription(),
                cmd.sku(),
                cmd.barcode(),
                unitCode,
                categoryId,
                trackInventory,
                vat,
                cmd.initialPrice(),
                cmd.priceTaxBasis(),
                cmd.currencyCode(),
                resolvedKind, null, template.getProductId()));
        return created;
    }

    // Projection Category cho một trang Product: 2 batch query qua API của Category
    // (assignment theo product + tên theo category), tránh N+1 và join xuyên schema.
    private Map<String, String[]> categoryProjection(List<String> productIds) {
        if (productIds.isEmpty()) return Map.of();
        var assignments = categoryAssignmentQueryApi.getByProductIds(productIds);
        Map<String, String> names = categoryQueryApi.getCategoryNames(
                assignments.stream().map(a -> a.categoryId()).distinct().toList());
        return assignments.stream().collect(Collectors.toMap(a -> a.productId(),
                a -> new String[] { a.categoryId(), names.get(a.categoryId()) }, (a, b) -> a));
    }

    private List<ProductListItemDto> enrichCategories(List<ProductListItemDto> items) {
        Map<String, String[]> catByProduct = categoryProjection(
                items.stream().map(ProductListItemDto::productId).toList());
        return items.stream().map(i -> {
            String[] c = catByProduct.get(i.productId());
            return c == null ? i : new ProductListItemDto(i.productId(), i.name(), i.description(), i.sku(),
                    i.barcode(), i.unitCode(), i.unitDisplayName(), i.unitSymbol(), i.unitCanonical(), c[0], c[1],
                    i.productKind(), i.trackInventory(), i.vatClassification(), i.status(), i.sourceTemplateId(),
                    i.conversionCount(), i.updatedAt());
        }).toList();
    }

    private CurrentActorContext requireMerchantContext() {
        CurrentActorContext actor = actorProvider.current();
        if (actor == null || actor.merchantId() == null || actor.merchantId().isBlank()) {
            throw new BusinessException("PRODUCT_ACCESS_DENIED", HttpStatus.FORBIDDEN);
        }
        return actor;
    }

    private CurrentActorContext requireMerchantWriteActor() {
        CurrentActorContext actor = requireMerchantContext();
        if (actor.membershipId() == null || actor.membershipId().isBlank()
                || "STORE".equals(actor.membershipScope())) {
            throw new BusinessException("PRODUCT_ACCESS_DENIED", HttpStatus.FORBIDDEN);
        }
        return actor;
    }

    private void requireSkuBarcodeUnique(String merchantId, String productId, String sku, String barcode) {
        if (sku != null && assignmentRepository.findByMerchantId(merchantId).stream()
                .filter(a -> !a.getProductId().equals(productId))
                .anyMatch(a -> sku.equalsIgnoreCase(a.getSku()))) {
            throw new BusinessException("PRODUCT_SKU_ALREADY_EXISTS", HttpStatus.CONFLICT);
        }
        if (barcode != null && unitStore.existsActiveBarcode(merchantId, barcode, productId)) {
            throw new BusinessException("PRODUCT_BARCODE_ALREADY_EXISTS", HttpStatus.CONFLICT);
        }
    }
}
