package com.posadvance.platform.product.internal.system;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.posadvance.platform.category.api.CategoryQueryApi;
import com.posadvance.platform.category.api.ProductCategoryAssignmentQueryApi;
import com.posadvance.platform.category.api.ProductCategoryAssignmentWriteApi;
import com.posadvance.platform.category.api.dto.CategorySummaryView;
import com.posadvance.platform.category.api.dto.ProductCategoryDto;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.context.MembershipDomain;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.media.api.MediaAssetApi;
import com.posadvance.platform.product.api.ProductCatalogQueryApi;
import com.posadvance.platform.product.api.UnitOfMeasureApi;
import com.posadvance.platform.product.api.UnitOfMeasureApi.UnitDto;
import com.posadvance.platform.product.api.VatClassificationApi;
import com.posadvance.platform.product.api.VatClassificationApi.VatSummaryView;
import com.posadvance.platform.product.api.enums.ProductKind;
import com.posadvance.platform.product.internal.entity.Product;
import com.posadvance.platform.product.internal.repository.MerchantProductAssignmentRepository;
import com.posadvance.platform.product.internal.repository.ProductRepository;
import com.posadvance.platform.product.internal.service.ProductAuditWriter;

import lombok.RequiredArgsConstructor;

/**
 * Backend System Product (Dot 3B Commit 2b, ke hoach muc 5.4/6/7):
 * CRUD mau SYSTEM tren bang products hop nhat (initial_product=true).
 * Actor mien SYSTEM da duoc provider xac minh; permission
 * SYSTEM_PRODUCT_READ/MANAGE chot o @RequirePermission tren controller,
 * service chot lai actor SYSTEM fail-closed. San pham Merchant tra 404
 * anti-enumeration moi duong doc/ghi, khong lo ton tai.
 *
 * Tao mau: template_code SYS_ bat buoc bat bien, Category SYSTEM bat
 * buoc, baseUom/vat/kind tuy chon nhung khai thi phai SYSTEM/ACTIVE/
 * hieu luc. Anh ba trang thai imageAction ATTACH/KEEP/REMOVE, mien
 * SYSTEM; ATTACH sinh productId truoc verifyAndAttach. Thu tu khoa
 * toan cuc Category -> UOM -> VAT -> MediaAsset -> Product ->
 * assignment, FOR SHARE Category/UOM/VAT. Reason bat buoc 1..500 moi
 * mutation, expectedVersion thieu 400 lech 409, audit
 * product_change_audit cung transaction. Ngung mau khong cascade ban
 * sao Merchant, luot adopt chi thong tin tong hop khong chan 409.
 */
@Service
@RequiredArgsConstructor
public class SystemProductService {

    private static final Set<String> IMAGE_ACTIONS = Set.of("ATTACH", "KEEP", "REMOVE");

    private final ProductRepository products;
    private final MerchantProductAssignmentRepository assignments;
    private final CategoryQueryApi categoryQueryApi;
    private final ProductCategoryAssignmentQueryApi categoryAssignmentQueryApi;
    private final ProductCategoryAssignmentWriteApi categoryAssignmentWriteApi;
    private final UnitOfMeasureApi unitOfMeasureApi;
    private final VatClassificationApi vatClassificationApi;
    private final MediaAssetApi mediaAssetApi;
    private final ProductCatalogQueryApi productCatalogQueryApi;
    private final CurrentActorContextProvider actorProvider;
    private final ProductAuditWriter auditWriter;

    /** Anh ba trang thai: ATTACH kem imagePublicId, KEEP giu anh cu
     *  (imageSecureUrl client gui bi bo qua, chi doc), REMOVE go anh. */
    public record UpsertSystemProductRequest(
            String templateCode,
            String name,
            String description,
            String businessActivityCode,
            String categoryId,
            String baseUomCode,
            String vatClassificationCode,
            String productKind,
            String imageAction,
            String imagePublicId,
            String imageSecureUrl,
            Long expectedVersion,
            String reason) {
    }

