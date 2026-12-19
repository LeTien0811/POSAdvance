package com.posadvance.platform.product.internal.customer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;

import com.posadvance.platform.catalog.api.product.ProductPricingInitializationApi;
import com.posadvance.platform.category.api.CategoryQueryApi;
import com.posadvance.platform.category.api.ProductCategoryAssignmentQueryApi;
import com.posadvance.platform.category.api.ProductCategoryAssignmentWriteApi;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.context.MembershipDomain;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.inventory.api.InventoryTransactionQueryApi;
import com.posadvance.platform.media.api.MediaAssetApi;
import com.posadvance.platform.merchant.api.merchant.MerchantStoreAssignmentApi;
import com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi;
import com.posadvance.platform.order.api.OrderTransactionQueryApi;
import com.posadvance.platform.product.api.UnitOfMeasureApi;
import com.posadvance.platform.product.api.VatClassificationApi;
import com.posadvance.platform.product.api.dto.ProductCreateRequest;
import com.posadvance.platform.product.api.dto.ProductUpdateRequest;
import com.posadvance.platform.product.api.enums.ProductKind;
import com.posadvance.platform.product.api.enums.VatClassification;
import com.posadvance.platform.product.api.spi.ProductInventoryLookupSpi;
import com.posadvance.platform.product.internal.customer.CustomerProductService.AdoptRequest;
import com.posadvance.platform.product.internal.customer.CustomerProductService.StatusRequest;
import com.posadvance.platform.product.internal.customer.CustomerProductService.StoreSettingRequest;
import com.posadvance.platform.product.internal.customer.CustomerProductService.UnitRequest;
import com.posadvance.platform.product.internal.entity.Product;
import com.posadvance.platform.product.internal.repository.MerchantProductAssignmentRepository;
import com.posadvance.platform.product.internal.repository.ProductRepository;
import com.posadvance.platform.product.internal.service.ProductAuditWriter;
import com.posadvance.platform.product.internal.service.ProductCapabilityService;
import com.posadvance.platform.product.internal.uom.UnitOfMeasureStore;

/**
 * Dot 3B Commit 2c (muc 8 phan Customer): ma tran WorkingContext
 * He Thong/Diem ghi 403, Chuoi anh em 404, adopt trung 409
 * PRODUCT_ALREADY_ADOPTED, SKU trung 409 truoc khi khoa Category,
 * SERVICE track_inventory chan, he so < 1 chan, expectedVersion
 * thieu 400, Diem sua store setting anh em 403. Mock in-memory,
 * Muse-side NOT_RUN.
 */
class CustomerProductServiceTest {

    private final ProductRepository products = mock(ProductRepository.class);
    private final MerchantProductAssignmentRepository assignments =
            mock(MerchantProductAssignmentRepository.class);
    private final CategoryQueryApi categoryQueryApi = mock(CategoryQueryApi.class);
    private final ProductCategoryAssignmentQueryApi categoryAssignmentQueryApi =
            mock(ProductCategoryAssignmentQueryApi.class);
    private final ProductCategoryAssignmentWriteApi categoryAssignmentWriteApi =
            mock(ProductCategoryAssignmentWriteApi.class);
    private final UnitOfMeasureApi unitOfMeasureApi = mock(UnitOfMeasureApi.class);
    private final VatClassificationApi vatClassificationApi =
            mock(VatClassificationApi.class);
    private final MediaAssetApi mediaAssetApi = mock(MediaAssetApi.class);
    private final ProductCapabilityService capabilityService =
            mock(ProductCapabilityService.class);
    private final ProductPricingInitializationApi pricing =
            mock(ProductPricingInitializationApi.class);
    private final ProductInventoryLookupSpi inventoryLookup =
            mock(ProductInventoryLookupSpi.class);
    private final InventoryTransactionQueryApi inventoryTx =
            mock(InventoryTransactionQueryApi.class);
    private final OrderTransactionQueryApi orderTx =
            mock(OrderTransactionQueryApi.class);
    private final OrganizationBranchApi branches = mock(OrganizationBranchApi.class);
    private final MerchantStoreAssignmentApi merchantStores =
            mock(MerchantStoreAssignmentApi.class);
    private final CurrentActorContextProvider actors =
            mock(CurrentActorContextProvider.class);
    private final ProductAuditWriter auditWriter = mock(ProductAuditWriter.class);
    private final UnitOfMeasureStore unitStore = mock(UnitOfMeasureStore.class);
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final CustomerProductService service = new CustomerProductService(
            products, assignments, categoryQueryApi, categoryAssignmentQueryApi,
            categoryAssignmentWriteApi, unitOfMeasureApi, vatClassificationApi,
            mediaAssetApi, capabilityService, pricing, inventoryLookup, inventoryTx,
            orderTx, branches, merchantStores, actors, auditWriter, unitStore, jdbc);

