package com.posadvance.platform.product.internal.system;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;

import com.posadvance.platform.category.api.CategoryQueryApi;
import com.posadvance.platform.category.api.ProductCategoryAssignmentQueryApi;
import com.posadvance.platform.category.api.ProductCategoryAssignmentWriteApi;
import com.posadvance.platform.category.api.dto.ProductCategoryDto;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.context.MembershipDomain;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.media.api.MediaAssetApi;
import com.posadvance.platform.product.api.ProductCatalogQueryApi;
import com.posadvance.platform.product.api.ProductCatalogQueryApi.ProductDependencySummary;
import com.posadvance.platform.product.api.UnitOfMeasureApi;
import com.posadvance.platform.product.api.UnitOfMeasureApi.UnitDto;
import com.posadvance.platform.product.api.VatClassificationApi;
import com.posadvance.platform.product.api.VatClassificationApi.VatSummaryView;
import com.posadvance.platform.product.internal.entity.Product;
import com.posadvance.platform.product.internal.repository.MerchantProductAssignmentRepository;
import com.posadvance.platform.product.internal.repository.ProductRepository;
import com.posadvance.platform.product.internal.service.ProductAuditWriter;
import com.posadvance.platform.product.internal.system.SystemProductService.UpsertSystemProductRequest;

/**
 * Dot 3B Commit 2b Backend System Product (ke hoach muc 8 phan
 * System): SYS_ bat buoc bat bien, Category SYSTEM FOR SHARE,
 * UOM/VAT/kind tuy chon nhung khai phai hop le, Media SYSTEM ba trang
 * thai ATTACH sinh productId truoc, thu tu khoa Category -> UOM ->
 * VAT -> MediaAsset -> Product, reason bat buoc, expectedVersion
 * thieu 400 lech 409, trung template_code 409 ke ca flush, ngung
 * khong cascade/luot adopt khong 409, anti-enumeration san pham
 * Merchant. Mock in-memory, Muse-side NOT_RUN.
 */
class SystemProductServiceTest {

    private final ProductRepository products = mock(ProductRepository.class);
    private final MerchantProductAssignmentRepository assignments =
            mock(MerchantProductAssignmentRepository.class);
    private final CategoryQueryApi categoryQueryApi = mock(CategoryQueryApi.class);
    private final ProductCategoryAssignmentQueryApi categoryAssignmentQueryApi =
            mock(ProductCategoryAssignmentQueryApi.class);
    private final ProductCategoryAssignmentWriteApi categoryAssignmentWriteApi =
            mock(ProductCategoryAssignmentWriteApi.class);
    private final UnitOfMeasureApi unitOfMeasureApi = mock(UnitOfMeasureApi.class);
    private final VatClassificationApi vatClassificationApi = mock(VatClassificationApi.class);
    private final MediaAssetApi mediaAssetApi = mock(MediaAssetApi.class);
    private final ProductCatalogQueryApi productCatalogQueryApi =
            mock(ProductCatalogQueryApi.class);
    private final CurrentActorContextProvider actors =
            mock(CurrentActorContextProvider.class);
    private final ProductAuditWriter auditWriter = mock(ProductAuditWriter.class);
    private final SystemProductService service = new SystemProductService(
            products, assignments, categoryQueryApi, categoryAssignmentQueryApi,
            categoryAssignmentWriteApi, unitOfMeasureApi, vatClassificationApi,
            mediaAssetApi, productCatalogQueryApi, actors, auditWriter);

    @BeforeEach
    void setUp() {
        when(actors.current()).thenReturn(systemActor());
        when(categoryAssignmentQueryApi.getByProductIds(anyList()))
                .thenReturn(List.of());
        when(categoryAssignmentQueryApi.getByProductId(any())).thenReturn(List.of());
        when(categoryQueryApi.findSystemSummariesByIds(anyCollection()))
                .thenReturn(Map.of());
        when(unitOfMeasureApi.findSystemSummariesByCodes(anyCollection()))
                .thenReturn(Map.of());
        when(vatClassificationApi.findSummariesByCodes(anyCollection()))
                .thenReturn(Map.of());
        when(assignments.countAdoptionsBySourceProductIds(anyCollection()))
                .thenReturn(List.of());
    }

