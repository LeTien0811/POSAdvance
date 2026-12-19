package com.posadvance.platform.product.internal.service;

import com.posadvance.platform.catalog.api.product.ProductPricingInitializationApi;
import com.posadvance.platform.category.api.CategoryQueryApi;
import com.posadvance.platform.category.api.ProductCategoryAssignmentQueryApi;
import com.posadvance.platform.category.api.ProductCategoryAssignmentWriteApi;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.utils.CleanNewEntityUtils;
import com.posadvance.platform.price.api.enums.PriceTaxBasis;
import com.posadvance.platform.product.api.AtomicProductCreateApi;
import com.posadvance.platform.product.api.UnitOfMeasureApi;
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
import java.util.List;

/**
 * Cài đặt tạo Product nguyên tử (DEC-07/08). Mọi bước chạy trong một
 * transaction: lỗi ở Category/giá khởi tạo sẽ rollback Product và
 * assignment, không để Product mồ côi không Category/không giá.
 */
@Service
@RequiredArgsConstructor
public class AtomicProductCreateApiImpl implements AtomicProductCreateApi {

    private final ProductRepository productRepository;
    private final MerchantProductAssignmentRepository assignmentRepository;
    private final CategoryQueryApi categoryQueryApi;
    private final ProductCategoryAssignmentWriteApi categoryAssignmentWriteApi;
    private final ProductCategoryAssignmentQueryApi categoryAssignmentQueryApi;
    private final ProductPricingInitializationApi pricingInitializationApi;
    private final CurrentActorContextProvider actorProvider;
    private final ProductCapabilityService capabilityService;
    private final UnitOfMeasureApi unitOfMeasureApi;
    private final JdbcTemplate jdbcTemplate;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private UnitOfMeasureStore unitStore;

    // --- Hàm phụ trợ ---

    private static boolean isNullOrBlank(String value) {
        return value == null || value.isBlank();
    }

    private CurrentActorContext requireMerchantActor() {
        CurrentActorContext actor = actorProvider.current();
        if (actor == null || isNullOrBlank(actor.merchantId())
                || isNullOrBlank(actor.membershipId())
                || "STORE".equals(actor.membershipScope())) {
            throw new BusinessException("PRODUCT_ACCESS_DENIED", HttpStatus.FORBIDDEN);
        }
        return actor;
    }

    /**
     * SKU/barcode duy nhất theo Merchant qua quan hệ ownership, không toàn hệ
     * thống.
     */
    private void requireSkuBarcodeUnique(String merchantId, String sku, String barcode) {
        if (sku != null && assignmentRepository.findByMerchantId(merchantId).stream()
                .anyMatch(a -> sku.equalsIgnoreCase(a.getSku()))) {
            throw new BusinessException("PRODUCT_SKU_ALREADY_EXISTS", HttpStatus.CONFLICT);
        }
        if (barcode != null && unitStore != null && unitStore.existsActiveBarcode(merchantId, barcode, null)) {
            throw new BusinessException("PRODUCT_BARCODE_ALREADY_EXISTS", HttpStatus.CONFLICT);
        }
    }

    // Package-private de test truc tiep quy tac SERVICE khong theo doi ton kho.
    static void validateCommand(Command command) {
        if (command == null || isNullOrBlank(command.name())
                || isNullOrBlank(command.unitCode()) || isNullOrBlank(command.categoryId())
                || command.vatClassification() == null
                || command.initialPrice() == null || command.initialPrice().signum() <= 0) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        // SERVICE khong co ton kho: chan o diem tao nguyen tu de moi caller
        // (create thuong, adopt, copy) deu khong tao duoc to hop sai, thay vi
        // chi chan o tung controller/service rieng le.
        if (command.productKind() == ProductKind.SERVICE && command.trackInventory()) {
            throw new BusinessException("SERVICE_INVENTORY_TRACKING_NOT_ALLOWED", HttpStatus.BAD_REQUEST);
        }
    }