    @BeforeEach
    void setUp() {
        when(actors.current()).thenReturn(merchantActor());
        when(capabilityService.resolveForMerchant("merchant-1")).thenReturn(
                new ProductCapabilityService.ProductKindCapability("MIXED", true,
                        List.of(ProductKind.GOODS, ProductKind.SERVICE), null,
                        List.of(), null));
    }

    private CurrentActorContext actor(String scope, String merchantId, String storeId,
            String groupId) {
        return new CurrentActorContext(scope, "subject-1", "member-1", merchantId,
                "OWNER", MembershipDomain.MERCHANT, storeId, null, null, 1L,
                null, null, "issuer", "ACTIVE", null, null, groupId, null, null);
    }

    private CurrentActorContext merchantActor() {
        return actor("MERCHANT", "merchant-1", null, "group-1");
    }

    private ProductCreateRequest createRequest() {
        return new ProductCreateRequest("Ca phe", null, "CF1", null, "PCS", "cat-1",
                true, VatClassification.RATE_8, null, null, null,
                ProductKind.GOODS, null);
    }

    private Product ownedProduct() {
        return Product.builder().productId("p1").initialProduct(false)
                .name("Ca phe").baseUomCode("PCS").vatClassificationCode("VAT_8")
                .productKind("GOODS").status("ACTIVE").version(3L).build();
    }