    private CurrentActorContext systemActor() {
        return new CurrentActorContext("SYSTEM", "subject-1", "sys-member-1", null,
                "SYSTEM_ADMIN", MembershipDomain.SYSTEM, null, null, null, 1L,
                null, null, "issuer", "ACTIVE", null, null, null, null, null);
    }

    private Product template(long version) {
        return Product.builder().productId("template-1").initialProduct(true)
                .templateCode("SYS_COFFEE").name("Ca phe").status("ACTIVE")
                .version(version).build();
    }

    private UpsertSystemProductRequest createRequest(String templateCode,
            String categoryId, String baseUomCode, String vatCode, String kind,
            String imageAction, String imagePublicId, String reason) {
        return new UpsertSystemProductRequest(templateCode, "Ca phe", null, null,
                categoryId, baseUomCode, vatCode, kind,
                imageAction, imagePublicId, null, null, reason);
    }

    @Test
    void customerActorCannotUseSystemProducts() {
        when(actors.current()).thenReturn(new CurrentActorContext(
                "MERCHANT", "subject-1", "member-1", "merchant-1", "MERCHANT_OWNER",
                MembershipDomain.MERCHANT, null, null, null, null,
                null, null, "issuer", "ACTIVE", null, null, null, null, null));
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.list(null, null, null, 0, 25));
        assertEquals(HttpStatus.FORBIDDEN, ex.getStatus());
    }

    @Test
    void createWithoutUomVatKindSucceeds() {
        when(products.existsSystemTemplateCodeIgnoreCase("SYS_COFFEE")).thenReturn(false);
        when(products.saveAndFlush(any())).thenAnswer(invocation -> {
            Product product = invocation.getArgument(0);
            product.setVersion(0L);
            return product;
        });
        var view = service.create(createRequest(
                "SYS_COFFEE", "cat-sys-1", null, null, null, null, null, "Tao mau"));
        assertEquals("SYS_COFFEE", view.templateCode());
        assertNull(view.baseUomCode());
        assertNull(view.vatClassificationCode());
        assertNull(view.productKind());
        verify(categoryQueryApi).lockAndValidateSystemCategory("cat-sys-1");
        verify(categoryAssignmentWriteApi)
                .upsertSystemProductCategory(view.productId(), "cat-sys-1");
        verify(auditWriter).write(eq("sys-member-1"), eq("SYSTEM"), eq("SYSTEM"),
                isNull(), isNull(), eq("CREATE"), isNull(), isNull(), any(),
                eq("cat-sys-1"), eq("Tao mau"));
    }

    @Test
    void createRequiresSysPrefixCategoryAndReason() {
        BusinessException prefix = assertThrows(BusinessException.class,
                () -> service.create(createRequest(
                        "COFFEE", "cat-sys-1", null, null, null, null, null, "Tao mau")));
        assertEquals("PRODUCT_TEMPLATE_CODE_SYS_PREFIX_REQUIRED", prefix.getErrorCode());
        BusinessException category = assertThrows(BusinessException.class,
                () -> service.create(createRequest(
                        "SYS_COFFEE", null, null, null, null, null, null, "Tao mau")));
        assertEquals("PRODUCT_CATEGORY_REQUIRED", category.getErrorCode());
        BusinessException reason = assertThrows(BusinessException.class,
                () -> service.create(createRequest(
                        "SYS_COFFEE", "cat-sys-1", null, null, null, null, null, "  ")));
        assertEquals("PRODUCT_REASON_REQUIRED", reason.getErrorCode());
        BusinessException longReason = assertThrows(BusinessException.class,
                () -> service.create(createRequest("SYS_COFFEE", "cat-sys-1",
                        null, null, null, null, null, "x".repeat(501))));
        assertEquals(HttpStatus.BAD_REQUEST, longReason.getStatus());
        verify(products, never()).saveAndFlush(any());
    }

    @Test
    void createDeclaredUomVatKindMustBeSystemActiveEffective() {
        when(products.existsSystemTemplateCodeIgnoreCase(any())).thenReturn(false);
        when(unitOfMeasureApi.lockAndValidateSelectableUom(null, "SYS_LON", true))
                .thenReturn(new UnitDto("SYS_LON", "Lon", "lon", "COUNT", "ACTIVE",
                        0, false, null, null, 0L, null));
        when(vatClassificationApi.lockAndValidateActiveVat("VAT_8"))
                .thenReturn(new VatSummaryView("VAT_8", "RATE_8", "Thue 8%", null,
                        "TAXABLE", null, null, null, null, null, "ACTIVE", 0L,
                        false, true));
        when(products.saveAndFlush(any())).thenAnswer(invocation -> {
            Product product = invocation.getArgument(0);
            product.setVersion(0L);
            return product;
        });
        var view = service.create(createRequest("SYS_COFFEE", "cat-sys-1",
                "SYS_LON", "VAT_8", "goods", null, null, "Tao mau"));
        assertEquals("SYS_LON", view.baseUomCode());
        assertEquals("VAT_8", view.vatClassificationCode());
        assertEquals("GOODS", view.productKind());

        when(unitOfMeasureApi.lockAndValidateSelectableUom(null, "MERCHANT_UNIT", true))
                .thenThrow(new BusinessException("UNIT_NOT_FOUND", HttpStatus.BAD_REQUEST));
        assertThrows(BusinessException.class, () -> service.create(createRequest(
                "SYS_TEA", "cat-sys-1", "MERCHANT_UNIT", null, null, null, null, "Tao mau")));
        BusinessException kind = assertThrows(BusinessException.class,
                () -> service.create(createRequest("SYS_TEA", "cat-sys-1",
                        null, null, "BUNDLE", null, null, "Tao mau")));
        assertEquals("PRODUCT_KIND_INVALID", kind.getErrorCode());
    }

    @Test
    void createAttachGeneratesProductIdBeforeVerifyAndLockOrder() {
        when(products.existsSystemTemplateCodeIgnoreCase(any())).thenReturn(false);
        when(unitOfMeasureApi.lockAndValidateSelectableUom(null, "SYS_LON", true))
                .thenReturn(new UnitDto("SYS_LON", "Lon", "lon", "COUNT", "ACTIVE",
                        0, false, null, null, 0L, null));
        when(vatClassificationApi.lockAndValidateActiveVat("VAT_8"))
                .thenReturn(new VatSummaryView("VAT_8", "RATE_8", "Thue 8%", null,
                        "TAXABLE", null, null, null, null, null, "ACTIVE", 0L,
                        false, true));
        when(mediaAssetApi.verifyAndAttach(eq("SYSTEM"), isNull(), eq("pub-1"),
                eq("PRODUCT"), any()))
                .thenReturn(new MediaAssetApi.AttachedMedia("pub-1", "https://img/coffee"));
        when(products.saveAndFlush(any())).thenAnswer(invocation -> {
            Product product = invocation.getArgument(0);
            product.setVersion(0L);
            return product;
        });
        var view = service.create(createRequest("SYS_COFFEE", "cat-sys-1",
                "SYS_LON", "VAT_8", null, "ATTACH", "pub-1", "Tao mau"));
        assertEquals("https://img/coffee", view.imageUrl());
        InOrder order = inOrder(categoryQueryApi, unitOfMeasureApi,
                vatClassificationApi, mediaAssetApi, products);
        order.verify(categoryQueryApi).lockAndValidateSystemCategory("cat-sys-1");
        order.verify(unitOfMeasureApi).lockAndValidateSelectableUom(null, "SYS_LON", true);
        order.verify(vatClassificationApi).lockAndValidateActiveVat("VAT_8");
        order.verify(mediaAssetApi).verifyAndAttach(
                "SYSTEM", null, "pub-1", "PRODUCT", view.productId());
        order.verify(products).saveAndFlush(any());
    }

    @Test
    void duplicateTemplateCode409BeforeAndAtFlush() {
        when(products.existsSystemTemplateCodeIgnoreCase("SYS_COFFEE")).thenReturn(true);
        BusinessException preCheck = assertThrows(BusinessException.class,
                () -> service.create(createRequest(
                        "SYS_COFFEE", "cat-sys-1", null, null, null, null, null, "Tao mau")));
        assertEquals(HttpStatus.CONFLICT, preCheck.getStatus());
        assertEquals("PRODUCT_TEMPLATE_CODE_ALREADY_EXISTS", preCheck.getErrorCode());

        when(products.existsSystemTemplateCodeIgnoreCase("SYS_TEA")).thenReturn(false);
        when(products.saveAndFlush(any()))
                .thenThrow(new DataIntegrityViolationException(
                        "duplicate key value violates unique constraint "
                                + "\"uk_products_template_code\""));
        BusinessException flush = assertThrows(BusinessException.class,
                () -> service.create(createRequest(
                        "SYS_TEA", "cat-sys-1", null, null, null, null, null, "Tao mau")));
        assertEquals(HttpStatus.CONFLICT, flush.getStatus());
        assertEquals("PRODUCT_TEMPLATE_CODE_ALREADY_EXISTS", flush.getErrorCode());
    }

    @Test
    void merchantProductIs404AntiEnumeration() {
        Product merchantProduct = Product.builder().productId("merchant-product-1")
                .initialProduct(false).name("Rieng").status("ACTIVE").version(0L).build();
        when(products.findByProductId("merchant-product-1"))
                .thenReturn(Optional.of(merchantProduct));
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.detail("merchant-product-1"));
        assertEquals(HttpStatus.NOT_FOUND, ex.getStatus());
        assertThrows(BusinessException.class,
                () -> service.adoptions("merchant-product-1"));
    }

    @Test
    void updateRequiresExpectedVersionAndTemplateCodeImmutable() {
        when(products.findByProductId("template-1")).thenReturn(Optional.of(template(3L)));
        var missingVersion = new UpsertSystemProductRequest(
                "SYS_COFFEE", "Ca phe sua", null, null, "cat-sys-1",
                null, null, null, "KEEP", null, "https://client/ignored",
                null, "Sua mau");
        BusinessException missing = assertThrows(BusinessException.class,
                () -> service.update("template-1", missingVersion));
        assertEquals(HttpStatus.BAD_REQUEST, missing.getStatus());
        assertEquals("PRODUCT_EXPECTED_VERSION_REQUIRED", missing.getErrorCode());

        var renamedCode = new UpsertSystemProductRequest(
                "SYS_OTHER", "Ca phe sua", null, null, "cat-sys-1",
                null, null, null, "KEEP", null, null, 3L, "Sua mau");
        BusinessException immutable = assertThrows(BusinessException.class,
                () -> service.update("template-1", renamedCode));
        assertEquals("PRODUCT_TEMPLATE_CODE_IMMUTABLE", immutable.getErrorCode());

        when(products.findByProductIdForUpdate("template-1"))
                .thenReturn(Optional.of(template(3L)));
        var stale = new UpsertSystemProductRequest(
                "SYS_COFFEE", "Ca phe sua", null, null, "cat-sys-1",
                null, null, null, "KEEP", null, null, 2L, "Sua mau");
        BusinessException conflict = assertThrows(BusinessException.class,
                () -> service.update("template-1", stale));
        assertEquals(HttpStatus.CONFLICT, conflict.getStatus());
        assertEquals("PRODUCT_VERSION_CONFLICT", conflict.getErrorCode());
    }

    @Test
    void updateKeepImageIgnoresClientUrlAndRemoveClears() {
        Product existing = template(1L);
        existing.setImageUrl("https://img/old");
        when(products.findByProductId("template-1")).thenReturn(Optional.of(existing));
        when(categoryAssignmentQueryApi.getByProductId("template-1")).thenReturn(List.of(
                new ProductCategoryDto("a1", "cat-sys-1", "template-1",
                        "sys", "sys", null, null)));
        when(products.findByProductIdForUpdate("template-1"))
                .thenReturn(Optional.of(existing));
        when(products.saveAndFlush(any())).thenAnswer(invocation -> invocation.getArgument(0));
        var keep = new UpsertSystemProductRequest(
                "SYS_COFFEE", "Ca phe", null, null, "cat-sys-1",
                null, null, null, "KEEP", null, "https://client/evil",
                1L, "Sua mau");
        assertEquals("https://img/old", service.update("template-1", keep).imageUrl());
        verify(mediaAssetApi, never()).verifyAndAttach(any(), any(), any(), any(), any());

        var remove = new UpsertSystemProductRequest(
                "SYS_COFFEE", "Ca phe", null, null, "cat-sys-1",
                null, null, null, "REMOVE", null, null, 1L, "Go anh");
        assertNull(service.update("template-1", remove).imageUrl());
    }

    @Test
    void inactivateWithAdoptionsSucceedsWithoutCascade() {
        Product existing = template(2L);
        when(products.findByProductIdForUpdate("template-1"))
                .thenReturn(Optional.of(existing));
        when(products.saveAndFlush(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(assignments.countAdoptionsBySourceProductIds(anyCollection()))
                .thenReturn(List.<Object[]>of(new Object[] {"template-1", 5L, 4L}));
        var view = service.changeStatus("template-1", "INACTIVE", 2L, "Ngung mau");
        assertEquals("INACTIVE", view.status());
        assertEquals(5L, view.adoptionCount());
        verify(auditWriter).write(eq("sys-member-1"), eq("SYSTEM"), eq("SYSTEM"),
                isNull(), isNull(), eq("STATUS"), any(), isNull(), any(), isNull(),
                eq("Ngung mau"));
    }

    @Test
    void statusMissingVersion400Stale409ReasonRequired() {
        BusinessException missing = assertThrows(BusinessException.class,
                () -> service.changeStatus("template-1", "INACTIVE", null, "Ngung"));
        assertEquals(HttpStatus.BAD_REQUEST, missing.getStatus());
        BusinessException reason = assertThrows(BusinessException.class,
                () -> service.changeStatus("template-1", "INACTIVE", 0L, null));
        assertEquals("PRODUCT_REASON_REQUIRED", reason.getErrorCode());
        when(products.findByProductIdForUpdate("template-1"))
                .thenReturn(Optional.of(template(4L)));
        BusinessException stale = assertThrows(BusinessException.class,
                () -> service.changeStatus("template-1", "INACTIVE", 3L, "Ngung"));
        assertEquals(HttpStatus.CONFLICT, stale.getStatus());
    }

    @Test
    void dependenciesAndAdoptionsAggregateWithoutMerchant() {
        when(products.findByProductId("template-1")).thenReturn(Optional.of(template(0L)));
        when(productCatalogQueryApi.countProductDependencies("template-1"))
                .thenReturn(new ProductDependencySummary("template-1", true, true, null,
                        5L, 0L, 0L, 0L, 0L, false, true));
        when(assignments.countActiveAdoptionsBySourceProductId("template-1"))
                .thenReturn(4L);
        when(assignments.countBySourceProductId("template-1")).thenReturn(5L);
        var dependencies = service.dependencies("template-1");
        assertEquals(5L, dependencies.adoptionCount());
        assertEquals(4L, dependencies.activeAdoptionCount());
        assertEquals(5L, dependencies.totalCount());
        var adoptions = service.adoptions("template-1");
        assertEquals(5L, adoptions.adoptionCount());
        assertEquals(1L, adoptions.inactiveAdoptionCount());
    }
}