    /**
     * Khôi phục kiểm tra ProductKind theo Business Capability tại điểm tạo
     * nguyên tử, để mọi caller (tạo thường, adopt template, copy-on-customize)
     * đều chịu cùng một quy tắc thay vì chỉ một số luồng tự kiểm tra:
     * Merchant chưa cấu hình hoạt động kinh doanh thì fail-closed; không khai
     * ProductKind thì chỉ dùng loại mặc định khi capability xác định duy nhất
     * một loại (MIXED bắt buộc khai tường minh); loại đã khai phải được
     * capability cho phép. Package-private để test trực tiếp không cần mock.
     */
    static ProductKind resolveProductKind(ProductKind requested, boolean trackInventory,
            ProductCapabilityService.ProductKindCapability capability) {
        if (capability == null || !capability.configured()) {
            throw new BusinessException("BUSINESS_CAPABILITY_UNCONFIGURED", HttpStatus.CONFLICT);
        }
        ProductKind resolved = requested != null ? requested : capability.defaultKind();
        if (resolved == null) {
            throw new BusinessException("PRODUCT_KIND_REQUIRED", HttpStatus.BAD_REQUEST);
        }
        if (!capability.supports(resolved)) {
            throw new BusinessException("PRODUCT_KIND_NOT_ALLOWED_BY_CAPABILITY", HttpStatus.BAD_REQUEST);
        }
        if (resolved == ProductKind.SERVICE && trackInventory) {
            throw new BusinessException("SERVICE_INVENTORY_TRACKING_NOT_ALLOWED", HttpStatus.BAD_REQUEST);
        }
        return resolved;
    }

    // --- Nghiệp vụ chính ---

    @Override
    @Transactional
    public Result create(Command command) {
        validateCommand(command);
        CurrentActorContext actor = requireMerchantActor();
        // ProductKind phải khớp Business Capability của Merchant (khôi phục
        // validation bị mất do stale-base); loại đã phân giải được ghi xuống
        // thay vì giá trị thô từ caller, kể cả khi caller không khai và
        // capability có loại mặc định duy nhất.
        ProductKind productKind = resolveProductKind(command.productKind(),
                command.trackInventory(),
                capabilityService.resolveForMerchant(actor.merchantId()));
        // Dot 3B Commit 2c: don vi goc SYSTEM ACTIVE hoac merchant_units
        // ACTIVE cua dung Chuoi, khoa FOR SHARE chong TOCTOU ngung dung.
        String canonicalUnitCode = unitOfMeasureApi
                .lockAndValidateSelectableUom(actor.merchantId(),
                        command.unitCode(), false).code();
        if (command.sourceProductId() != null && assignmentRepository
                .existsByMerchantIdAndSourceProductId(actor.merchantId(),
                        command.sourceProductId())) {
            throw new BusinessException("PRODUCT_ALREADY_ADOPTED",
                    HttpStatus.CONFLICT);
        }
        String sku = CleanNewEntityUtils.cleanField(command.sku());
        String barcode = CleanNewEntityUtils.cleanField(command.barcode());
        requireSkuBarcodeUnique(actor.merchantId(), sku, barcode);
        // Thứ tự khóa Category -> Product (Commit 2a chống AB-BA với
        // replace-and-inactivate): khóa FOR SHARE + validate Category
        // chọn được TRƯỚC khi insert Product, thay validate không khóa
        // và vá TOCTOU ngưng Category chen giữa tạo Product. Mọi đường
        // tạo thường/adopt ProductTemplate/copy đều qua điểm này;
        // createProductAssignmnent bên dưới khóa lại cùng hàng trong
        // cùng transaction (FOR SHARE lồng nhau không tự deadlock).
        categoryQueryApi.lockAndValidateSelectableCategory(
                actor.merchantId(), command.categoryId().trim(), false);

        Product saved = productRepository.save(Product.builder()
                .name(CleanNewEntityUtils.cleanField(command.name()))
                .description(CleanNewEntityUtils.cleanField(command.description()))
                .initialProduct(false)
                .baseUomCode(canonicalUnitCode)
                .status("ACTIVE")
                .vatClassificationCode(Product.vatCodeFromLegacy(
                        command.vatClassification().name()))
                .productKind(productKind.name())
                .build());
        // ProductType/ProductKind ghi bang JDBC de khong phu thuoc entity cu;
        // merchant_products la bang mirror legacy, chi UPDATE neu co dong.
        jdbcTemplate.update(
                "UPDATE product_schema.products SET product_type = ?, product_kind = ? WHERE product_id = ?",
                command.productType() == null ? null : command.productType().name(),
                productKind.name(),
                saved.getProductId());
        jdbcTemplate.update(
                "UPDATE product_schema.merchant_products SET product_type = ? WHERE product_id = ? AND merchant_id = ?",
                command.productType() == null ? null : command.productType().name(),
                saved.getProductId(), actor.merchantId());
        assignmentRepository.save(MerchantProductAssignment.builder()
                .merchantId(actor.merchantId())
                .productId(saved.getProductId())
                .trackInventory(command.trackInventory())
                .sourceProductId(command.sourceProductId())
                .sku(sku)
                .createdBy(actor.membershipId())
                .updatedBy(actor.membershipId())
                .build());
        // Dong base + barcode + mac dinh ban/nhap ngay khi tao (Dot 3B).
        if (unitStore != null) unitStore.upsertBaseConversion(actor.merchantId(), saved.getProductId(),
                canonicalUnitCode, barcode, actor.membershipId());
        // Đúng một Category; SYSTEM ACTIVE gán trực tiếp (kiểm tra ở Category module).
        categoryAssignmentWriteApi.createProductAssignmnent(
                saved.getProductId(), command.categoryId().trim());
        pricingInitializationApi.createInitialPrice(actor.merchantId(),
                new ProductPricingInitializationApi.CreateInitialPriceCommand(
                        saved.getProductId(), null, command.initialPrice(),
                        isNullOrBlank(command.currencyCode()) ? "VND" : command.currencyCode().trim(),
                        (command.priceTaxBasis() == null
                                ? PriceTaxBasis.INCLUSIVE_TAX
                                : command.priceTaxBasis()).name(),
                        actor.membershipId()));
        return new Result(saved.getProductId(), command.categoryId().trim(), saved.getStatus());
    }