    @Test
    void groupContextWriteIs403() {
        when(actors.current()).thenReturn(actor("GROUP", null, null, "group-1"));
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.create("GROUP", "group-1", createRequest()));
        assertEquals(HttpStatus.FORBIDDEN, ex.getStatus());
        assertEquals("PRODUCT_CONTEXT_READ_ONLY", ex.getErrorCode());
    }

    @Test
    void storeContextCatalogWriteIs403ButOwnStoreSettingSiblingIs403() {
        when(actors.current()).thenReturn(
                actor("STORE", "merchant-1", "store-1", "group-1"));
        assertEquals(HttpStatus.FORBIDDEN, assertThrows(BusinessException.class,
                () -> service.create(null, null, createRequest())).getStatus());
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.updateStoreSetting(null, null, new StoreSettingRequest(
                        "store-2", null, "p1", false, null, null, null, null, null)));
        assertEquals(HttpStatus.FORBIDDEN, ex.getStatus());
        assertEquals("STORE_SCOPE_DENIED", ex.getErrorCode());
    }

    @Test
    void siblingMerchantProductIs404() {
        when(products.findByProductId("p-other"))
                .thenReturn(Optional.of(ownedProduct()));
        when(assignments.existsByMerchantIdAndProductId("merchant-1", "p-other"))
                .thenReturn(false);
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.detail(null, null, "p-other", null));
        assertEquals(HttpStatus.NOT_FOUND, ex.getStatus());
    }

    @Test
    void adoptAlreadyAdoptedIs409() {
        Product template = Product.builder().productId("t1").initialProduct(true)
                .templateCode("SYS_CF").name("Ca phe").status("ACTIVE").build();
        when(products.findByProductId("t1")).thenReturn(Optional.of(template));
        when(assignments.existsByMerchantIdAndSourceProductId("merchant-1", "t1"))
                .thenReturn(true);
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.adopt(null, null, new AdoptRequest("t1", null, null,
                        null, "CF1", null, "cat-1", "PCS", null, "VAT_8", null,
                        "GOODS", true, null, null, null, null, null, null, null)));
        assertEquals(HttpStatus.CONFLICT, ex.getStatus());
        assertEquals("PRODUCT_ALREADY_ADOPTED", ex.getErrorCode());
    }

    @Test
    void duplicateSkuIs409BeforeCategoryLock() {
        when(assignments.existsSkuIgnoreCase("merchant-1", "CF1", null))
                .thenReturn(true);
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.create(null, null, createRequest()));
        assertEquals("PRODUCT_SKU_ALREADY_EXISTS", ex.getErrorCode());
        verify(categoryQueryApi, never())
                .lockAndValidateSelectableCategory(any(), any(), org.mockito.ArgumentMatchers.anyBoolean());
    }

    @Test
    void duplicateSkuAtFlushIs409WithoutRequery() {
        // Race: pre-check qua, flush trung uk_mpa_merchant_sku.
        // Catch khong duoc query lai trong transaction da abort;
        // ma 409 chon theo ten constraint.
        when(unitOfMeasureApi.lockAndValidateSelectableUom("merchant-1", "PCS", false))
                .thenReturn(new UnitOfMeasureApi.UnitDto("PCS", "Cai", "cai",
                        "COUNT", "ACTIVE", 0, false, null, null, 0L, null));
        when(vatClassificationApi.lockAndValidateActiveVat(any()))
                .thenReturn(new VatClassificationApi.VatSummaryView("VAT_8", "RATE_8",
                        "Thue 8%", null, "TAXABLE", null, null, null, null, null,
                        "ACTIVE", 0L, false, true));
        when(products.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
        when(assignments.saveAndFlush(any())).thenThrow(
                new DataIntegrityViolationException(
                        "duplicate key value violates unique constraint "
                                + "\"uk_mpa_merchant_sku\""));
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.create(null, null, createRequest()));
        assertEquals(HttpStatus.CONFLICT, ex.getStatus());
        assertEquals("PRODUCT_SKU_ALREADY_EXISTS", ex.getErrorCode());
        verify(assignments, org.mockito.Mockito.times(1))
                .existsSkuIgnoreCase(any(), any(), any());
    }

    @Test
    void serviceWithTrackInventoryIs400() {
        ProductCreateRequest request = new ProductCreateRequest("Dich vu", null,
                "DV1", null, "PCS", "cat-1", true, VatClassification.RATE_8,
                null, null, null, ProductKind.SERVICE, null);
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.create(null, null, request));
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus());
    }

    @Test
    void unitFactorBelowOneIs400AndServiceBlocksMultiUnit() {
        when(products.findByProductId("p1")).thenReturn(Optional.of(ownedProduct()));
        when(assignments.existsByMerchantIdAndProductId("merchant-1", "p1"))
                .thenReturn(true);
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.createUnit(null, null, "p1", new UnitRequest(
                        "BOX", null, new BigDecimal("0.5"), null, null, null,
                        null, null, null, null)));
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus());
        assertEquals("PRODUCT_UNIT_FACTOR_MUST_BE_AT_LEAST_ONE", ex.getErrorCode());

        Product serviceProduct = ownedProduct();
        serviceProduct.setProductKind("SERVICE");
        when(products.findByProductId("p1")).thenReturn(Optional.of(serviceProduct));
        assertEquals(HttpStatus.CONFLICT, assertThrows(BusinessException.class,
                () -> service.createUnit(null, null, "p1", new UnitRequest(
                        "BOX", null, new BigDecimal("24"), null, null, null,
                        null, null, null, null))).getStatus());
    }

    @Test
    void capabilityErrorsKeepCodeInErrorCodeAndVietnameseMessage() {
        // Chuỗi chỉ bán Hàng hóa (SALES -> GOODS) mà tạo Dịch vụ:
        // errorCode phải là mã máy đọc, message là tiếng Việt,
        // không đảo field như lỗi 2026-12-19.
        when(capabilityService.resolveForMerchant("merchant-1")).thenReturn(
                new ProductCapabilityService.ProductKindCapability("GOODS_ONLY", true,
                        List.of(ProductKind.GOODS), ProductKind.GOODS,
                        List.of("SALES"), null));
        ProductCreateRequest serviceRequest = new ProductCreateRequest("Dich vu", null,
                "DV1", null, "PCS", "cat-1", false, VatClassification.RATE_8,
                null, null, null, ProductKind.SERVICE, null);
        BusinessException notAllowed = assertThrows(BusinessException.class,
                () -> service.create(null, null, serviceRequest));
        assertEquals(HttpStatus.BAD_REQUEST, notAllowed.getStatus());
        assertEquals("PRODUCT_KIND_NOT_ALLOWED_BY_CAPABILITY",
                notAllowed.getErrorCode());
        assertTrue(notAllowed.getMessage().contains("Chuỗi Kinh Doanh"),
                notAllowed.getMessage());

        when(capabilityService.resolveForMerchant("merchant-1")).thenReturn(
                new ProductCapabilityService.ProductKindCapability("UNCONFIGURED",
                        false, List.of(), null, List.of(), null));
        BusinessException unconfigured = assertThrows(BusinessException.class,
                () -> service.create(null, null, createRequest()));
        assertEquals(HttpStatus.CONFLICT, unconfigured.getStatus());
        assertEquals("BUSINESS_CAPABILITY_UNCONFIGURED",
                unconfigured.getErrorCode());
        assertTrue(unconfigured.getMessage().contains("chưa cấu hình"),
                unconfigured.getMessage());
    }

    @Test
    void expectedVersionMissingIs400OnUpdateAndStatus() {
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(BusinessException.class,
                () -> service.update(null, null, "p1", new ProductUpdateRequest(
                        "Ten moi", null, null, null, null, null, null, null, null)))
                .getStatus());
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(BusinessException.class,
                () -> service.changeStatus(null, null, "p1",
                        new StatusRequest("INACTIVE", null, null))).getStatus());
    }
}
