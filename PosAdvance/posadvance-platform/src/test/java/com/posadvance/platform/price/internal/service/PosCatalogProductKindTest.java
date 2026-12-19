package com.posadvance.platform.price.internal.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.posadvance.platform.product.internal.service.ProductCapabilityService;
import com.posadvance.platform.product.api.UnitOfMeasureApi;
import org.springframework.jdbc.core.JdbcTemplate;
import com.posadvance.platform.authorization.api.AuthorizationApi;
import com.posadvance.platform.catalog.api.dto.ProductSummaryDto;
import com.posadvance.platform.category.api.CategoryQueryApi;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.context.MembershipDomain;
import com.posadvance.platform.common.security.SecurityUtils;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;
import com.posadvance.platform.price.api.dto.management.PricingRowDto;
import com.posadvance.platform.price.api.dto.management.PricingView;
import com.posadvance.platform.price.internal.entity.MerchantProductBasePrice;
import com.posadvance.platform.price.internal.repository.MerchantProductBasePriceRepository;
import com.posadvance.platform.price.internal.repository.ProductPriceHistoryRepository;
import com.posadvance.platform.price.internal.repository.StoreProductBasePriceRepository;
import com.posadvance.platform.product.api.MerchantProductQueryApi;
import com.posadvance.platform.product.api.ProductConfigurationApi;
import com.posadvance.platform.product.api.enums.InventoryTrackingMode;
import com.posadvance.platform.product.api.enums.ProductKind;
import com.posadvance.platform.product.api.enums.VatClassification;
import com.posadvance.platform.product.internal.entity.MerchantProductAssignment;
import com.posadvance.platform.product.internal.entity.Product;
import com.posadvance.platform.product.internal.entity.ProductConfigurationSnapshot;
import com.posadvance.platform.product.internal.repository.MerchantProductAssignmentRepository;
import com.posadvance.platform.product.internal.repository.ProductConfigurationSnapshotRepository;
import com.posadvance.platform.product.internal.repository.ProductRepository;
import com.posadvance.platform.product.internal.service.AtomicProductCreateApiImpl;
import com.posadvance.platform.product.internal.service.ProductCatalogAdapterImpl;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * ORD-PKG-02: Kiểm chứng phân loại productKind (GOODS/SERVICE) độc lập tồn
 * kho/VAT,
 * sửa lỗi PricingRowDto.storeId=null trên view STORE, và chặn sản phẩm giới hạn
 * Store khác.
 */
class PosCatalogProductKindTest {

        private static final String MERCHANT_ID = "merchant-1";
        private static final String STORE_A = "store-a";
        private static final String STORE_B = "store-b";
        private static final String SUBJECT = "sub-store-staff-1";
        private static final String ISSUER = "https://auth.test/realms/BanHangSo";

        @AfterEach
        void tearDown() {
                SecurityContextHolder.clearContext();
                RequestContextHolder.resetRequestAttributes();
        }