    @Override
    @Transactional
    public Result copyOnCustomize(String sourceProductId, BigDecimal initialPrice,
            PriceTaxBasis priceTaxBasis, String currencyCode) {
        CurrentActorContext actor = requireMerchantActor();
        Product source = productRepository.findByProductId(sourceProductId)
                .orElseThrow(() -> new BusinessException("PRODUCT_NOT_FOUND", HttpStatus.NOT_FOUND));
        boolean owned = assignmentRepository.existsByMerchantIdAndProductId(
                actor.merchantId(), sourceProductId);
        boolean systemSource = source.isTemplate() || owned;
        if (!systemSource) {
            // Không sao chép Product của Merchant khác chỉ bằng id.
            throw new BusinessException("PRODUCT_NOT_FOUND", HttpStatus.NOT_FOUND);
        }
        VatClassification vat = isNullOrBlank(source.getVatClassification())
                ? null
                : VatClassification.valueOf(source.getVatClassification());
        if (vat == null) {
            throw new BusinessException("PRODUCT_VAT_NOT_CONFIGURED", HttpStatus.CONFLICT);
        }
        var categories = categoryAssignmentQueryApi.getByProductIds(List.of(sourceProductId));
        if (categories.size() != 1) {
            throw new BusinessException("PRODUCT_CATEGORY_NOT_CONFIGURED", HttpStatus.CONFLICT);
        }
        ProductKind sourceKind = isNullOrBlank(source.getProductKind())
                ? null
                : ProductKind.valueOf(source.getProductKind().trim().toUpperCase(java.util.Locale.ROOT));
        boolean trackInventory = sourceKind == ProductKind.SERVICE
                ? false
                : assignmentRepository
                        .findByMerchantIdAndProductId(actor.merchantId(), sourceProductId)
                        .map(a -> Boolean.TRUE.equals(a.getTrackInventory())).orElse(true);
        return create(new Command(source.getName(), source.getDescription(),
                null, null, source.getBaseUomCode(), categories.get(0).categoryId(),
                trackInventory, vat, initialPrice, priceTaxBasis, currencyCode, sourceKind,
                null, sourceProductId));
    }
}
