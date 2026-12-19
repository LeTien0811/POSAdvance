package com.posadvance.platform.product.internal.uom;

import com.posadvance.platform.admin.api.AdminPorts;
import com.posadvance.platform.authorization.api.AuthorizationApi;
import com.posadvance.platform.catalog.api.dto.PriceQuoteRequest;
import com.posadvance.platform.catalog.api.dto.PriceQuoteResponse;
import com.posadvance.platform.catalog.api.price.PriceCalculationApi;
import com.posadvance.platform.common.context.AuthenticatedIdentity;
import com.posadvance.platform.common.context.InvitationIdentityProvider;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.group.api.GroupCapabilityApi.Capability;
import com.posadvance.platform.inventory.api.InventoryReservationApi;
import com.posadvance.platform.inventory.api.dto.PosSaleDeductItemRequest;
import com.posadvance.platform.inventory.api.dto.PosSaleDeductRequest;
import com.posadvance.platform.inventory.api.dto.PosSaleDeductResponse;
import com.posadvance.platform.inventory.api.dto.PosSaleItemCostSnapshot;
import com.posadvance.platform.merchant.api.dto.ActivitiesRequest;
import com.posadvance.platform.merchant.api.dto.CreateMerchantRequest;
import com.posadvance.platform.merchant.internal.dto.GroupOrganizationSetupRequest;
import com.posadvance.platform.merchant.internal.dto.GroupSetupWizardRequest;
import com.posadvance.platform.merchant.internal.service.event.MerchantOperatorRegistrationService;
import com.posadvance.platform.order.internal.dto.request.CreateOrderItemRequest;
import com.posadvance.platform.order.internal.dto.request.CreateOrderRequest;
import com.posadvance.platform.order.internal.entity.Order;
import com.posadvance.platform.order.internal.entity.OrderItem;
import com.posadvance.platform.order.internal.repository.OrderRepository;
import com.posadvance.platform.order.internal.service.OrderService;
import com.posadvance.platform.price.api.enums.PriceTaxBasis;
import com.posadvance.platform.product.api.AtomicProductCreateApi;
import com.posadvance.platform.product.api.UnitOfMeasureApi;
import com.posadvance.platform.product.api.enums.ProductKind;
import com.posadvance.platform.product.api.enums.VatClassification;
import com.posadvance.platform.product.internal.service.ProductCapabilityService;
import com.posadvance.platform.product.internal.service.ProductManagementService;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * Kiểm thử tích hợp thật CP-02 trên PostgreSQL 15 disposable (không mock repository):
 * - Fresh Flyway -> V5.72 & Upgrade V5.71 -> V5.72 giữ nguyên dữ liệu legacy.
 * - Capability-driven ProductKind (GOODS_ONLY / MIXED / UNCONFIGURED) & SERVICE tracked guard.
 * - Reclassification guard khi có dependency & Legacy productKind NULL trả PRODUCT_KIND_REQUIRED.
 * - System Product Template Adoption & Atomic Rollback.
 * - System UOM ownership, INACTIVE unit, dimension lock & Product conversion validations.
 * - Checkout theo đơn vị bán quy cách -> Inventory nhận baseQuantity, snapshot OrderItem bất biến,
 *   và chặn PRICE_NOT_CONFIGURED khi chưa có giá tường minh.
 * - Cross-tenant isolation & Shift Gate (enforce=true) chặn nhân viên ngoài ca.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@org.springframework.test.annotation.DirtiesContext(classMode = org.springframework.test.annotation.DirtiesContext.ClassMode.AFTER_CLASS)
@TestPropertySource(properties = {
        "spring.datasource.username=qa_core_user",
        "spring.datasource.password=qa_core_pass",
        "spring.jpa.hibernate.ddl-auto=validate",
        "spring.flyway.enabled=true",
        "spring.security.oauth2.resourceserver.jwt.issuer-uri=http://127.0.0.1:18080/realms/posadvance-qa",
        "spring.security.oauth2.resourceserver.jwt.jwk-set-uri=http://127.0.0.1:18080/jwks",
        "spring.kafka.listener.auto-startup=false",
        "outbox.publisher.enabled=false",
        "notification.delivery.enabled=false",
        "staff.invitation.web-url=https://portal.example.test",
        "keycloak.auth-server-url=http://127.0.0.1:18080",
        "keycloak.realm=posadvance-qa",
        "keycloak.client-id=qa",
        "keycloak.client-secret=qa",
        "staff.invitation.token-key=qa-ephemeral-invitation-key-longer-than-32-chars",
        "finance.security.aes-secret-key=0123456789abcdef0123456789abcdef",
        "app.authorization.group-owner-role-code=GROUP_OWNER",
        "finance.operational-shift.enforce=true",
        "posadvance.cash-shift.enabled=true"
})
class ProductAndCanonicalUomIntegrationPgTest {