    public record SystemProductView(
            String productId,
            String templateCode,
            String name,
            String description,
            String businessActivityCode,
            String imageUrl,
            String categoryId,
            String categoryCode,
            String categoryName,
            String baseUomCode,
            String baseUomName,
            String vatClassificationCode,
            String vatClassificationName,
            String productKind,
            String status,
            Long version,
            long adoptionCount,
            long activeAdoptionCount,
            LocalDateTime createdAt,
            LocalDateTime updatedAt) {
    }

    public record PagedSystemProducts(
            List<SystemProductView> content, long totalElements, int page, int size) {
    }

    /** Phu thuoc tong hop, khong merchantId/tenant nao. */
    public record SystemProductDependencies(
            String productId,
            long adoptionCount,
            long activeAdoptionCount,
            long conversionCount,
            long storeSettingCount,
            long totalCount,
            boolean inUse) {
    }

    /** Luot adopt tong hop, khong lo Merchant nao da adopt. */
    public record SystemProductAdoptions(
            String productId,
            long adoptionCount,
            long activeAdoptionCount,
            long inactiveAdoptionCount) {
    }

    @Transactional(readOnly = true)
    public PagedSystemProducts list(String keyword, String status,
            String businessActivityCode, int page, int size) {
        requireSystemActor();
        String normalizedStatus = normalizeStatusFilter(status);
        String normalizedKeyword = keyword == null || keyword.isBlank()
                ? null : keyword.trim().toLowerCase(Locale.ROOT);
        int validPage = Math.max(0, page);
        int validSize = Math.min(Math.max(1, size), 100);
        Page<Product> result = products.searchSystemTemplates(
                normalizedKeyword, normalizedStatus,
                trimToNull(businessActivityCode),
                PageRequest.of(validPage, validSize));
        return new PagedSystemProducts(toViews(result.getContent()),
                result.getTotalElements(), validPage, validSize);
    }

    @Transactional(readOnly = true)
    public SystemProductView detail(String productId) {
        requireSystemActor();
        return toViews(List.of(requireTemplate(productId))).get(0);
    }

