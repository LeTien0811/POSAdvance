package com.posadvance.platform.product.internal.customer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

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
import com.posadvance.platform.product.api.UnitOfMeasureApi.UnitDto;
import com.posadvance.platform.product.api.VatClassificationApi;
import com.posadvance.platform.product.api.VatClassificationApi.VatSummaryView;
import com.posadvance.platform.product.api.dto.ProductCreateRequest;
import com.posadvance.platform.product.api.enums.ProductKind;
import com.posadvance.platform.product.api.enums.VatClassification;
import com.posadvance.platform.product.api.spi.ProductInventoryLookupSpi;
import com.posadvance.platform.product.internal.customer.CustomerProductService.AdoptRequest;
import com.posadvance.platform.product.internal.customer.CustomerProductService.StoreSettingRequest;
import com.posadvance.platform.product.internal.customer.CustomerProductService.UnitRequest;
import com.posadvance.platform.product.internal.entity.MerchantProductAssignment;
import com.posadvance.platform.product.internal.entity.Product;
import com.posadvance.platform.product.internal.repository.MerchantProductAssignmentRepository;
import com.posadvance.platform.product.internal.repository.ProductRepository;
import com.posadvance.platform.product.internal.service.ProductAuditWriter;
import com.posadvance.platform.product.internal.service.ProductCapabilityService;
import com.posadvance.platform.product.internal.uom.UnitOfMeasureStore;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Dot 3B Commit 5, bo sung kiem chung muc 8 con thieu (mock
 * in-memory, Muse-side NOT_RUN; rollback DB that do bien
 * @Transactional cua service + PgTest/UAT Owner xac nhan):
 * adopt race luc flush 409 PRODUCT_ALREADY_ADOPTED khong 500,
 * mau thieu UOM/VAT/kind bat khai du, media ATTACH loi khong ghi
 * Product va adopt KEEP khong attach lai media SYSTEM, he so thap
 * phan khi base khong thap phan 400, barcode trung 409, bat ban
 * san pham INACTIVE tai Diem 409.
 */