    private static final String PG_PORT = System.getenv("POSADVANCE_OPERATIONAL_SHIFT_TEST_PG_PORT");
    private static final String PG_URL = "jdbc:postgresql://127.0.0.1:" + PG_PORT + "/order_cp02_fixture";
    private static final String UPGRADE_URL = "jdbc:postgresql://127.0.0.1:" + PG_PORT + "/order_cp02_upgrade";
    private static final String ISSUER = "http://127.0.0.1:18080/realms/posadvance-qa";
    private static final String[] FLYWAY_SCHEMAS = {
            "merchants_schema", "authorization_schema", "catalog_schema",
            "product_schema", "order_schema", "finance_schema", "accounting_schema"
    };

    @Autowired private MerchantOperatorRegistrationService registrationService;
    @Autowired private AtomicProductCreateApi atomicProductCreateApi;
    @Autowired private ProductCapabilityService capabilityService;
    @Autowired private ProductManagementService productManagementService;
    @Autowired private UnitOfMeasureService unitOfMeasureService;
    @Autowired private OrderService orderService;
    @Autowired private OrderRepository orderRepository;
    @Autowired private AuthorizationApi authorizationApi;
    @Autowired private JdbcTemplate jdbc;

    @MockitoBean private InvitationIdentityProvider invitationIdentityProvider;
    @MockitoBean private InventoryReservationApi inventoryReservationApi;
    @MockitoBean private PriceCalculationApi priceCalculationApi;
    @MockitoBean private AdminPorts.AuthorizationPort systemAuthorizationPort;