        private void bindActor(String storeId) {
                Jwt jwt = Jwt.withTokenValue("tok")
                                .header("alg", "none")
                                .subject(SUBJECT)
                                .issuer(ISSUER)
                                .claim("sub", SUBJECT)
                                .claim("email_verified", true)
                                .build();
                SecurityContextHolder.getContext().setAuthentication(
                                new JwtAuthenticationToken(jwt, List.of(() -> "ROLE_USER")));
                CurrentActorContext actor = new CurrentActorContext(
                                "STORE", SUBJECT, "mem-1", MERCHANT_ID, "STORE_STAFF",
                                MembershipDomain.STORE, storeId, null, null, 1L, null, null,
                                ISSUER, "ACTIVE", "bind-1", 1L, "group-1", "working-1", "role-1");
                MockHttpServletRequest req = new MockHttpServletRequest();
                req.setAttribute(SecurityUtils.ATTR_CURRENT_ACTOR_CONTEXT, actor);
                RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(req));
        }

        @Test
        void storeViewResolvesMerchantWideAndBlocksForeignStoreRestriction() {
                bindActor(STORE_A);

                MerchantProductQueryApi merchantProducts = mock(MerchantProductQueryApi.class);
                MerchantQueryApi merchantQueryApi = mock(MerchantQueryApi.class);
                CategoryQueryApi categoryQueryApi = mock(CategoryQueryApi.class);
                MerchantProductBasePriceRepository merchantPrices = mock(MerchantProductBasePriceRepository.class);
                StoreProductBasePriceRepository storePrices = mock(StoreProductBasePriceRepository.class);
                CurrentActorContextProvider actors = mock(CurrentActorContextProvider.class);

                when(merchantQueryApi.isStoreActive(MERCHANT_ID, STORE_A)).thenReturn(true);
                when(merchantQueryApi.isStoreAssignedAndActive("mem-1", STORE_A)).thenReturn(true);

                ProductSummaryDto goodsTracked = new ProductSummaryDto(
                                "p-goods-tracked", MERCHANT_ID, null, "cat-1", "Cà phê hạt", "SKU-GT",
                                "Túi", true, "ACTIVE", null, "GOODS", "RATE_8");
                ProductSummaryDto goodsUntracked = new ProductSummaryDto(
                                "p-goods-untracked", MERCHANT_ID, null, "cat-1", "Ly giấy", "SKU-GU",
                                "Cái", false, "ACTIVE", null, "GOODS", "RATE_8");
                ProductSummaryDto serviceItem = new ProductSummaryDto(
                                "p-service", MERCHANT_ID, null, "cat-1", "Pha chế tại bàn", "SKU-SV",
                                "Lần", false, "ACTIVE", null, "SERVICE", "RATE_10");
                ProductSummaryDto historicalLegacy = new ProductSummaryDto(
                                "p-legacy-null", MERCHANT_ID, null, "cat-1", "Hàng cũ chưa phân loại", "SKU-LEG",
                                "Cái", false, "ACTIVE", null, null, "KCT");
                ProductSummaryDto foreignStoreOnly = new ProductSummaryDto(
                                "p-store-b", MERCHANT_ID, STORE_B, "cat-1", "Sản phẩm riêng Store B", "SKU-B",
                                "Cái", true, "ACTIVE", null, "GOODS", "RATE_8");

                when(merchantProducts.searchProductsForPricing(eq(MERCHANT_ID), eq(STORE_A), any(), any(), any(), any(),
                                any()))
                                .thenReturn(new PageImpl<>(List.of(
                                                goodsTracked, goodsUntracked, serviceItem, historicalLegacy,
                                                foreignStoreOnly)));
                when(categoryQueryApi.getCategoryNames(Set.of("cat-1"))).thenReturn(Map.of("cat-1", "Đồ uống"));

                when(merchantPrices.findByMerchantIdAndMerchantProductIdIn(eq(MERCHANT_ID), any())).thenReturn(List.of(
                                MerchantProductBasePrice.builder().merchantProductId("p-goods-tracked")
                                                .baseSalePrice(new BigDecimal("120000")).status("ACTIVE").build(),
                                MerchantProductBasePrice.builder().merchantProductId("p-goods-untracked")
                                                .baseSalePrice(new BigDecimal("5000")).status("ACTIVE").build(),
                                MerchantProductBasePrice.builder().merchantProductId("p-service")
                                                .baseSalePrice(new BigDecimal("30000")).status("ACTIVE").build(),
                                MerchantProductBasePrice.builder().merchantProductId("p-legacy-null")
                                                .baseSalePrice(new BigDecimal("15000")).status("ACTIVE").build(),
                                MerchantProductBasePrice.builder().merchantProductId("p-store-b")
                                                .baseSalePrice(new BigDecimal("99000")).status("ACTIVE").build()));
                when(storePrices.findByMerchantIdAndStoreIdAndMerchantProductIdInAndStatus(eq(MERCHANT_ID), eq(STORE_A),
                                any(), eq("ACTIVE")))
                                .thenReturn(List.of());

                PricingManagementService service = new PricingManagementService(
                                merchantProducts, merchantQueryApi, categoryQueryApi, merchantPrices, storePrices,
                                mock(ProductPriceHistoryRepository.class), mock(PriceHistoryService.class),
                                mock(AuthorizationApi.class), actors);

                Page<PricingRowDto> result = service.getPrices(
                                PricingView.STORE, STORE_A, null, null, null, null, PageRequest.of(0, 20));
                List<PricingRowDto> rows = result.getContent();

                assertEquals(5, rows.size());

                // 1. GOODS tracked merchant-wide -> storeId được phân giải sang STORE_A,
                // restrictedStoreId=null
                PricingRowDto r0 = rows.get(0);
                assertEquals(STORE_A, r0.storeId());
                assertNull(r0.restrictedStoreId());
                assertEquals("GOODS", r0.productKind());
                assertEquals(Boolean.TRUE, r0.trackInventory());
                assertEquals("RATE_8", r0.vatClassification());
                assertEquals(0, new BigDecimal("120000").compareTo(r0.effectivePrice()));

                // 2. GOODS untracked -> vẫn là GOODS dù trackInventory=false
                PricingRowDto r1 = rows.get(1);
                assertEquals(STORE_A, r1.storeId());
                assertEquals("GOODS", r1.productKind());
                assertEquals(Boolean.FALSE, r1.trackInventory());

                // 3. SERVICE -> productKind=SERVICE, trackInventory=false, VAT giữ nguyên
                // RATE_10
                PricingRowDto r2 = rows.get(2);
                assertEquals(STORE_A, r2.storeId());
                assertEquals("SERVICE", r2.productKind());
                assertEquals(Boolean.FALSE, r2.trackInventory());
                assertEquals("RATE_10", r2.vatClassification());

                // 4. Dữ liệu lịch sử -> không tự gán UNTRACKED thành SERVICE
                PricingRowDto r3 = rows.get(3);
                assertEquals(STORE_A, r3.storeId());
                assertNull(r3.productKind());
                assertEquals(Boolean.FALSE, r3.trackInventory());
                assertEquals("KCT", r3.vatClassification());

                // 5. Sản phẩm giới hạn Store B -> bị chặn hiệu lực tại Store A
                // (effectivePrice=null, STORE_SCOPE_MISMATCH)
                PricingRowDto r4 = rows.get(4);
                assertEquals(STORE_B, r4.storeId());
                assertEquals(STORE_B, r4.restrictedStoreId());
                assertNull(r4.effectivePrice());
                assertEquals("STORE_SCOPE_MISMATCH", r4.priceSource());
                assertFalse(r4.hasOverride());
        }

        @Test
        void pinCurrentSnapshotsProductKindAndHistoricalPreservesNull() {
                MerchantProductAssignmentRepository assignments = mock(MerchantProductAssignmentRepository.class);
                ProductRepository products = mock(ProductRepository.class);
                ProductConfigurationSnapshotRepository snapshots = mock(ProductConfigurationSnapshotRepository.class);
                MerchantQueryApi merchants = mock(MerchantQueryApi.class);
                MerchantProductQueryApi queries = mock(MerchantProductQueryApi.class);

                when(merchants.isStoreActive(MERCHANT_ID, STORE_A)).thenReturn(true);
                when(assignments.lockByMerchantIdAndProductIdIn(MERCHANT_ID, List.of("prod-svc")))
                                .thenReturn(List.of(MerchantProductAssignment.builder()
                                                .merchantId(MERCHANT_ID).productId("prod-svc").trackInventory(false)
                                                .build()));
                when(products.findByProductId("prod-svc")).thenReturn(Optional.of(Product.builder()
                                .productId("prod-svc").name("Massage").unitCode("Lần").status("ACTIVE")
                                .productKind("SERVICE").vatClassification("RATE_10").build()));
                when(snapshots.save(any())).thenAnswer(inv -> inv.getArgument(0));

                ProductCatalogAdapterImpl adapter = new ProductCatalogAdapterImpl(
                                queries, assignments, products, snapshots, merchants);

                ProductConfigurationApi.Snapshot pinned = adapter.pinCurrent(MERCHANT_ID, STORE_A, "prod-svc");
                assertEquals("SERVICE", pinned.productKind());
                assertEquals(InventoryTrackingMode.UNTRACKED, pinned.trackingMode());

                // Historical null productKind remains null (never auto-classified)
                UUID cfgId = UUID.randomUUID();
                when(snapshots.findById(cfgId)).thenReturn(Optional.of(ProductConfigurationSnapshot.builder()
                                .configurationId(cfgId).merchantId(MERCHANT_ID).storeId(STORE_A)
                                .productId("prod-old").trackingMode("UNTRACKED").unitCode("Cái").productKind(null)
                                .build()));
                ProductConfigurationApi.Snapshot historical = adapter.historical(MERCHANT_ID, STORE_A, "prod-old",
                                cfgId);
                assertNull(historical.productKind());
        }

        @Test
        void atomicCreatePersistsProductKindIndependentlyFromTrackInventory() {
                ProductRepository products = mock(ProductRepository.class);
                MerchantProductAssignmentRepository assignments = mock(MerchantProductAssignmentRepository.class);
                var categoryWrite = mock(com.posadvance.platform.category.api.ProductCategoryAssignmentWriteApi.class);
                var categoryQuery = mock(com.posadvance.platform.category.api.ProductCategoryAssignmentQueryApi.class);
                var pricingInit = mock(
                                com.posadvance.platform.catalog.api.product.ProductPricingInitializationApi.class);
                CurrentActorContextProvider actors = mock(CurrentActorContextProvider.class);

                when(actors.current()).thenReturn(new CurrentActorContext(
                                "MERCHANT", SUBJECT, "mem-1", MERCHANT_ID, "MERCHANT_OWNER",
                                MembershipDomain.MERCHANT, null, null, null, 1L, null, null,
                                "https://auth.test", "ACTIVE", "bind-1", 1L, "group-1", "working-1", "role-1"));
                when(assignments.findByMerchantId(MERCHANT_ID)).thenReturn(List.of());
                when(products.save(any())).thenAnswer(inv -> {
                        Product p = inv.getArgument(0);
                        p.setProductId("prod-new-1");
                        return p;
                });

                var capabilities = mock(ProductCapabilityService.class);
                var units = mock(UnitOfMeasureApi.class);
                var jdbc = mock(JdbcTemplate.class);

                when(capabilities.resolveForMerchant(MERCHANT_ID))
                                .thenReturn(
                                                new ProductCapabilityService.ProductKindCapability(
                                                                "GOODS_ONLY",
                                                                true,
                                                                List.of(ProductKind.GOODS),
                                                                ProductKind.GOODS,
                                                                List.of("SALES"),
                                                                null));

                when(units.lockAndValidateSelectableUom(eq(MERCHANT_ID), eq("Cái"),
                                                eq(false)))
                                .thenReturn(new UnitOfMeasureApi.UnitDto(
                                                "PCS", "Cái", "cái", "COUNT", "ACTIVE",
                                                0, false, null, null, 1L, null));

                var impl = new AtomicProductCreateApiImpl(
                                products,
                                assignments,
                                mock(com.posadvance.platform.category.api.CategoryQueryApi.class),
                                categoryWrite,
                                categoryQuery,
                                pricingInit,
                                actors,
                                capabilities,
                                units,
                                jdbc);
                var res = impl.create(new com.posadvance.platform.product.api.AtomicProductCreateApi.Command(
                                "Bao bì", null, "SKU-BB", null, "Cái", "cat-1",
                                false, VatClassification.RATE_8, new BigDecimal("5000"), null, "VND",
                                ProductKind.GOODS));

                assertEquals("prod-new-1", res.productId());
                org.mockito.ArgumentCaptor<Product> prodCaptor = org.mockito.ArgumentCaptor.forClass(Product.class);
                org.mockito.Mockito.verify(products).save(prodCaptor.capture());
                assertEquals("GOODS", prodCaptor.getValue().getProductKind());
                org.mockito.ArgumentCaptor<MerchantProductAssignment> assignCaptor = org.mockito.ArgumentCaptor
                                .forClass(MerchantProductAssignment.class);
                org.mockito.Mockito.verify(assignments).save(assignCaptor.capture());
                assertEquals(Boolean.FALSE, assignCaptor.getValue().getTrackInventory());
        }
}