    @Transactional
    public SystemProductView create(UpsertSystemProductRequest request) {
        CurrentActorContext actor = requireSystemActor();
        if (request == null) {
            throw err("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        String reason = requireReason(request.reason());
        String rawTemplateCode = trimToNull(request.templateCode());
        String templateCode = rawTemplateCode == null ? null
                : rawTemplateCode.toUpperCase(Locale.ROOT);
        if (templateCode == null) {
            throw err("PRODUCT_TEMPLATE_CODE_REQUIRED", HttpStatus.BAD_REQUEST);
        }
        if (templateCode.length() > 64
                || !templateCode.toUpperCase(Locale.ROOT).startsWith("SYS_")) {
            throw err("PRODUCT_TEMPLATE_CODE_SYS_PREFIX_REQUIRED", HttpStatus.BAD_REQUEST);
        }
        String name = requireName(request.name());
        String categoryId = requireCategoryId(request.categoryId());
        String kind = normalizeKind(request.productKind());
        String imageAction = normalizeImageAction(request.imageAction(), "REMOVE");
        if ("KEEP".equals(imageAction)) {
            // Tao moi khong co anh cu de giu; khong nhan URL client tu gui.
            throw err("PRODUCT_IMAGE_KEEP_NOT_ALLOWED_ON_CREATE", HttpStatus.BAD_REQUEST);
        }
        String imagePublicId = requireImagePublicId(imageAction, request.imagePublicId());
        validateLengths(request);
        if (products.existsSystemTemplateCodeIgnoreCase(templateCode)) {
            throw err("PRODUCT_TEMPLATE_CODE_ALREADY_EXISTS", HttpStatus.CONFLICT);
        }

        // Sinh productId truoc ATTACH; thu tu khoa Category -> UOM ->
        // VAT -> MediaAsset -> Product -> assignment.
        String productId = UUID.randomUUID().toString();
        categoryQueryApi.lockAndValidateSystemCategory(categoryId);
        String baseUomCode = lockUomIfDeclared(request.baseUomCode());
        String vatCode = lockVatIfDeclared(request.vatClassificationCode());
        String imageUrl = attachImageIfRequested(imageAction, imagePublicId, productId);

        Product saved;
        try {
            saved = products.saveAndFlush(Product.builder()
                    .productId(productId)
                    .initialProduct(true)
                    .templateCode(templateCode)
                    .name(name)
                    .description(trimToNull(request.description()))
                    .businessActivityCode(trimToNull(request.businessActivityCode()))
                    .imageUrl(imageUrl)
                    .baseUomCode(baseUomCode)
                    .vatClassificationCode(vatCode)
                    .productKind(kind)
                    .status("ACTIVE")
                    .build());
        } catch (DataIntegrityViolationException ex) {
            // Chi gan nhan trung ma khi dung partial unique
            // uk_products_template_code; loi CHECK/cot khac khong duoc
            // ngu trang thanh 409 trung ma (UAT 3B SYS_01TEST).
            // Khong query lai trong transaction da abort sau unique
            // violation: query do tu nem loi va che mat ma 409.
            String cause = String.valueOf(ex.getMostSpecificCause().getMessage());
            if (cause.contains("uk_products_template_code")) {
                throw err("PRODUCT_TEMPLATE_CODE_ALREADY_EXISTS",
                        HttpStatus.CONFLICT);
            }
            throw ex;
        }
        categoryAssignmentWriteApi.upsertSystemProductCategory(productId, categoryId);
        auditWriter.write(actor.membershipId(), "SYSTEM", "SYSTEM", null, null,
                "CREATE", null, null, saved, categoryId, reason);
        return toViews(List.of(saved)).get(0);
    }

    @Transactional
    public SystemProductView update(String productId, UpsertSystemProductRequest request) {
        CurrentActorContext actor = requireSystemActor();
        if (request == null || productId == null || productId.isBlank()) {
            throw err("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        String reason = requireReason(request.reason());
        if (request.expectedVersion() == null) {
            throw err("PRODUCT_EXPECTED_VERSION_REQUIRED", HttpStatus.BAD_REQUEST);
        }
        String name = requireName(request.name());
        String categoryId = requireCategoryId(request.categoryId());
        String kind = normalizeKind(request.productKind());
        String imageAction = normalizeImageAction(request.imageAction(), "KEEP");
        String imagePublicId = requireImagePublicId(imageAction, request.imagePublicId());
        validateLengths(request);
        // Doc thuong truoc de 404 anti-enumeration truoc khi khoa/gan
        // anh; trang thai chot lai sau khi khoa dong Product.
        Product existing = requireTemplate(productId);
        String requestedCode = trimToNull(request.templateCode());
        if (requestedCode != null
                && !requestedCode.equalsIgnoreCase(existing.getTemplateCode())) {
            throw err("PRODUCT_TEMPLATE_CODE_IMMUTABLE", HttpStatus.BAD_REQUEST);
        }
        String beforeCategoryId = currentCategoryId(existing.getProductId());

        // Thu tu khoa Category -> UOM -> VAT -> MediaAsset -> Product.
        // Tham chieu khong doi thi khong tao tham chieu moi nen khong
        // khoa-validate lai (tranh ket sua mau khi VAT cu het hieu luc
        // hoac Category da ngung sau khi gan); doi/khai moi bat buoc
        // SYSTEM/ACTIVE/hieu luc FOR SHARE.
        if (!categoryId.equals(beforeCategoryId)) {
            categoryQueryApi.lockAndValidateSystemCategory(categoryId);
        }
        String baseUomCode = sameCode(request.baseUomCode(), existing.getBaseUomCode())
                ? existing.getBaseUomCode()
                : lockUomIfDeclared(request.baseUomCode());
        String vatCode = sameCode(
                Product.vatCodeFromLegacy(trimToNull(request.vatClassificationCode())),
                existing.getVatClassificationCode())
                ? existing.getVatClassificationCode()
                : lockVatIfDeclared(request.vatClassificationCode());
        String attachedUrl = attachImageIfRequested(
                imageAction, imagePublicId, existing.getProductId());

        Product product = lockTemplate(productId);
        requireExpectedVersion(request.expectedVersion(), product);
        Product before = copyOf(product);
        product.setName(name);
        product.setDescription(trimToNull(request.description()));
        product.setBusinessActivityCode(trimToNull(request.businessActivityCode()));
        // PUT: UOM/VAT/kind null nghia xoa khai bao (mau duoc de trong).
        product.setBaseUomCode(baseUomCode);
        product.setVatClassificationCode(vatCode);
        product.setProductKind(kind);
        switch (imageAction) {
            case "ATTACH" -> product.setImageUrl(attachedUrl);
            case "REMOVE" -> product.setImageUrl(null);
            default -> {
                // KEEP: giu image_url trong DB, bo qua URL client gui.
            }
        }
        Product saved = products.saveAndFlush(product);
        categoryAssignmentWriteApi.upsertSystemProductCategory(
                saved.getProductId(), categoryId);
        auditWriter.write(actor.membershipId(), "SYSTEM", "SYSTEM", null, null,
                "UPDATE", before, beforeCategoryId, saved, categoryId, reason);
        return toViews(List.of(saved)).get(0);
    }

    @Transactional
    public SystemProductView changeStatus(String productId, String status,
            Long expectedVersion, String reasonRaw) {
        CurrentActorContext actor = requireSystemActor();
        if (productId == null || productId.isBlank()) {
            throw err("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        String targetStatus = normalizeStatusFilter(status);
        if (targetStatus == null) {
            throw err("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        String reason = requireReason(reasonRaw);
        if (expectedVersion == null) {
            throw err("PRODUCT_EXPECTED_VERSION_REQUIRED", HttpStatus.BAD_REQUEST);
        }
        Product product = lockTemplate(productId);
        requireExpectedVersion(expectedVersion, product);
        if (targetStatus.equals(product.getStatus())) {
            // Idempotent: khong bump version, khong audit mutation khong xay ra.
            return toViews(List.of(product)).get(0);
        }
        // Ngung mau khong cascade ban sao Merchant va luot adopt chi la
        // thong tin canh bao, khong bien thanh 409 chan ngung.
        Product before = copyOf(product);
        String categoryId = currentCategoryId(product.getProductId());
        product.setStatus(targetStatus);
        Product saved = products.saveAndFlush(product);
        auditWriter.write(actor.membershipId(), "SYSTEM", "SYSTEM", null, null,
                "STATUS", before, categoryId, saved, categoryId, reason);
        return toViews(List.of(saved)).get(0);
    }

    @Transactional(readOnly = true)
    public SystemProductDependencies dependencies(String productId) {
        requireSystemActor();
        Product template = requireTemplate(productId);
        var summary = productCatalogQueryApi.countProductDependencies(
                template.getProductId());
        long activeAdoptions = assignments
                .countActiveAdoptionsBySourceProductId(template.getProductId());
        long total = summary.adoptionCount() + summary.conversionCount()
                + summary.storeSettingCount();
        return new SystemProductDependencies(template.getProductId(),
                summary.adoptionCount(), activeAdoptions,
                summary.conversionCount(), summary.storeSettingCount(),
                total, total > 0);
    }

    @Transactional(readOnly = true)
    public SystemProductAdoptions adoptions(String productId) {
        requireSystemActor();
        Product template = requireTemplate(productId);
        long total = assignments.countBySourceProductId(template.getProductId());
        long active = assignments
                .countActiveAdoptionsBySourceProductId(template.getProductId());
        return new SystemProductAdoptions(template.getProductId(),
                total, active, Math.max(0, total - active));
    }

    // --- Khoa/validate tham chieu tuy chon ---

    private String lockUomIfDeclared(String rawCode) {
        String code = trimToNull(rawCode);
        if (code == null) {
            return null;
        }
        if (code.length() > 32) {
            throw err("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        // requireSystemOnly: ma rieng cua Merchant bi chan, khong lo tenant.
        UnitDto unit = unitOfMeasureApi.lockAndValidateSelectableUom(null, code, true);
        return unit.code();
    }

    private String lockVatIfDeclared(String rawCode) {
        String code = trimToNull(rawCode);
        if (code == null) {
            return null;
        }
        if (code.length() > 32) {
            throw err("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        VatSummaryView vat = vatClassificationApi.lockAndValidateActiveVat(code);
        return vat.code();
    }

    private String attachImageIfRequested(String imageAction, String imagePublicId,
            String productId) {
        if (!"ATTACH".equals(imageAction)) {
            return null;
        }
        return mediaAssetApi.verifyAndAttach(
                "SYSTEM", null, imagePublicId, "PRODUCT", productId).secureUrl();
    }

    // --- View theo lo, zero N+1 ---

    private List<SystemProductView> toViews(List<Product> templates) {
        if (templates.isEmpty()) {
            return List.of();
        }
        List<String> productIds = templates.stream().map(Product::getProductId).toList();
        Map<String, String> categoryByProduct = new LinkedHashMap<>();
        for (ProductCategoryDto assignment
                : categoryAssignmentQueryApi.getByProductIds(productIds)) {
            categoryByProduct.putIfAbsent(assignment.productId(), assignment.categoryId());
        }
        Map<String, CategorySummaryView> categories = categoryQueryApi
                .findSystemSummariesByIds(categoryByProduct.values());
        Map<String, UnitDto> uoms = unitOfMeasureApi.findSystemSummariesByCodes(
                templates.stream().map(Product::getBaseUomCode)
                        .filter(code -> code != null && !code.isBlank()).distinct().toList());
        Map<String, VatSummaryView> vats = vatClassificationApi.findSummariesByCodes(
                templates.stream().map(Product::getVatClassificationCode)
                        .filter(code -> code != null && !code.isBlank()).distinct().toList());
        Map<String, long[]> adoptionCounts = adoptionCounts(productIds);
        return templates.stream().map(product -> {
            String categoryId = categoryByProduct.get(product.getProductId());
            CategorySummaryView category = categoryId == null ? null : categories.get(categoryId);
            UnitDto uom = product.getBaseUomCode() == null
                    ? null : uoms.get(product.getBaseUomCode());
            VatSummaryView vat = product.getVatClassificationCode() == null
                    ? null : vats.get(product.getVatClassificationCode());
            long[] counts = adoptionCounts.getOrDefault(
                    product.getProductId(), new long[] {0L, 0L});
            return new SystemProductView(
                    product.getProductId(),
                    product.getTemplateCode(),
                    product.getName(),
                    product.getDescription(),
                    product.getBusinessActivityCode(),
                    product.getImageUrl(),
                    categoryId,
                    category == null ? null : category.code(),
                    category == null ? null : category.name(),
                    product.getBaseUomCode(),
                    uom == null ? null : uom.displayName(),
                    product.getVatClassificationCode(),
                    vat == null ? null : vat.name(),
                    product.getProductKind(),
                    product.getStatus(),
                    product.getVersion(),
                    counts[0],
                    counts[1],
                    product.getCreatedAt(),
                    product.getUpdatedAt());
        }).toList();
    }

    private Map<String, long[]> adoptionCounts(Collection<String> productIds) {
        if (productIds.isEmpty()) {
            return Map.of();
        }
        Map<String, long[]> counts = new LinkedHashMap<>();
        for (Object[] row : assignments.countAdoptionsBySourceProductIds(productIds)) {
            counts.put((String) row[0], new long[] {
                    ((Number) row[1]).longValue(),
                    row[2] == null ? 0L : ((Number) row[2]).longValue()});
        }
        return counts;
    }

    // --- Guard/validate ---

    private CurrentActorContext requireSystemActor() {
        CurrentActorContext actor = actorProvider.current();
        if (actor == null
                || actor.membershipDomain() != MembershipDomain.SYSTEM
                || !"SYSTEM".equals(actor.membershipScope())
                || actor.membershipId() == null || actor.membershipId().isBlank()) {
            throw err("PRODUCT_ACCESS_DENIED", HttpStatus.FORBIDDEN);
        }
        return actor;
    }

    private Product requireTemplate(String productId) {
        if (productId == null || productId.isBlank()) {
            throw err("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        Product product = products.findByProductId(productId.trim())
                .orElseThrow(() -> err("PRODUCT_NOT_FOUND", HttpStatus.NOT_FOUND));
        if (!product.isTemplate()) {
            // San pham Merchant: 404 anti-enumeration.
            throw err("PRODUCT_NOT_FOUND", HttpStatus.NOT_FOUND);
        }
        return product;
    }

    private Product lockTemplate(String productId) {
        Product product = products.findByProductIdForUpdate(productId.trim())
                .orElseThrow(() -> err("PRODUCT_NOT_FOUND", HttpStatus.NOT_FOUND));
        if (!product.isTemplate()) {
            throw err("PRODUCT_NOT_FOUND", HttpStatus.NOT_FOUND);
        }
        return product;
    }

    private String currentCategoryId(String productId) {
        List<ProductCategoryDto> current =
                categoryAssignmentQueryApi.getByProductId(productId);
        return current.isEmpty() ? null : current.get(0).categoryId();
    }

    private void requireExpectedVersion(Long expectedVersion, Product product) {
        if (expectedVersion == null) {
            throw err("PRODUCT_EXPECTED_VERSION_REQUIRED", HttpStatus.BAD_REQUEST);
        }
        if (!expectedVersion.equals(product.getVersion())) {
            throw err("PRODUCT_VERSION_CONFLICT", HttpStatus.CONFLICT);
        }
    }

    /** Reason System bat buoc 1..500 sau trim moi mutation. */
    private String requireReason(String rawReason) {
        String reason = rawReason == null ? null : rawReason.trim();
        if (reason == null || reason.isEmpty()) {
            throw err("PRODUCT_REASON_REQUIRED", HttpStatus.BAD_REQUEST);
        }
        if (reason.length() > 500) {
            throw err("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        return reason;
    }

    private String requireName(String rawName) {
        String name = trimToNull(rawName);
        if (name == null || name.length() > 255) {
            throw err("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        return name;
    }

    private String requireCategoryId(String rawCategoryId) {
        String categoryId = trimToNull(rawCategoryId);
        if (categoryId == null) {
            throw err("PRODUCT_CATEGORY_REQUIRED", HttpStatus.BAD_REQUEST);
        }
        return categoryId;
    }

    private String normalizeKind(String rawKind) {
        String kind = trimToNull(rawKind);
        if (kind == null) {
            return null;
        }
        try {
            return ProductKind.valueOf(kind.toUpperCase(Locale.ROOT)).name();
        } catch (IllegalArgumentException ex) {
            throw err("PRODUCT_KIND_INVALID", HttpStatus.BAD_REQUEST);
        }
    }

    private String normalizeImageAction(String rawAction, String defaultAction) {
        String action = trimToNull(rawAction);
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

    private void validateLengths(UpsertSystemProductRequest request) {
        if ((request.description() != null && request.description().length() > 5000)
                || (request.businessActivityCode() != null
                        && request.businessActivityCode().trim().length() > 64)) {
            throw err("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
    }

    private String normalizeStatusFilter(String status) {
        if (status == null || status.isBlank()) {
            return null;
        }
        String normalized = status.trim().toUpperCase(Locale.ROOT);
        if (!"ACTIVE".equals(normalized) && !"INACTIVE".equals(normalized)) {
            throw err("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        return normalized;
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

    private boolean sameCode(String requested, String existing) {
        String normalized = trimToNull(requested);
        return normalized != null && existing != null
                && normalized.equalsIgnoreCase(existing);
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
}