    @DynamicPropertySource
    static void postgresFixture(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> PG_URL);
    }

    @BeforeAll
    static void checkPgAvailable() {
        Assumptions.assumeTrue(PG_PORT != null && PG_PORT.matches("[0-9]+"),
                "Cần POSADVANCE_OPERATIONAL_SHIFT_TEST_PG_PORT cho kiểm thử PostgreSQL");
        boolean reachable = false;
        try (Socket s = new Socket()) {
            s.connect(new InetSocketAddress("127.0.0.1", Integer.parseInt(PG_PORT)), 1000);
            reachable = true;
        } catch (Exception ignored) {
        }
        Assumptions.assumeTrue(reachable, "Không kết nối được PostgreSQL disposable");
    }

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    void flywayUpgradeFromV571ToV572SeedsCanonicalUnitsAndPreservesLegacyData() {
        DriverManagerDataSource ds = new DriverManagerDataSource(UPGRADE_URL, "qa_core_user", "qa_core_pass");
        Flyway.configure().dataSource(ds)
                .defaultSchema("merchants_schema")
                .schemas(FLYWAY_SCHEMAS)
                .cleanDisabled(true)
                .target("5.71")
                .load()
                .migrate();

        JdbcTemplate upgJdbc = new JdbcTemplate(ds);
        String legacyProdId = "legacy-p-" + UUID.randomUUID();
        upgJdbc.update("""
                INSERT INTO product_schema.products
                    (product_id, name, unit_code, status, product_kind, created_at, updated_at, version)
                VALUES (?, 'Hang cu chua phan loai', 'LON_CU', 'ACTIVE', NULL, now(), now(), 0)
                """, legacyProdId);

        Flyway.configure().dataSource(ds)
                .defaultSchema("merchants_schema")
                .schemas(FLYWAY_SCHEMAS)
                .cleanDisabled(true)
                .target("latest")
                .load()
                .migrate();

        Integer uomCount = upgJdbc.queryForObject("SELECT count(*) FROM product_schema.units_of_measure", Integer.class);
        assertNotNull(uomCount);
        assertTrue(uomCount >= 22, "Phải seed đủ danh mục đơn vị tính chuẩn SYSTEM");

        // Dữ liệu legacy KHÔNG bị tự backfill product_kind hoặc tự ánh xạ unit_code.
        assertNull(upgJdbc.queryForObject(
                "SELECT product_kind FROM product_schema.products WHERE product_id = ?",
                Object.class, legacyProdId));
        assertEquals("LON_CU", upgJdbc.queryForObject(
                "SELECT unit_code FROM product_schema.products WHERE product_id = ?",
                String.class, legacyProdId));

        assertEquals(1, upgJdbc.queryForObject("""
                SELECT count(*) FROM authorization_schema.permissions
                WHERE code = 'SYSTEM_UNIT_MANAGEMENT' AND permission_scope = 'SYSTEM' AND status = 'ACTIVE'
                """, Integer.class));
    }

    @Test
    void productKindCapabilityUomConversionCheckoutSnapshotAndSecurityEndToEnd() {
        ensureSeed();

        // 1. Tạo Merchant A (chỉ SALES -> GOODS_ONLY) và Merchant B độc lập (cross-tenant).
        String salesActivityId = jdbc.queryForObject(
                "SELECT activities_id FROM merchants_schema.business_activities WHERE group_code = 'SALES' LIMIT 1",
                String.class);
        String serviceActivityId = jdbc.queryForObject(
                "SELECT activities_id FROM merchants_schema.business_activities WHERE group_code = 'SERVICE' LIMIT 1",
                String.class);

        String ownerASub = "cp02-owner-a-" + UUID.randomUUID();
        bindActor(ownerASub, null, null, null, null);
        var groupA = registrationService.registerGroupOwner(
                wizard(ownerASub, List.of(new ActivitiesRequest(salesActivityId, true))), UUID.randomUUID());
        String merchantA = groupA.merchantId();
        String storeA = groupA.storeId();
        String ownerAMem = jdbc.queryForObject(
                "SELECT member_id FROM membership_schema.member_working_context WHERE working_id = ?",
                String.class, groupA.workingId());

        String ownerBSub = "cp02-owner-b-" + UUID.randomUUID();
        bindActor(ownerBSub, null, null, null, null);
        var groupB = registrationService.registerGroupOwner(
                wizard(ownerBSub, List.of(new ActivitiesRequest(salesActivityId, true))), UUID.randomUUID());
        String merchantB = groupB.merchantId();
        String ownerBMem = jdbc.queryForObject(
                "SELECT member_id FROM membership_schema.member_working_context WHERE working_id = ?",
                String.class, groupB.workingId());

        String catId = insertSystemCategory("CAT-CP02-" + UUID.randomUUID().toString().substring(0, 6));

        // 2. Capability GOODS_ONLY: tự chọn GOODS, chặn SERVICE và chặn SERVICE tracked.
        bindActor(ownerASub, merchantA, ownerAMem, "GROUP", null);
        var capA = capabilityService.resolveForCurrentMerchant();
        assertEquals("GOODS_ONLY", capA.mode());
        assertEquals(ProductKind.GOODS, capA.defaultKind());

        assertEquals("SERVICE_INVENTORY_NOT_ALLOWED", assertThrows(BusinessException.class, () ->
                atomicProductCreateApi.create(new AtomicProductCreateApi.Command(
                        "DV Sai", null, "SKU-ERR-1", null, "SESSION", catId, true,
                        VatClassification.RATE_8, new BigDecimal("100000"), PriceTaxBasis.INCLUSIVE_TAX, "VND",
                        ProductKind.SERVICE))).getMessage());

        assertEquals("PRODUCT_KIND_NOT_ALLOWED_BY_CAPABILITY", assertThrows(BusinessException.class, () ->
                atomicProductCreateApi.create(new AtomicProductCreateApi.Command(
                        "DV Ngoai Pham Vi", null, "SKU-ERR-2", null, "SESSION", catId, false,
                        VatClassification.RATE_8, new BigDecimal("100000"), PriceTaxBasis.INCLUSIVE_TAX, "VND",
                        ProductKind.SERVICE))).getMessage());

        // Tạo GOODS tracked & GOODS untracked hợp lệ với đơn vị chuẩn BOTTLE.
        var goodsTracked = atomicProductCreateApi.create(new AtomicProductCreateApi.Command(
                "Nuoc suoi 500ml", "Nuoc tinh khiet", "SKU-WATER-1", "893000000001", "BOTTLE", catId, true,
                VatClassification.RATE_8, new BigDecimal("10000"), PriceTaxBasis.INCLUSIVE_TAX, "VND",
                ProductKind.GOODS));
        var goodsUntracked = atomicProductCreateApi.create(new AtomicProductCreateApi.Command(
                "Ly giay dung 1 lan", null, "SKU-CUP-1", null, "PIECE", catId, false,
                VatClassification.RATE_8, new BigDecimal("2000"), PriceTaxBasis.INCLUSIVE_TAX, "VND",
                ProductKind.GOODS));
        assertNotNull(goodsTracked.productId());
        assertNotNull(goodsUntracked.productId());

        // 3. System UOM ownership (Dot 3A): actor Customer goi
        // createSystemUnit bi 403 (khong con header X-Admin-Scope tu
        // khai); don vi SYS_CRATE seed thang DB roi ngung de kiem
        // chung chan dung don vi INACTIVE o duoi.
        assertThrows(BusinessException.class, () -> unitOfMeasureService.createSystemUnit(
                new UnitOfMeasureService.CreateSystemUnitCommand(
                        "SYS_CRATE", "Két", "két", "PACKAGING", 0, false, null, null,
                        null, "PgTest tao don vi he thong")));
        jdbc.update("""
                INSERT INTO product_schema.units_of_measure
                    (code, display_name, symbol, unit_group, status, decimal_precision,
                     allow_fractional, version, created_by, updated_by, created_at, updated_at)
                VALUES ('SYS_CRATE', 'Két', 'két', 'PACKAGING', 'INACTIVE', 0,
                        false, 0, 'pgtest', 'pgtest', now(), now())
                ON CONFLICT (code) DO UPDATE SET status = 'INACTIVE'
                """);
        assertEquals("INACTIVE", unitOfMeasureService.findUnit("SYS_CRATE")
                .orElseThrow().status());

        // Chặn tạo Product hoặc Conversion với đơn vị INACTIVE.
        assertEquals("UNIT_INACTIVE", assertThrows(BusinessException.class, () ->
                atomicProductCreateApi.create(new AtomicProductCreateApi.Command(
                        "Bia Ket", null, "SKU-CRATE", null, "SYS_CRATE", catId, true,
                        VatClassification.RATE_10, new BigDecimal("300000"), PriceTaxBasis.INCLUSIVE_TAX, "VND",
                        ProductKind.GOODS))).getMessage());

        // Don vi BOTTLE da tham chieu: actor Customer sua qua duong
        // System bi 403; khoa dimension khi da phu thuoc duoc kiem
        // chung o UomTwoLayerServiceTest (mock) Dot 3A.
        var bottleUnit = unitOfMeasureService.findUnit("BOTTLE").orElseThrow();
        assertEquals("SYSTEM_PERMISSION_DENIED", assertThrows(BusinessException.class, () ->
                unitOfMeasureService.updateSystemUnit("BOTTLE",
                        new UnitOfMeasureService.UpdateSystemUnitCommand(
                                bottleUnit.version(), null, "Chai", "chai", "MASS", 0, false,
                                null, null, null, "PgTest sua don vi"))).getMessage());

        // 4. Product Unit Conversion: tạo PACK=6, CARTON=24; chặn trùng, factor<=0, sai chiều KG->LITER.
        var packConv = unitOfMeasureService.createProductConversion(goodsTracked.productId(),
                new UnitOfMeasureService.UpsertProductConversionCommand("PACK", new BigDecimal("6"), null, null));
        var cartonConv = unitOfMeasureService.createProductConversion(goodsTracked.productId(),
                new UnitOfMeasureService.UpsertProductConversionCommand("CARTON", new BigDecimal("24"), null, null));
        assertEquals(0, new BigDecimal("24").compareTo(cartonConv.conversionFactor()));
        assertEquals("DUPLICATE_PRODUCT_UNIT_CONVERSION", assertThrows(BusinessException.class, () ->
                unitOfMeasureService.createProductConversion(goodsTracked.productId(),
                        new UnitOfMeasureService.UpsertProductConversionCommand("PACK", new BigDecimal("6"), null, null))).getMessage());
        assertEquals("INVALID_CONVERSION_FACTOR", assertThrows(BusinessException.class, () ->
                unitOfMeasureService.createProductConversion(goodsTracked.productId(),
                        new UnitOfMeasureService.UpsertProductConversionCommand("BOX", BigDecimal.ZERO, null, null))).getMessage());

        // Tạo sản phẩm KG rồi thử quy đổi sang LITER -> INCOMPATIBLE_UNIT_DIMENSION.
        var kgProduct = atomicProductCreateApi.create(new AtomicProductCreateApi.Command(
                "Gao ST25", null, "SKU-RICE", null, "KG", catId, true,
                VatClassification.KCT, new BigDecimal("35000"), PriceTaxBasis.INCLUSIVE_TAX, "VND",
                ProductKind.GOODS));
        assertEquals("INCOMPATIBLE_UNIT_DIMENSION", assertThrows(BusinessException.class, () ->
                unitOfMeasureService.createProductConversion(kgProduct.productId(),
                        new UnitOfMeasureService.UpsertProductConversionCommand("LITER", new BigDecimal("1"), null, null))).getMessage());

        // 5. Checkout theo đơn vị quy cách: chưa cấu hình giá CARTON -> PRICE_NOT_CONFIGURED (không tự nhân 10000*24).
        stubInventoryAndBasePrice(merchantA, storeA, goodsTracked.productId(), new BigDecimal("10000"));
        bindActor(ownerASub, merchantA, ownerAMem, "GROUP", storeA);
        CreateOrderRequest unpricedCartonOrder = CreateOrderRequest.builder()
                .storeId(storeA)
                .paymentMethod("CASH")
                .idempotencyKey("idem-unpriced-carton")
                .items(List.of(new CreateOrderItemRequest(goodsTracked.productId(), new BigDecimal("2"), null, "CARTON")))
                .build();
        assertEquals("PRICE_NOT_CONFIGURED", assertThrows(BusinessException.class, () ->
                orderService.createOrder(unpricedCartonOrder, merchantA)).getMessage());

        // Số lượng thập phân cho CARTON (allowFractional=false) bị từ chối.
        CreateOrderRequest fractionalCartonOrder = CreateOrderRequest.builder()
                .storeId(storeA)
                .paymentMethod("CASH")
                .idempotencyKey("idem-frac-carton")
                .items(List.of(new CreateOrderItemRequest(goodsTracked.productId(), new BigDecimal("1.5"), null, "CARTON")))
                .build();
        assertEquals("INVALID_FRACTIONAL_QUANTITY", assertThrows(BusinessException.class, () ->
                orderService.createOrder(fractionalCartonOrder, merchantA)).getMessage());

        // Cấu hình giá tường minh cho CARTON (220,000 VND) -> Checkout 2 CARTON thành công!
        bindActor(ownerASub, merchantA, ownerAMem, "GROUP", null);
        unitOfMeasureService.upsertSellingUnitPrice(storeA, goodsTracked.productId(), "CARTON", new BigDecimal("220000"), "VND");

        bindActor(ownerASub, merchantA, ownerAMem, "GROUP", storeA);
        CreateOrderRequest cartonOrderReq = CreateOrderRequest.builder()
                .storeId(storeA)
                .paymentMethod("CASH")
                .idempotencyKey("idem-carton-ok")
                .items(List.of(new CreateOrderItemRequest(goodsTracked.productId(), new BigDecimal("2"), null, "CARTON")))
                .build();
        var createdOrder = orderService.createOrder(cartonOrderReq, merchantA);
        assertEquals(0, new BigDecimal("440000").compareTo(createdOrder.getTotalAmount()));

        // Xác minh Inventory nhận chính xác 48 BOTTLE (2 CARTON * 24).
        ArgumentCaptor<PosSaleDeductRequest> deductCaptor = ArgumentCaptor.forClass(PosSaleDeductRequest.class);
        verify(inventoryReservationApi, atLeastOnce()).deductForSale(deductCaptor.capture());
        PosSaleDeductItemRequest deductedItem = deductCaptor.getValue().getItems().getFirst();
        assertEquals(0, new BigDecimal("48").compareTo(deductedItem.getQuantity()));

        // Xác minh snapshot OrderItem bất biến ngay cả sau khi Merchant đổi tỷ lệ CARTON 24 -> 30.
        bindActor(ownerASub, merchantA, ownerAMem, "GROUP", null);
        unitOfMeasureService.updateProductConversion(goodsTracked.productId(), cartonConv.id(),
                new UnitOfMeasureService.UpsertProductConversionCommand(null, new BigDecimal("30"), "ACTIVE", cartonConv.version()));

        Order persistedOrder = orderRepository.findById(createdOrder.getId()).orElseThrow();
        OrderItem savedItem = persistedOrder.getItems().getFirst();
        assertEquals("BOTTLE", savedItem.getBaseUnit());
        assertEquals("CARTON", savedItem.getSellingUnit());
        assertEquals(0, new BigDecimal("2").compareTo(savedItem.getSellingQuantity()));
        assertEquals(0, new BigDecimal("24").compareTo(savedItem.getConversionFactor()));
        assertEquals(0, new BigDecimal("48").compareTo(savedItem.getBaseQuantity()));
        assertEquals(cartonConv.id(), savedItem.getUnitConversionId());
        assertEquals(0L, savedItem.getUnitConversionVersion());

        // 6. Reclassification Guard: thêm SERVICE activity để thành MIXED, nhưng sản phẩm đã có đơn bị khóa đổi loại!
        jdbc.update("""
                INSERT INTO merchants_schema.merchant_business_activities (id, merchant_id, activities_id, is_primary, created_at, updated_at)
                VALUES (?, ?, ?, false, now(), now())
                """, UUID.randomUUID().toString(), merchantA, serviceActivityId);
        assertEquals("MIXED", capabilityService.resolveForMerchant(merchantA).mode());
        assertEquals("PRODUCT_RECLASSIFICATION_BLOCKED", assertThrows(BusinessException.class, () ->
                productManagementService.updateProduct(goodsTracked.productId(),
                        new ProductManagementService.UpdateProductWithKindCommand(
                                null, null, null, null, null, null, ProductKind.SERVICE, false))).getMessage());
        assertEquals("BASE_UNIT_CHANGE_NOT_ALLOWED", assertThrows(BusinessException.class, () ->
                productManagementService.updateProduct(goodsTracked.productId(),
                        new ProductManagementService.UpdateProductWithKindCommand(
                                null, null, null, null, "PIECE", null, null, null))).getMessage());

        // Legacy productKind NULL: checkout bị chặn PRODUCT_KIND_REQUIRED; reclassify NULL -> GOODS thành công!
        String legacyProdId = insertLegacyProduct(merchantA, catId, "LON_CU");
        assertEquals(1, unitOfMeasureService.listLegacyUnmappedProducts().size());
        bindActor(ownerASub, merchantA, ownerAMem, "GROUP", storeA);
        CreateOrderRequest legacyOrder = CreateOrderRequest.builder()
                .storeId(storeA).paymentMethod("CASH").idempotencyKey("idem-legacy-null")
                .items(List.of(new CreateOrderItemRequest(legacyProdId, BigDecimal.ONE))).build();
        assertEquals("PRODUCT_KIND_REQUIRED", assertThrows(BusinessException.class, () ->
                orderService.createOrder(legacyOrder, merchantA)).getMessage());

        bindActor(ownerASub, merchantA, ownerAMem, "GROUP", null);
        var classified = productManagementService.updateProduct(legacyProdId,
                new ProductManagementService.UpdateProductWithKindCommand(
                        null, null, null, null, null, null, ProductKind.GOODS, false));
        assertEquals("GOODS", classified.productKind());

        // 7. System Product Template Adoption & Atomic Rollback.
        String templateId = insertSystemTemplate(catId, "BOTTLE", null);
        long countBeforeFail = jdbc.queryForObject("SELECT count(*) FROM product_schema.products", Long.class);
        assertThrows(BusinessException.class, () -> productManagementService.adoptSystemTemplate(
                templateId, new ProductManagementService.AdoptTemplateCommand(
                        catId, ProductKind.GOODS, true, VatClassification.RATE_8,
                        BigDecimal.ZERO, PriceTaxBasis.INCLUSIVE_TAX, "VND", null, null, null)));
        assertEquals(countBeforeFail, jdbc.queryForObject("SELECT count(*) FROM product_schema.products", Long.class),
                "Adoption lỗi giá phải rollback nguyên tử không để lại Product mồ côi");

        var adopted = productManagementService.adoptSystemTemplate(
                templateId, new ProductManagementService.AdoptTemplateCommand(
                        catId, ProductKind.GOODS, true, VatClassification.RATE_8,
                        new BigDecimal("15000"), PriceTaxBasis.INCLUSIVE_TAX, "VND", "SKU-ADOPT-1", null, null));
        assertNotNull(adopted.productId());
        // Template gốc vẫn giữ nguyên product_kind = NULL (không bị sửa bởi Merchant).
        assertNull(jdbc.queryForObject(
                "SELECT product_kind FROM product_schema.products WHERE product_id = ?", Object.class, templateId));

        // 8. Cross-tenant isolation: Merchant B không đọc/sửa được Product hay Conversion của Merchant A.
        bindActor(ownerBSub, merchantB, ownerBMem, "GROUP", null);
        assertEquals("PRODUCT_NOT_FOUND", assertThrows(BusinessException.class, () ->
                productManagementService.getProductDetail(goodsTracked.productId())).getMessage());
        assertEquals("PRODUCT_NOT_FOUND", assertThrows(BusinessException.class, () ->
                unitOfMeasureService.listProductConversions(goodsTracked.productId(), false)).getMessage());

        // 9. Shift Gate (enforce=true): nhân viên Store ngoài ca bị chặn OPERATIONAL_SHIFT_REQUIRED trên PRODUCT_CATALOG.
        String staffRoleId = insertGroupRole(groupA.groupId(), "STORE", List.of("PRODUCT_CATALOG", "POS_OPERATION"));
        String staffId = insertStoreStaff(storeA, staffRoleId);
        bindActor(staffId, merchantA, staffId, "STORE", storeA);
        var decision = authorizationApi.authorize("PRODUCT_CATALOG", "PRODUCT", goodsTracked.productId(), merchantA, storeA);
        assertFalse(decision.isAllowed());
        assertEquals("OPERATIONAL_SHIFT_REQUIRED", decision.reason());
    }

    // --- Helpers ---

    private void stubInventoryAndBasePrice(String merchantId, String storeId, String productId, BigDecimal basePrice) {
        when(priceCalculationApi.calculatePrice(any(PriceQuoteRequest.class))).thenAnswer(inv -> {
            PriceQuoteRequest req = inv.getArgument(0);
            BigDecimal qty = req.getQuantity();
            return PriceQuoteResponse.builder()
                    .merchantId(merchantId).storeId(storeId).merchantProductId(req.getMerchantProductId())
                    .quantity(qty).baseUnitPrice(basePrice).unitPriceAfterDiscount(basePrice)
                    .lineTotal(basePrice.multiply(qty)).currencyCode("VND").build();
        });
        when(inventoryReservationApi.deductForSale(any(PosSaleDeductRequest.class))).thenAnswer(inv -> {
            PosSaleDeductRequest req = inv.getArgument(0);
            List<PosSaleItemCostSnapshot> snaps = req.getItems().stream()
                    .map(it -> new PosSaleItemCostSnapshot(
                            it.getOrderItemId(), it.getMerchantProductId(), it.getQuantity(), BigDecimal.ZERO, false, null))
                    .toList();
            return PosSaleDeductResponse.builder().status("SUCCESS").costSnapshots(snaps).build();
        });
    }

    private void ensureSeed() {
        jdbc.update("""
                INSERT INTO merchants_schema.business_activities
                    (activities_id, code, created_at, description, group_code, name, sort_order, status, updated_at)
                VALUES
                    ('act-cp02-sales', 'CP02_SALES', now(), 'Ban le', 'SALES', 'Ban le CP02', 1, 'ACTIVE', now()),
                    ('act-cp02-svc', 'CP02_SVC', now(), 'Dich vu', 'SERVICE', 'Dich vu CP02', 2, 'ACTIVE', now())
                ON CONFLICT (activities_id) DO NOTHING
                """);
        jdbc.update("""
                INSERT INTO authorization_schema.business_roles
                    (role_id, code, name, description, is_system_role, role_scope, status, initial_role, owner_scope, created_at, updated_at, version)
                VALUES ('iam-rbac-04-group-owner', 'GROUP_OWNER', 'Group Owner', 'System Group Owner', false, 'GROUP', 'ACTIVE', true, 'SYSTEM', now(), now(), 0)
                ON CONFLICT (role_id) DO NOTHING
                """);
        for (String code : List.of("GROUP_DIRECTORY", "GROUP_MANAGEMENT", "PRODUCT_MANAGEMENT", "PRODUCT_CATALOG", "PRODUCT_ADOPTION", "POS_OPERATION")) {
            String scope = code.startsWith("GROUP") ? "GROUP" : "STORE";
            jdbc.update("""
                    INSERT INTO authorization_schema.permissions
                        (permission_id, code, action, description, resource, service_code, permission_scope, status, created_at, updated_at)
                    VALUES (?, ?, 'MANAGE', ?, 'PRODUCT', 'POSADVANCE', ?, 'ACTIVE', now(), now())
                    ON CONFLICT (code) DO NOTHING
                    """, "perm-cp02-" + code.toLowerCase(), code, code, scope);
            jdbc.update("""
                    INSERT INTO authorization_schema.role_permissions_assignment
                        (role_permission_id, role_id, permission_id, active, created_by, created_at)
                    SELECT ?, 'iam-rbac-04-group-owner', permission_id, true, 'test-seed', now()
                    FROM authorization_schema.permissions WHERE code = ?
                    ON CONFLICT (role_id, permission_id) DO NOTHING
                    """, "rpa-cp02-" + code.toLowerCase(), code);
        }
    }

    private String insertSystemCategory(String code) {
        String id = "cat-" + UUID.randomUUID();
        jdbc.update("""
                INSERT INTO category_schema.categories
                    (category_id, code, name, description, initial_category, status, sort_order, created_at, updated_at, version)
                VALUES (?, ?, 'Danh muc CP02', 'Test', true, 'ACTIVE', 1, now(), now(), 0)
                """, id, code);
        return id;
    }

    private String insertLegacyProduct(String merchantId, String categoryId, String unitCode) {
        String id = "leg-prod-" + UUID.randomUUID();
        jdbc.update("""
                INSERT INTO product_schema.products
                    (product_id, name, sku, unit_code, status, vat_classification, product_kind, created_at, updated_at, version)
                VALUES (?, 'San pham cu', ?, ?, 'ACTIVE', 'RATE_8', NULL, now(), now(), 0)
                """, id, "SKU-LEG-" + id.substring(0, 6), unitCode);
        jdbc.update("""
                INSERT INTO product_schema.merchant_product_assignment
                    (merchant_product_assignment_id, merchant_id, product_id, track_inventory, created_by, updated_by, created_at, updated_at)
                VALUES (?, ?, ?, true, 'seed', 'seed', now(), now())
                """, UUID.randomUUID().toString(), merchantId, id);
        jdbc.update("""
                INSERT INTO category_schema.merchant_categories_assignment
                    (product_categories_assignment_id, product_id, category_id, created_at, updated_at)
                VALUES (?, ?, ?, now(), now())
                """, UUID.randomUUID().toString(), id, categoryId);
        return id;
    }

    private String insertSystemTemplate(String categoryId, String unitCode, String productKind) {
        String id = "tpl-" + UUID.randomUUID();
        jdbc.update("""
                INSERT INTO product_schema.products
                    (product_id, name, description, unit_code, status, vat_classification, product_kind, created_at, updated_at, version)
                VALUES (?, 'Nuoc ngot mau SYSTEM', 'Template chuan', ?, 'ACTIVE', 'RATE_8', ?, now(), now(), 0)
                """, id, unitCode, productKind);
        jdbc.update("""
                INSERT INTO category_schema.merchant_categories_assignment
                    (product_categories_assignment_id, product_id, category_id, created_at, updated_at)
                VALUES (?, ?, ?, now(), now())
                """, UUID.randomUUID().toString(), id, categoryId);
        return id;
    }

    private String insertGroupRole(String groupId, String scope, List<String> perms) {
        String id = "role-" + UUID.randomUUID();
        jdbc.update("""
                INSERT INTO authorization_schema.business_roles
                    (role_id, code, name, description, is_system_role, role_scope, status, initial_role, owner_scope, owner_id, created_at, updated_at, version)
                VALUES (?, ?, 'CP02 Staff Role', 'CP02 fixture role', false, ?, 'ACTIVE', false, 'GROUP', ?, now(), now(), 0)
                """, id, id, scope, groupId);
        for (String p : perms) {
            jdbc.update("""
                    INSERT INTO authorization_schema.role_permissions_assignment
                        (role_permission_id, role_id, permission_id, active, created_by, created_at)
                    SELECT ?, ?, permission_id, true, 'test-seed', now()
                    FROM authorization_schema.permissions WHERE code = ?
                    ON CONFLICT (role_id, permission_id) DO NOTHING
                    """, UUID.randomUUID().toString(), id, p);
        }
        return id;
    }

    private String insertStoreStaff(String storeId, String roleId) {
        String id = "mem-" + UUID.randomUUID();
        String workId = "wrk-" + UUID.randomUUID();
        jdbc.update("""
                INSERT INTO membership_schema.membership
                    (membership_id, subject, email, first_name, last_name, full_name, status, version, created_at, updated_at)
                VALUES (?, ?, ?, 'NV', 'CP02', 'NV CP02', 'ACTIVE', 0, now(), now())
                """, id, id, id + "@posadvance.test");
        jdbc.update("""
                INSERT INTO membership_schema.member_working_context
                    (working_id, member_id, working_space_id, working_scope, member_type, role_id, working_start,
                     time_zone_id, working_status, invitation_domain, created_by, created_at, version)
                VALUES (?, ?, ?, 'STORE', 'STAFF', ?, current_date, 'Asia/Ho_Chi_Minh', 'WORKING', 'STORE', 'fixture', now(), 0)
                """, workId, id, storeId, roleId);
        return id;
    }

    private void bindActor(String subject, String merchantId, String membershipId, String domain, String storeId) {
        Jwt jwt = Jwt.withTokenValue("tok-" + subject).header("alg", "none").issuer(ISSUER).subject(subject)
                .claim("email_verified", true).claim("email", subject + "@posadvance.test")
                .claim("name", "User " + subject).issuedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(600)).build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt, List.of()));
        when(invitationIdentityProvider.currentVerified()).thenAnswer(inv -> new AuthenticatedIdentity(
                subject, subject + "@posadvance.test", true));
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/api/v1/products");
        if (merchantId != null) req.addHeader("X-Merchant-Id", merchantId);
        if (membershipId != null) req.addHeader("X-Membership-Id", membershipId);
        if (domain != null) req.addHeader("X-Membership-Domain", domain);
        if (storeId != null) req.addHeader("X-Store-Id", storeId);
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(req));
    }

    private GroupSetupWizardRequest wizard(String suffix, List<ActivitiesRequest> acts) {
        var profile = CreateMerchantRequest.builder()
                .displayName("Shop " + suffix).legalName("Cong Ty " + suffix).legalAddress("12 Nguyen Hue")
                .representativeName("Nguyen Van A").phone("0912345678").timeZoneId("Asia/Ho_Chi_Minh").build();
        var store = GroupOrganizationSetupRequest.OptionalStoreSetupRequest.builder()
                .storeName("Store " + suffix).storeAddress("12 Nguyen Hue").storePhone("0912345678")
                .storeType("PHYSICAL_STORE").timeZoneId("Asia/Ho_Chi_Minh").build();
        var org = GroupOrganizationSetupRequest.builder()
                .merchantProfile(profile).store(store).businessActivities(acts).storeBusinessActivities(acts).build();
        return new GroupSetupWizardRequest("Group " + suffix, "Asia/Ho_Chi_Minh", java.util.Set.of(Capability.SALES), org);
    }
}