class CustomerProductCommit5VerificationTest {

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
        when(actors.current()).thenReturn(new CurrentActorContext(
                "MERCHANT", "subject-1", "member-1", "merchant-1", "OWNER",
                MembershipDomain.MERCHANT, null, null, null, 1L, null, null,
                "issuer", "ACTIVE", null, null, "group-1", null, null));
        when(capabilityService.resolveForMerchant("merchant-1")).thenReturn(
                new ProductCapabilityService.ProductKindCapability("MIXED", true,
                        List.of(ProductKind.GOODS, ProductKind.SERVICE), null,
                        List.of(), null));
        when(unitOfMeasureApi.lockAndValidateSelectableUom(
                eq("merchant-1"), eq("PCS"), anyBoolean()))
                .thenReturn(unit("PCS", false));
        when(vatClassificationApi.lockAndValidateActiveVat("VAT_8"))
                .thenReturn(new VatSummaryView("VAT_8", "RATE_8", "VAT 8%",
                        null, "TAXABLE", new BigDecimal("8.00"),
                        new BigDecimal("0.08"), null, LocalDate.of(2026, 1, 1),
                        null, "ACTIVE", 0L, false, true));
    }

    private UnitDto unit(String code, boolean allowFractional) {
        return new UnitDto(code, code, code, "COUNT", "ACTIVE", 0,
                allowFractional, null, null, 0L, OffsetDateTime.now(),
                "SYSTEM", null, false);
    }

    private Product template(String imageUrl) {
        return Product.builder().productId("t1").initialProduct(true)
                .templateCode("SYS_CF").name("Ca phe").status("ACTIVE")
                .imageUrl(imageUrl).build();
    }

    private AdoptRequest adoptRequest(String imageAction, String imagePublicId) {
        return new AdoptRequest("t1", null, null, null, "CF1", null, "cat-1",
                "PCS", null, "VAT_8", null, "GOODS", true, imageAction,
                imagePublicId, null, null, null, null, null);
    }

    @Test
    void adoptFlushRaceIs409AlreadyAdoptedNot500() {
        when(products.findByProductId("t1"))
                .thenReturn(Optional.of(template(null)));
        // Check truoc chua thay (dong thang chua commit), luc flush
        // unique (merchant_id, source_product_id) chan -> 409 dung ma.
        when(assignments.existsByMerchantIdAndSourceProductId("merchant-1", "t1"))
                .thenReturn(false, true);
        when(products.saveAndFlush(any(Product.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(assignments.saveAndFlush(any(MerchantProductAssignment.class)))
                .thenThrow(new DataIntegrityViolationException("uk_mpa_merchant_source"));
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.adopt(null, null, adoptRequest("KEEP", null)));
        assertEquals(HttpStatus.CONFLICT, ex.getStatus());
        assertEquals("PRODUCT_ALREADY_ADOPTED", ex.getErrorCode());
        verify(mediaAssetApi, never()).verifyAndAttach(any(), any(), any(),
                any(), any());
    }

    @Test
    void adoptTemplateMissingUomVatKindRequiresMerchantToDeclare() {
        when(products.findByProductId("t1"))
                .thenReturn(Optional.of(template(null)));
        // Mau thieu UOM/VAT/kind, Merchant khong khai -> chan truoc
        // khi khoa/ghi, khong bia mac dinh.
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.adopt(null, null, new AdoptRequest("t1", null,
                        null, null, "CF1", null, "cat-1", null, null, null,
                        null, null, true, "KEEP", null, null, null, null,
                        null, null)));
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus());
        verify(products, never()).saveAndFlush(any(Product.class));
        verify(categoryQueryApi, never()).lockAndValidateSelectableCategory(
                any(), any(), anyBoolean());
    }

    @Test
    void createAttachFailurePropagatesAndWritesNoProduct() {
        ProductCreateRequest request = new ProductCreateRequest("Ca phe", null,
                "CF1", null, "PCS", "cat-1", true, VatClassification.RATE_8,
                null, null, null, ProductKind.GOODS, null, null, null,
                "ATTACH", "media-1", null, null);
        when(mediaAssetApi.verifyAndAttach(eq("MERCHANT"), eq("merchant-1"),
                eq("media-1"), eq("PRODUCT"), any()))
                .thenThrow(new BusinessException("MEDIA_NOT_FOUND",
                        HttpStatus.NOT_FOUND));
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.create(null, null, request));
        assertEquals(HttpStatus.NOT_FOUND, ex.getStatus());
        // productId sinh truoc attach, loi attach lan truyen ra bien
        // @Transactional (rollback), khong ghi Product/assignment.
        ArgumentCaptor<String> entityId = ArgumentCaptor.forClass(String.class);
        verify(mediaAssetApi).verifyAndAttach(eq("MERCHANT"), eq("merchant-1"),
                eq("media-1"), eq("PRODUCT"), entityId.capture());
        assertFalse(entityId.getValue().isBlank());
        verify(products, never()).saveAndFlush(any(Product.class));
        verify(assignments, never())
                .saveAndFlush(any(MerchantProductAssignment.class));
    }

    @Test
    void adoptKeepInheritsImageWithoutAttachingSystemMedia() {
        when(products.findByProductId("t1")).thenReturn(
                Optional.of(template("https://cdn.example/template.jpg")));
        when(products.saveAndFlush(any(Product.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(assignments.saveAndFlush(any(MerchantProductAssignment.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        // Dung sau khi ghi de bat Product da luu: dong base trung
        // barcode -> 409, nhung anh ke thua da nam tren Product.
        org.mockito.Mockito.doThrow(
                new org.springframework.dao.DuplicateKeyException("barcode"))
                .when(unitStore).upsertBaseConversion(any(), any(), any(), any(),
                        any());
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.adopt(null, null, adoptRequest("KEEP", null)));
        assertEquals("PRODUCT_BARCODE_ALREADY_EXISTS", ex.getErrorCode());
        ArgumentCaptor<Product> saved = ArgumentCaptor.forClass(Product.class);
        verify(products).saveAndFlush(saved.capture());
        assertEquals("https://cdn.example/template.jpg",
                saved.getValue().getImageUrl());
        assertFalse(saved.getValue().isTemplate());
        verify(mediaAssetApi, never()).verifyAndAttach(any(), any(), any(),
                any(), any());
    }

    @Test
    void decimalFactorRejectedWhenBaseNotFractional() {
        Product owned = Product.builder().productId("p1").initialProduct(false)
                .name("Ca phe").baseUomCode("PCS").vatClassificationCode("VAT_8")
                .productKind("GOODS").status("ACTIVE").version(1L).build();
        when(products.findByProductId("p1")).thenReturn(Optional.of(owned));
        when(assignments.existsByMerchantIdAndProductId("merchant-1", "p1"))
                .thenReturn(true);
        when(unitOfMeasureApi.lockAndValidateSelectableUom(
                eq("merchant-1"), eq("BOX"), anyBoolean()))
                .thenReturn(unit("BOX", false));
        when(unitOfMeasureApi.findSummariesByCodes(eq("merchant-1"), any()))
                .thenReturn(Map.of("PCS", unit("PCS", false)));
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.createUnit(null, null, "p1", new UnitRequest(
                        "BOX", null, new BigDecimal("2.5"), null, null, null,
                        null, null, null, null)));
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus());
        assertEquals("PRODUCT_UNIT_FACTOR_MUST_BE_INTEGER", ex.getErrorCode());
    }

    @Test
    void duplicateBarcodeIs409BeforeLocks() {
        when(unitStore.existsActiveBarcodeExcludingUnit(
                eq("merchant-1"), eq("8930001"), eq(""), eq("")))
                .thenReturn(true);
        ProductCreateRequest request = new ProductCreateRequest("Ca phe", null,
                "CF1", "8930001", "PCS", "cat-1", true,
                VatClassification.RATE_8, null, null, null, ProductKind.GOODS,
                null);
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.create(null, null, request));
        assertEquals(HttpStatus.CONFLICT, ex.getStatus());
        assertEquals("PRODUCT_BARCODE_ALREADY_EXISTS", ex.getErrorCode());
        verify(categoryQueryApi, never()).lockAndValidateSelectableCategory(
                any(), any(), anyBoolean());
    }

    @Test
    void enablingSellingForInactiveProductAtStoreIs409() {
        Product inactive = Product.builder().productId("p1")
                .initialProduct(false).name("Ca phe").baseUomCode("PCS")
                .vatClassificationCode("VAT_8").productKind("GOODS")
                .status("INACTIVE").version(2L).build();
        when(merchantStores.existsActiveStoreForMerchant("merchant-1", "store-1"))
                .thenReturn(true);
        when(products.findByProductId("p1")).thenReturn(Optional.of(inactive));
        when(products.findByProductIdForUpdate("p1"))
                .thenReturn(Optional.of(inactive));
        when(assignments.existsByMerchantIdAndProductId("merchant-1", "p1"))
                .thenReturn(true);
        when(assignments.findByMerchantIdAndProductIdForUpdate(
                "merchant-1", "p1")).thenReturn(Optional.of(
                        MerchantProductAssignment.builder()
                                .merchantId("merchant-1").productId("p1")
                                .trackInventory(true).build()));
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.updateStoreSetting(null, null,
                        new StoreSettingRequest("store-1", null, "p1", true,
                                true, null, null, null, null)));
        assertEquals(HttpStatus.CONFLICT, ex.getStatus());
        assertEquals("PRODUCT_INACTIVE_CANNOT_ENABLE_SELLING",
                ex.getErrorCode());
    }
}
