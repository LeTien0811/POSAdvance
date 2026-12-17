package com.posadvance.platform.finance.internal.shift;

import com.posadvance.platform.catalog.api.dto.PriceQuoteRequest;
import com.posadvance.platform.catalog.api.dto.PriceQuoteResponse;
import com.posadvance.platform.catalog.api.dto.ProductSummaryDto;
import com.posadvance.platform.catalog.api.enums.PriceSource;
import com.posadvance.platform.common.context.AuthenticatedIdentity;
import com.posadvance.platform.common.context.InvitationIdentityProvider;
import com.posadvance.platform.common.context.MembershipDomain;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.finance.api.FinancePermissions;
import com.posadvance.platform.finance.api.event.PaymentCompletedEvent;
import com.posadvance.platform.finance.internal.PaymentServiceImpl;
import com.posadvance.platform.group.api.GroupCapabilityApi.Capability;
import com.posadvance.platform.inventory.api.InventoryHoldApi;
import com.posadvance.platform.inventory.api.InventoryReservationApi;
import com.posadvance.platform.inventory.api.dto.PosSaleDeductRequest;
import com.posadvance.platform.inventory.api.dto.PosSaleDeductResponse;
import com.posadvance.platform.inventory.api.dto.PosSaleItemCostSnapshot;
import com.posadvance.platform.merchant.api.dto.ActivitiesRequest;
import com.posadvance.platform.merchant.api.dto.CreateMerchantRequest;
import com.posadvance.platform.merchant.internal.dto.GroupOrganizationSetupRequest;
import com.posadvance.platform.merchant.internal.dto.GroupSetupWizardRequest;
import com.posadvance.platform.merchant.internal.service.event.MerchantOperatorRegistrationService;
import com.posadvance.platform.order.internal.dto.request.ConfirmDirectPaymentRequest;
import com.posadvance.platform.order.internal.dto.request.CreateOrderItemRequest;
import com.posadvance.platform.order.internal.dto.request.CreateOrderRequest;
import com.posadvance.platform.order.internal.dto.response.OrderResponse;
import com.posadvance.platform.order.internal.enums.OrderStatus;
import com.posadvance.platform.order.internal.repository.OrderRepository;
import com.posadvance.platform.order.internal.service.OrderService;
import com.posadvance.platform.price.internal.service.PricingFacadeImpl;
import com.posadvance.platform.product.internal.service.ProductCatalogAdapterImpl;
import com.posadvance.platform.store.api.StoreWriteApi;
import com.posadvance.platform.store.api.dto.StoreCreateRequest;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.dao.DataIntegrityViolationException;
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
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;

/**
 * Kiểm thử tích hợp thật với Spring transaction + PostgreSQL 15 + Flyway cho
 * CP-01A / DEC-ORD-21:
 * nâng cấp V5.67 & V5.70 -> V5.71, biên thời hạn authorizedUntil dùng Clock xác
 * định,
 * gia hạn ca + audit bất biến, lock-wait qua deadline, race
 * Checkout/CashConfirm/Extend vs StartClosing,
 * đóng ca CashShift khi hết hạn/qua ngày, InventoryHoldApi gate và hủy
 * WorkingContext.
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
class OperationalShiftIntegrationPgTest {

        private static final String PG_PORT = System.getenv("POSADVANCE_OPERATIONAL_SHIFT_TEST_PG_PORT");
        private static final String PG_URL = "jdbc:postgresql://127.0.0.1:" + PG_PORT + "/order_cp01a_fixture";
        private static final String UPGRADE_URL = "jdbc:postgresql://127.0.0.1:" + PG_PORT + "/order_cp01a_upgrade";
        private static final String V570_UPGRADE_URL = "jdbc:postgresql://127.0.0.1:" + PG_PORT
                        + "/order_cp01a_v570_upgrade";
        private static final String ISSUER = "http://127.0.0.1:18080/realms/posadvance-qa";
        private static final String[] FLYWAY_SCHEMAS = {
                        "merchants_schema", "authorization_schema", "catalog_schema", "product_schema",
                        "order_schema", "finance_schema", "accounting_schema"
        };

        private static final class MutableClock extends Clock {
                private final AtomicReference<Instant> current = new AtomicReference<>();

                void set(Instant next) {
                        current.set(next);
                }

                void reset() {
                        current.set(null);
                }

                @Override
                public ZoneId getZone() {
                        return ZoneOffset.UTC;
                }

                @Override
                public Clock withZone(ZoneId zone) {
                        return this;
                }

                @Override
                public Instant instant() {
                        Instant fixed = current.get();
                        return fixed != null ? fixed : Instant.now();
                }
        }

        private static final MutableClock TEST_CLOCK = new MutableClock();

        @TestConfiguration
        static class TestClockConfig {
                @Bean
                @Primary
                Clock operationalShiftTestClock() {
                        return TEST_CLOCK;
                }
        }

        @Autowired
        private MerchantOperatorRegistrationService registrationService;
        @Autowired
        private StoreWriteApi storeWriteApi;
        @Autowired
        private OperationalShiftService operationalShiftService;
        @Autowired
        private CashShiftService cashShiftService;
        @Autowired
        private OrderService orderService;
        @Autowired
        private OrderRepository orderRepository;
        @Autowired
        private InventoryHoldApi inventoryHoldApi;
        @Autowired
        private JdbcTemplate jdbc;
        @Autowired
        private PlatformTransactionManager transactionManager;

        @MockitoBean
        private InvitationIdentityProvider invitationIdentityProvider;
        @MockitoBean
        private InventoryReservationApi inventoryReservationApi;
        @MockitoSpyBean
        private ProductCatalogAdapterImpl catalogAdapter;
        @MockitoSpyBean
        private PricingFacadeImpl pricingFacade;
        @MockitoSpyBean
        private PaymentServiceImpl paymentService;

        private final AtomicReference<CountDownLatch> pausePricingLatch = new AtomicReference<>();
        private final AtomicReference<CountDownLatch> releasePricingLatch = new AtomicReference<>();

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
        void tearDownTest() {
                TEST_CLOCK.reset();
                clearThreadContext();
        }

        private void clearThreadContext() {
                SecurityContextHolder.clearContext();
                RequestContextHolder.resetRequestAttributes();
        }

        @Test
        void flywayUpgradeFromV567AndV570ToV571PreservesBaselineAndKeepsLegacyDeadlinesNull() {
                // 1. Upgrade V5.67 -> V5.71 với dữ liệu nền.
                DriverManagerDataSource ds567 = new DriverManagerDataSource(UPGRADE_URL, "qa_core_user",
                                "qa_core_pass");
                Flyway.configure().dataSource(ds567)
                                .defaultSchema("merchants_schema")
                                .schemas(FLYWAY_SCHEMAS)
                                .cleanDisabled(true)
                                .target("5.67")
                                .load()
                                .migrate();

                JdbcTemplate upgradeJdbc = new JdbcTemplate(ds567);
                String actId = "act-upg-" + UUID.randomUUID();
                upgradeJdbc.update(
                                """
                                                INSERT INTO merchants_schema.business_activities
                                                    (activities_id, code, created_at, description, group_code, name, sort_order, status, updated_at)
                                                VALUES (?, ?, now(), 'Baseline Activity', 'RETAIL', 'Ban le', 1, 'ACTIVE', now())
                                                """,
                                actId, "CODE_" + actId.substring(0, 12));
                // Seed sẵn các role chuẩn trước V5.71 theo contract iam-rbac-04 / system role,
                // cùng 1 custom role để kiểm tra không cấp nhầm.
                upgradeJdbc.update(
                                """
                                                INSERT INTO authorization_schema.business_roles
                                                    (role_id, code, name, description, is_system_role, role_scope, status, initial_role, owner_scope, owner_id, created_at, updated_at, version)
                                                VALUES
                                                    ('iam-rbac-04-group-owner', 'GROUP_OWNER', 'Chủ Group', 'Group Owner', false, 'GROUP', 'ACTIVE', true, 'SYSTEM', NULL, now(), now(), 0),
                                                    ('sys-store-manager', 'STORE_MANAGER', 'Store Manager', 'Store Manager', true, 'SYSTEM', 'ACTIVE', true, 'SYSTEM', NULL, now(), now(), 0),
                                                    ('sys-cashier', 'CASHIER', 'Cashier', 'Cashier', true, 'SYSTEM', 'ACTIVE', true, 'SYSTEM', NULL, now(), now(), 0),
                                                    ('custom-role-upg', 'CUSTOM_MANAGER', 'Custom Manager', 'Custom', false, 'STORE', 'ACTIVE', false, 'GROUP', 'grp-custom-upg', now(), now(), 0)
                                                ON CONFLICT (role_id) DO NOTHING
                                                """);

                Flyway.configure().dataSource(ds567)
                                .defaultSchema("merchants_schema")
                                .schemas(FLYWAY_SCHEMAS)
                                .cleanDisabled(true)
                                .target("latest")
                                .load()
                                .migrate();

                assertEquals(4, upgradeJdbc.queryForObject("""
                                SELECT count(*) FROM merchants_schema.flyway_schema_history
                                WHERE version IN ('5.68', '5.69', '5.70', '5.71') AND success = true
                                """, Integer.class));
                assertEquals(1, upgradeJdbc.queryForObject(
                                "SELECT count(*) FROM merchants_schema.business_activities WHERE activities_id = ?",
                                Integer.class, actId));
                assertTrue(Boolean.TRUE.equals(upgradeJdbc.queryForObject("""
                                SELECT EXISTS (
                                    SELECT 1 FROM pg_indexes
                                    WHERE schemaname = 'finance_schema'
                                      AND tablename = 'operational_shift'
                                      AND indexname = 'uq_operational_shift_active'
                                )
                                """, Boolean.class)));
                assertTrue(Boolean.TRUE.equals(upgradeJdbc.queryForObject("""
                                SELECT EXISTS (
                                    SELECT 1 FROM pg_tables
                                    WHERE schemaname = 'finance_schema'
                                      AND tablename = 'operational_shift_extension_audit'
                                )
                                """, Boolean.class)));
                assertEquals(3, upgradeJdbc.queryForObject("""
                                SELECT count(*) FROM authorization_schema.permissions
                                WHERE code IN ('OPERATIONAL_SHIFT_EXEMPT', 'POS_OPERATION', 'PRICE_CATALOG')
                                  AND status = 'ACTIVE'
                                """, Integer.class));
                assertEquals(3, upgradeJdbc.queryForObject(
                                """
                                                SELECT count(*) FROM authorization_schema.role_permissions_assignment rp
                                                JOIN authorization_schema.business_roles r ON r.role_id = rp.role_id
                                                JOIN authorization_schema.permissions p ON p.permission_id = rp.permission_id
                                                WHERE r.code = 'GROUP_OWNER' AND r.owner_scope = 'SYSTEM' AND r.owner_id IS NULL
                                                  AND rp.active = true
                                                  AND p.code IN ('CASH_SHIFT_MANAGEMENT', 'CASH_SHIFT_RECONCILIATION', 'OPERATIONAL_SHIFT_EXEMPT')
                                                """,
                                Integer.class));
                assertEquals(3, upgradeJdbc.queryForObject(
                                """
                                                SELECT count(*) FROM authorization_schema.role_permissions_assignment rp
                                                JOIN authorization_schema.business_roles r ON r.role_id = rp.role_id
                                                JOIN authorization_schema.permissions p ON p.permission_id = rp.permission_id
                                                WHERE r.code = 'STORE_MANAGER' AND r.is_system_role = true AND r.owner_scope = 'SYSTEM'
                                                  AND rp.active = true
                                                  AND p.code IN ('CASH_SHIFT_MANAGEMENT', 'CASH_SHIFT_RECONCILIATION', 'OPERATIONAL_SHIFT_EXEMPT')
                                                """,
                                Integer.class));
                assertEquals(0, upgradeJdbc.queryForObject(
                                """
                                                SELECT count(*) FROM authorization_schema.role_permissions_assignment rp
                                                JOIN authorization_schema.business_roles r ON r.role_id = rp.role_id
                                                JOIN authorization_schema.permissions p ON p.permission_id = rp.permission_id
                                                WHERE r.code IN ('CASHIER', 'CUSTOM_MANAGER')
                                                  AND p.code IN ('CASH_SHIFT_MANAGEMENT', 'CASH_SHIFT_RECONCILIATION', 'OPERATIONAL_SHIFT_EXEMPT')
                                                """,
                                Integer.class));

                // 2. Upgrade V5.70 -> V5.71: ca lịch sử không tự bị gán authorized_until giả.
                DriverManagerDataSource ds570 = new DriverManagerDataSource(V570_UPGRADE_URL, "qa_core_user",
                                "qa_core_pass");
                Flyway.configure().dataSource(ds570)
                                .defaultSchema("merchants_schema")
                                .schemas(FLYWAY_SCHEMAS)
                                .cleanDisabled(true)
                                .target("5.70")
                                .load()
                                .migrate();

                JdbcTemplate v570Jdbc = new JdbcTemplate(ds570);
                UUID legacyShiftId = UUID.randomUUID();
                String legacyKey = "leg-" + UUID.randomUUID();
                v570Jdbc.update("""
                                INSERT INTO finance_schema.operational_shift
                                    (id, merchant_id, store_id, membership_id, membership_domain, working_id, subject_id, status, opened_by)
                                VALUES (?, ?, 's-leg', 'mem-leg', 'STORE', 'wrk-leg', 'sub-leg', 'OPEN', 'mgr-leg')
                                """,
                                legacyShiftId, legacyKey);

                Flyway.configure().dataSource(ds570)
                                .defaultSchema("merchants_schema")
                                .schemas(FLYWAY_SCHEMAS)
                                .cleanDisabled(true)
                                .target("latest")
                                .load()
                                .migrate();

                assertNull(v570Jdbc.queryForObject(
                                "SELECT authorized_until FROM finance_schema.operational_shift WHERE id = ?",
                                Object.class, legacyShiftId));
        }

        @Test
        void springTransactionRacesRevocationCrossStoreCallbackAndCashShiftClosing() throws Exception {
                ensureBaselineSeed();
                String ownerSub = "pg-owner-" + UUID.randomUUID();
                bindActor(ownerSub, null, null, null, null);
                String activityId = jdbc.queryForObject(
                                "SELECT activities_id FROM merchants_schema.business_activities ORDER BY code LIMIT 1",
                                String.class);
                var actReq = List.of(new ActivitiesRequest(activityId, true));
                var group = registrationService.registerGroupOwner(validWizard(ownerSub, actReq), UUID.randomUUID());
                String groupId = group.groupId();
                String merchantId = group.merchantId();
                String store1 = group.storeId();
                String ownerMembershipId = jdbc.queryForObject(
                                "SELECT member_id FROM membership_schema.member_working_context WHERE working_id = ?",
                                String.class, group.workingId());

                bindActor(ownerSub, merchantId, ownerMembershipId, "GROUP", null);
                String store2 = storeWriteApi.createStore(
                                StoreCreateRequest.builder().storeName("Branch S2")
                                                .storeCode("S2-" + UUID.randomUUID().toString().substring(0, 6))
                                                .storeAddress("456 Le Loi").storePhone("0909998888")
                                                .storeType("PHYSICAL_STORE").timeZoneId("Asia/Ho_Chi_Minh").build(),
                                merchantId, ownerMembershipId).storeId();

                String managerRoleId = insertGroupRole(groupId, "STORE", List.of(
                                FinancePermissions.CASH_SHIFT_MANAGEMENT,
                                FinancePermissions.CASH_SHIFT_RECONCILIATION,
                                "OPERATIONAL_SHIFT_EXEMPT",
                                "POS_OPERATION",
                                "ORDER_DIRECTORY",
                                "ORDER_PAYMENT_CONFIRM"));
                String staffRoleId = insertGroupRole(groupId, "STORE", List.of(
                                "POS_OPERATION",
                                "PRICE_CATALOG",
                                "ORDER_PAYMENT_CONFIRM_OWN",
                                "INVENTORY_OVERVIEW"));

                MemberFixture manager = insertStoreWorker(store1, managerRoleId, "STAFF");
                MemberFixture otherManager = insertStoreWorker(store1, managerRoleId, "STAFF");
                MemberFixture cashier = insertStoreWorker(store1, staffRoleId, "STAFF");
                String productId = "svc-" + UUID.randomUUID();

                stubServiceProductAndQuote(merchantId, store1, productId, new BigDecimal("50000.0000"));
                OffsetDateTime shiftDeadline = OffsetDateTime.now(ZoneOffset.UTC).plusHours(8);

                // 1. Staff chưa mở ca (kể cả qua Merchant context hay InventoryHoldApi) đều bị
                // chặn OPERATIONAL_SHIFT_REQUIRED.
                bindMember(cashier, merchantId, "STORE", store1);
                BusinessException noShift = assertThrows(BusinessException.class,
                                () -> orderService.createOrder(
                                                cashOrderReq(store1, productId, "no-shift-" + UUID.randomUUID()),
                                                merchantId));
                assertEquals(HttpStatus.FORBIDDEN, noShift.getStatus());
                assertEquals("OPERATIONAL_SHIFT_REQUIRED", assertThrows(BusinessException.class,
                                () -> inventoryHoldApi.availability(merchantId, store1, List.of(productId)))
                                .getMessage());

                bindMember(cashier, merchantId, "MERCHANT", null);
                assertEquals(HttpStatus.FORBIDDEN, assertThrows(BusinessException.class,
                                () -> orderService.createOrder(
                                                cashOrderReq(store1, productId, "bypass-merchant-" + UUID.randomUUID()),
                                                merchantId))
                                .getStatus());

                // Staff tự mở ca -> bị từ chối.
                bindMember(cashier, merchantId, "STORE", store1);
                assertThrows(BusinessException.class, () -> operationalShiftService.openShift(
                                store1, cashier.membershipId(), MembershipDomain.STORE.name(), shiftDeadline));

                // 2. Mở ca đồng thời -> 1 thành công, 1 conflict bởi
                // uq_operational_shift_active; replay Idempotency-Key trả cùng ca.
                OperationalShiftService.ShiftView shift1 = testConcurrentOpen(merchantId, store1, cashier, manager,
                                otherManager, shiftDeadline);
                assertEquals("OPEN", shift1.effectiveStatus());

                bindMember(manager, merchantId, "STORE", store1);
                String openIdemp = "open-idem-" + UUID.randomUUID();
                MemberFixture idempWorker = insertStoreWorker(store1, staffRoleId, "STAFF");
                OperationalShiftService.ShiftView idempOpen1 = operationalShiftService.openShift(
                                store1, idempWorker.membershipId(), MembershipDomain.STORE.name(), shiftDeadline,
                                openIdemp);
                OperationalShiftService.ShiftView idempOpen2 = operationalShiftService.openShift(
                                store1, idempWorker.membershipId(), MembershipDomain.STORE.name(), shiftDeadline,
                                openIdemp);
                assertEquals(idempOpen1.id(), idempOpen2.id());
                operationalShiftService.close(
                                store1,
                                operationalShiftService.startClosing(store1, idempOpen1.id(), idempOpen1.version())
                                                .id(),
                                idempOpen1.version() + 1, null);

                // 2b. Retry Idempotency-Key trong ca OPEN không tạo trùng đơn hàng.
                bindMember(cashier, merchantId, "STORE", store1);
                String idempOpenKey = "idem-open-" + UUID.randomUUID();
                OrderResponse openOrder1 = orderService.createOrder(cashOrderReq(store1, productId, idempOpenKey),
                                merchantId);
                OrderResponse openOrder2 = orderService.createOrder(cashOrderReq(store1, productId, idempOpenKey),
                                merchantId);
                assertEquals(openOrder1.getId(), openOrder2.getId());
                assertEquals(1L, jdbc.queryForObject(
                                "SELECT count(*) FROM order_schema.orders WHERE id = ?", Long.class,
                                openOrder1.getId()));

                // 3. Race Checkout vs StartClosing.
                CountDownLatch checkoutHoldingLock = new CountDownLatch(1);
                CountDownLatch releaseCheckout = new CountDownLatch(1);
                pausePricingLatch.set(checkoutHoldingLock);
                releasePricingLatch.set(releaseCheckout);

                String idempCheckoutKey = "idem-chk-" + UUID.randomUUID();
                OrderResponse[] checkoutOut = new OrderResponse[1];
                try (var pool = Executors.newFixedThreadPool(2)) {
                        Future<OrderResponse> checkoutFuture = pool.submit(() -> {
                                bindMember(cashier, merchantId, "STORE", store1);
                                try {
                                        return orderService.createOrder(
                                                        cashOrderReq(store1, productId, idempCheckoutKey), merchantId);
                                } finally {
                                        clearThreadContext();
                                }
                        });
                        assertTrue(checkoutHoldingLock.await(10, TimeUnit.SECONDS));
                        Future<OperationalShiftService.ShiftView> closeFuture = pool.submit(() -> {
                                bindMember(manager, merchantId, "STORE", store1);
                                try {
                                        return operationalShiftService.startClosing(store1, shift1.id(),
                                                        shift1.version());
                                } finally {
                                        clearThreadContext();
                                }
                        });
                        try {
                                assertThrows(TimeoutException.class, () -> closeFuture.get(250, TimeUnit.MILLISECONDS));
                        } finally {
                                releaseCheckout.countDown();
                        }
                        checkoutOut[0] = checkoutFuture.get(10, TimeUnit.SECONDS);
                        OperationalShiftService.ShiftView closingShift = closeFuture.get(10, TimeUnit.SECONDS);
                        assertEquals("CLOSING", closingShift.status());

                        // Retry sau CLOSING bị chặn fail-closed và không tạo đơn thứ hai.
                        bindMember(cashier, merchantId, "STORE", store1);
                        assertEquals("OPERATIONAL_SHIFT_REQUIRED", assertThrows(BusinessException.class,
                                        () -> orderService.createOrder(
                                                        cashOrderReq(store1, productId, idempCheckoutKey), merchantId))
                                        .getMessage());
                        assertEquals(1L, jdbc.queryForObject(
                                        "SELECT count(*) FROM order_schema.orders WHERE id = ?", Long.class,
                                        checkoutOut[0].getId()));

                        // Gia hạn ca CLOSING phải bị từ chối.
                        bindMember(manager, merchantId, "STORE", store1);
                        assertEquals(HttpStatus.CONFLICT,
                                        assertThrows(BusinessException.class,
                                                        () -> operationalShiftService.extendShift(store1,
                                                                        closingShift.id(), closingShift.version(),
                                                                        shiftDeadline.plusHours(2),
                                                                        "Thu gia han closing", "ext-closing"))
                                                        .getStatus());

                        // Cross-store bị từ chối.
                        bindMember(cashier, merchantId, "STORE", store1);
                        assertThrows(RuntimeException.class, () -> orderService.createOrder(
                                        cashOrderReq(store2, productId, "cross-store-" + UUID.randomUUID()),
                                        merchantId));

                        // Đóng ca không thu tiền mặt -> CLOSED; không cho gia hạn CLOSED.
                        bindMember(manager, merchantId, "STORE", store1);
                        OperationalShiftService.ShiftView closedShift1 = operationalShiftService.close(
                                        store1, closingShift.id(), closingShift.version(), null);
                        assertEquals("CLOSED", closedShift1.status());
                        assertEquals(HttpStatus.CONFLICT, assertThrows(BusinessException.class,
                                        () -> operationalShiftService.extendShift(store1, closedShift1.id(),
                                                        closedShift1.version(),
                                                        shiftDeadline.plusHours(3), "Thu gia han closed", "ext-closed"))
                                        .getStatus());

                        // 4. Provider callback sau khi CLOSED vẫn thành công.
                        UUID transferOrderId = UUID.randomUUID();
                        jdbc.update("""
                                        INSERT INTO order_schema.orders
                                            (id, store_id, merchant_id, order_code, payment_method, total_amount, status,
                                             inventory_fulfillment_mode, created_at)
                                        VALUES (?, ?, ?, ?, 'TRANSFER', 50000.0000, 'PENDING', 'LEGACY_IMMEDIATE', now())
                                        """,
                                        transferOrderId, store1, merchantId,
                                        "ORD-CB-" + UUID.randomUUID().toString().substring(0, 8));
                        clearThreadContext();
                        orderService.markOrderPaidVerified(new PaymentCompletedEvent(
                                        transferOrderId.toString(), merchantId, store1, new BigDecimal("50000.0000"),
                                        "TRANSFER", Instant.now()));
                        assertEquals(OrderStatus.PAID,
                                        orderRepository.findById(transferOrderId).orElseThrow().getStatus());

                        // 5. Ca 2: Race ConfirmDirectPayment vs StartClosing + CashShift closing.
                        bindMember(manager, merchantId, "STORE", store1);
                        OperationalShiftService.ShiftView shift2 = operationalShiftService.openShift(
                                        store1, cashier.membershipId(), MembershipDomain.STORE.name(), shiftDeadline);

                        bindMember(cashier, merchantId, "STORE", store1);
                        OrderResponse order2 = orderService.createOrder(
                                        cashOrderReq(store1, productId, "order-cash-2-" + UUID.randomUUID()),
                                        merchantId);

                        CountDownLatch cashHoldingLock = new CountDownLatch(1);
                        CountDownLatch releaseCash = new CountDownLatch(1);
                        AtomicBoolean pauseCashHook = new AtomicBoolean(true);
                        doAnswer(inv -> {
                                if (pauseCashHook.compareAndSet(true, false)) {
                                        cashHoldingLock.countDown();
                                        assertTrue(releaseCash.await(10, TimeUnit.SECONDS));
                                }
                                return inv.callRealMethod();
                        }).when(paymentService).recordDirectPaymentTransaction(anyString(), anyString(), anyString(),
                                        any(), anyString());

                        Future<OrderResponse> confirmFuture = pool.submit(() -> {
                                bindMember(cashier, merchantId, "STORE", store1);
                                try {
                                        return orderService.confirmDirectPayment(
                                                        order2.getId(), new ConfirmDirectPaymentRequest("CASH", null),
                                                        merchantId);
                                } finally {
                                        clearThreadContext();
                                }
                        });
                        assertTrue(cashHoldingLock.await(10, TimeUnit.SECONDS));
                        Future<OperationalShiftService.ShiftView> close2Future = pool.submit(() -> {
                                bindMember(manager, merchantId, "STORE", store1);
                                try {
                                        return operationalShiftService.startClosing(store1, shift2.id(),
                                                        shift2.version());
                                } finally {
                                        clearThreadContext();
                                }
                        });
                        try {
                                assertThrows(TimeoutException.class,
                                                () -> close2Future.get(250, TimeUnit.MILLISECONDS));
                        } finally {
                                releaseCash.countDown();
                        }
                        assertEquals("PAID", confirmFuture.get(10, TimeUnit.SECONDS).getStatus());
                        OperationalShiftService.ShiftView closingShift2 = close2Future.get(10, TimeUnit.SECONDS);

                        // Còn receipt chưa phân bổ -> close(null) bị từ chối 409.
                        bindMember(manager, merchantId, "STORE", store1);
                        assertEquals("OPERATIONAL_SHIFT_CASH_RECONCILIATION_REQUIRED",
                                        assertThrows(BusinessException.class,
                                                        () -> operationalShiftService.close(store1, closingShift2.id(),
                                                                        closingShift2.version(), null))
                                                        .getMessage());

                        LocalDate bizDate = LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh"));
                        CashShiftView openedCash = operationalShiftService.reconciliation(
                                        store1, closingShift2.id(), closingShift2.version(), bizDate);
                        long movementsBeforeCount = jdbc.queryForObject(
                                        "SELECT count(*) FROM finance_schema.money_movements WHERE merchant_id = ?",
                                        Long.class, merchantId);
                        UUID countReqId = UUID.randomUUID();
                        CashShiftView lockedCash = operationalShiftService.countAndLockCash(
                                        store1, closingShift2.id(), closingShift2.version(),
                                        openedCash.id(), openedCash.revision(),
                                        new BigDecimal("50000.0000"), "Kiem dem cuoi ca chinh xac", true, countReqId);
                        assertEquals("LOCKED", lockedCash.status());
                        assertEquals(lockedCash.id(), operationalShiftService.countAndLockCash(
                                        store1, closingShift2.id(), closingShift2.version(),
                                        openedCash.id(), openedCash.revision(),
                                        new BigDecimal("50000.0000"), "Kiem dem cuoi ca chinh xac", true, countReqId)
                                        .id());
                        assertEquals(movementsBeforeCount, jdbc.queryForObject(
                                        "SELECT count(*) FROM finance_schema.money_movements WHERE merchant_id = ?",
                                        Long.class, merchantId));

                        OperationalShiftService.ShiftView closedShift2 = operationalShiftService.close(
                                        store1, closingShift2.id(), closingShift2.version(), lockedCash.id());
                        assertEquals("CLOSED", closedShift2.status());
                        assertEquals(lockedCash.id(), closedShift2.cashShiftId());

                        // 6. CashShift đã LOCKED trong ngày: mở ca 3 kiểm tiền cùng ngày -> conflict;
                        // đóng 0-CASH hợp lệ.
                        OperationalShiftService.ShiftView shift3 = operationalShiftService.openShift(
                                        store1, cashier.membershipId(), MembershipDomain.STORE.name(), shiftDeadline);
                        OperationalShiftService.ShiftView closingShift3 = operationalShiftService.startClosing(
                                        store1, shift3.id(), shift3.version());
                        assertEquals(HttpStatus.CONFLICT,
                                        assertThrows(BusinessException.class,
                                                        () -> operationalShiftService.reconciliation(store1,
                                                                        closingShift3.id(), closingShift3.version(),
                                                                        bizDate))
                                                        .getStatus());
                        assertEquals("CLOSED", operationalShiftService.close(
                                        store1, closingShift3.id(), closingShift3.version(), null).status());

                        // 7. Ca qua ngày (mở 22:00 hôm qua, thu CASH hôm nay, kết ca hôm nay): đóng ca
                        // hợp lệ không sửa evidence.
                        MemberFixture overnightCashier = insertStoreWorker(store1, staffRoleId, "STAFF");
                        OperationalShiftService.ShiftView overnightShift = operationalShiftService.openShift(
                                        store1, overnightCashier.membershipId(), MembershipDomain.STORE.name(),
                                        shiftDeadline);
                        LocalDate yesterdayDate = bizDate.minusDays(1);
                        Instant yesterday22 = yesterdayDate.atTime(22, 0).atZone(ZoneId.of("Asia/Ho_Chi_Minh"))
                                        .toInstant();
                        jdbc.update("UPDATE finance_schema.operational_shift SET opened_at = ? WHERE id = ?",
                                        Timestamp.from(yesterday22), overnightShift.id());

                        bindMember(overnightCashier, merchantId, "STORE", store1);
                        OrderResponse overnightOrder = orderService.createOrder(
                                        cashOrderReq(store1, productId, "overnight-" + UUID.randomUUID()), merchantId);
                        orderService.confirmDirectPayment(
                                        overnightOrder.getId(), new ConfirmDirectPaymentRequest("CASH", null),
                                        merchantId);

                        bindMember(manager, merchantId, "STORE", store1);
                        OperationalShiftService.ShiftView closingOvernight = operationalShiftService.startClosing(
                                        store1, overnightShift.id(), overnightShift.version());
                        CashShiftView openedOvernight = operationalShiftService.reconciliation(
                                        store1, closingOvernight.id(), closingOvernight.version(), bizDate);
                        CashShiftView lockedOvernight = operationalShiftService.countAndLockCash(
                                        store1, closingOvernight.id(), closingOvernight.version(),
                                        openedOvernight.id(), openedOvernight.revision(),
                                        new BigDecimal("50000.0000"), "Kiem dem ca qua dem", true, UUID.randomUUID());
                        assertEquals("CLOSED", operationalShiftService.close(
                                        store1, closingOvernight.id(), closingOvernight.version(), lockedOvernight.id())
                                        .status());

                        // 8. Thu hồi WorkingContext giữa ca -> fence() & extendShift() fail-closed ngay
                        // lập tức.
                        OperationalShiftService.ShiftView shift4 = operationalShiftService.openShift(
                                        store1, cashier.membershipId(), MembershipDomain.STORE.name(), shiftDeadline);
                        jdbc.update("UPDATE membership_schema.member_working_context SET working_status = 'INACTIVE' WHERE working_id = ?",
                                        cashier.workingId());
                        assertThrows(BusinessException.class, () -> operationalShiftService.extendShift(
                                        store1, shift4.id(), shift4.version(), shiftDeadline.plusHours(1),
                                        "Nhan vien da nghi", "revoked-ext"));
                        bindMember(cashier, merchantId, "STORE", store1);
                        TransactionTemplate tx = new TransactionTemplate(transactionManager);
                        assertThrows(BusinessException.class, () -> tx.executeWithoutResult(
                                        status -> operationalShiftService.fence(merchantId, store1)));
                }
        }

        @Test
        void expirationBoundaryExtensionAuditLockWaitAndExpiredCashShiftClosing() throws Exception {
                ensureBaselineSeed();
                Instant t0 = Instant.parse("2026-12-16T08:00:00Z");
                TEST_CLOCK.set(t0);

                String ownerSub = "pg-exp-owner-" + UUID.randomUUID();
                bindActor(ownerSub, null, null, null, null);
                String activityId = jdbc.queryForObject(
                                "SELECT activities_id FROM merchants_schema.business_activities ORDER BY code LIMIT 1",
                                String.class);
                var actReq = List.of(new ActivitiesRequest(activityId, true));
                var group = registrationService.registerGroupOwner(validWizard(ownerSub, actReq), UUID.randomUUID());
                String groupId = group.groupId();
                String merchantId = group.merchantId();
                String store1 = group.storeId();

                String managerRoleId = insertGroupRole(groupId, "STORE", List.of(
                                FinancePermissions.CASH_SHIFT_MANAGEMENT,
                                FinancePermissions.CASH_SHIFT_RECONCILIATION,
                                "OPERATIONAL_SHIFT_EXEMPT",
                                "POS_OPERATION",
                                "ORDER_DIRECTORY",
                                "ORDER_PAYMENT_CONFIRM"));
                String staffRoleId = insertGroupRole(groupId, "STORE", List.of(
                                "POS_OPERATION",
                                "PRICE_CATALOG",
                                "ORDER_PAYMENT_CONFIRM_OWN"));

                MemberFixture mgr1 = insertStoreWorker(store1, managerRoleId, "STAFF");
                MemberFixture mgr2 = insertStoreWorker(store1, managerRoleId, "STAFF");
                MemberFixture cashier = insertStoreWorker(store1, staffRoleId, "STAFF");
                String productId = "svc-exp-" + UUID.randomUUID();
                stubServiceProductAndQuote(merchantId, store1, productId, new BigDecimal("50000.0000"));

                // Mở ca có deadline t0 + 2 giờ.
                OffsetDateTime deadline1 = OffsetDateTime.ofInstant(t0.plusSeconds(7200), ZoneOffset.UTC);
                bindMember(mgr1, merchantId, "STORE", store1);
                OperationalShiftService.ShiftView shift = operationalShiftService.openShift(
                                store1, cashier.membershipId(), MembershipDomain.STORE.name(), deadline1);

                // #3 Checkout ngay trước deadline (T = deadline - 1s) -> thành công; đúng tại
                // deadline -> từ chối.
                TEST_CLOCK.set(deadline1.toInstant().minusSeconds(1));
                bindMember(cashier, merchantId, "STORE", store1);
                OrderResponse beforeDeadline = orderService.createOrder(
                                cashOrderReq(store1, productId, "before-dl-" + UUID.randomUUID()), merchantId);
                assertNotNull(beforeDeadline.getId());

                // Tạo 1 đơn PENDING để test callback sau khi ca hết hạn.
                UUID cbOrderId = UUID.randomUUID();
                jdbc.update("""
                                INSERT INTO order_schema.orders
                                    (id, store_id, merchant_id, order_code, payment_method, total_amount, status,
                                     inventory_fulfillment_mode, created_at)
                                VALUES (?, ?, ?, ?, 'TRANSFER', 50000.0000, 'PENDING', 'LEGACY_IMMEDIATE', now())
                                """, cbOrderId, store1, merchantId,
                                "ORD-EXP-CB-" + UUID.randomUUID().toString().substring(0, 8));

                TEST_CLOCK.set(deadline1.toInstant());
                assertEquals("OPERATIONAL_SHIFT_REQUIRED", assertThrows(BusinessException.class, () -> orderService
                                .createOrder(cashOrderReq(store1, productId, "at-dl-" + UUID.randomUUID()), merchantId))
                                .getMessage());

                // Ca hết hạn KHÔNG tự đóng, giữ nguyên OPEN trong DB và xuất hiện là EXPIRED
                // trong backlog.
                bindMember(cashier, merchantId, "STORE", store1);
                assertEquals("EXPIRED", operationalShiftService.own(store1).effectiveStatus());
                assertEquals("SHIFT_EXPIRED", operationalShiftService.own(store1).reason());
                bindMember(mgr1, merchantId, "STORE", store1);
                List<OperationalShiftService.ShiftView> backlog = operationalShiftService.list(store1, 0, true);
                assertTrue(backlog.stream()
                                .anyMatch(s -> s.id().equals(shift.id()) && "EXPIRED".equals(s.effectiveStatus())));

                // #11 Provider callback vẫn hoàn tất đơn sau khi ca nhân viên hết hạn.
                clearThreadContext();
                orderService.markOrderPaidVerified(new PaymentCompletedEvent(
                                cbOrderId.toString(), merchantId, store1, new BigDecimal("50000.0000"), "TRANSFER",
                                Instant.now()));
                assertEquals(OrderStatus.PAID, orderRepository.findById(cbOrderId).orElseThrow().getStatus());

                // Nhân viên tự gia hạn -> bị từ chối.
                bindMember(cashier, merchantId, "STORE", store1);
                OffsetDateTime deadline2 = deadline1.plusHours(2);
                assertEquals(HttpStatus.FORBIDDEN,
                                assertThrows(BusinessException.class,
                                                () -> operationalShiftService.extendShift(store1, shift.id(),
                                                                shift.version(), deadline2, "Tu gia han", "self-ext"))
                                                .getStatus());

                // #6 Hai quản lý cùng gia hạn đồng thời cùng expectedVersion -> 1 thắng (tạo
                // audit), 1 conflict 409.
                CountDownLatch extReady = new CountDownLatch(2);
                CountDownLatch extGo = new CountDownLatch(1);
                AtomicReference<OperationalShiftService.ShiftView> extWinner = new AtomicReference<>();
                int[] extConflicts = { 0 };
                try (var pool = Executors.newFixedThreadPool(2)) {
                        Future<?> f1 = pool.submit(() -> runExtend(merchantId, store1, mgr1, shift, deadline2, "ext-a",
                                        extReady, extGo, extWinner, extConflicts));
                        Future<?> f2 = pool.submit(() -> runExtend(merchantId, store1, mgr2, shift, deadline2, "ext-b",
                                        extReady, extGo, extWinner, extConflicts));
                        assertTrue(extReady.await(5, TimeUnit.SECONDS));
                        extGo.countDown();
                        f1.get(10, TimeUnit.SECONDS);
                        f2.get(10, TimeUnit.SECONDS);
                }
                OperationalShiftService.ShiftView extended = extWinner.get();
                assertNotNull(extended);
                assertEquals(1, extConflicts[0]);
                assertEquals(shift.version() + 1, extended.version());
                assertEquals("OPEN", extended.effectiveStatus(),
                                () -> "status=" + extended.status() + " openedAt=" + extended.openedAt()
                                                + " until=" + extended.authorizedUntil() + " serverTime="
                                                + extended.serverTime());

                // Replay cùng Idempotency-Key sau gia hạn không tạo thêm audit.
                bindMember(mgr1, merchantId, "STORE", store1);
                List<OperationalShiftStore.ExtensionAudit> audits = operationalShiftService.listExtensions(store1,
                                shift.id());
                assertEquals(1, audits.size());
                assertEquals(shift.version(), audits.getFirst().previousVersion());
                assertEquals(extended.version(), audits.getFirst().newVersion());
                String replayKey = audits.getFirst().idempotencyKey();
                assertEquals(extended.version(), operationalShiftService.extendShift(
                                store1, shift.id(), shift.version(), deadline2, audits.getFirst().reason(), replayKey)
                                .version());
                assertEquals(1, operationalShiftService.listExtensions(store1, shift.id()).size());

                // Audit gia hạn bất biến (UPDATE/DELETE bị trigger PostgreSQL chặn).
                org.springframework.dao.DataAccessException immutableErr = assertThrows(
                                org.springframework.dao.DataAccessException.class,
                                () -> jdbc.update(
                                                "UPDATE finance_schema.operational_shift_extension_audit SET reason = 'Tampered' WHERE id = ?",
                                                audits.getFirst().id()));
                assertTrue(immutableErr.getMessage().contains("Operational shift extension audit is immutable"));

                // #4 Command chờ lock PostgreSQL đến sau deadline:
                // Thread 1 khóa dòng FOR UPDATE trước deadline2; đồng hồ chuyển qua deadline2
                // trong lúc Thread 2 chờ FOR SHARE;
                // Thread 1 commit không gia hạn -> Thread 2 giữ khóa FOR SHARE đọc Clock mới >=
                // deadline2 -> từ chối OPERATIONAL_SHIFT_REQUIRED.
                TEST_CLOCK.set(deadline2.toInstant().minusSeconds(5));
                CountDownLatch holderLocked = new CountDownLatch(1);
                CountDownLatch holderRelease = new CountDownLatch(1);
                TransactionTemplate tx = new TransactionTemplate(transactionManager);
                try (var pool = Executors.newFixedThreadPool(2)) {
                        Future<?> lockHolder = pool.submit(() -> tx.executeWithoutResult(status -> {
                                jdbc.queryForObject(
                                                "SELECT version FROM finance_schema.operational_shift WHERE id = ? FOR UPDATE",
                                                Long.class, shift.id());
                                holderLocked.countDown();
                                try {
                                        assertTrue(holderRelease.await(10, TimeUnit.SECONDS));
                                } catch (InterruptedException ex) {
                                        Thread.currentThread().interrupt();
                                        throw new AssertionError(ex);
                                }
                        }));
                        assertTrue(holderLocked.await(5, TimeUnit.SECONDS));
                        Future<BusinessException> blockedWaiter = pool.submit(() -> {
                                // Bắt BusinessException ngoài TransactionTemplate để giao dịch MANDATORY
                                // rollback sạch thay vì commit rollback-only.
                                try {
                                        tx.executeWithoutResult(status -> {
                                                bindMember(cashier, merchantId, "STORE", store1);
                                                try {
                                                        operationalShiftService.fence(merchantId, store1);
                                                } finally {
                                                        clearThreadContext();
                                                }
                                        });
                                        return null;
                                } catch (BusinessException ex) {
                                        return ex;
                                }
                        });
                        assertThrows(TimeoutException.class, () -> blockedWaiter.get(150, TimeUnit.MILLISECONDS));
                        TEST_CLOCK.set(deadline2.toInstant().plusSeconds(1));
                        holderRelease.countDown();
                        lockHolder.get(10, TimeUnit.SECONDS);
                        BusinessException lockWaitErr = blockedWaiter.get(10, TimeUnit.SECONDS);
                        assertNotNull(lockWaitErr);
                        assertEquals("OPERATIONAL_SHIFT_REQUIRED", lockWaitErr.getMessage());

                        // #5 Race Extend vs startClosing (startClosing dùng version cũ chờ lock trong
                        // lúc extend nâng version -> conflict 409).
                        OffsetDateTime deadline3 = deadline2.plusHours(2);
                        CountDownLatch extHolding = new CountDownLatch(1);
                        CountDownLatch extRelease = new CountDownLatch(1);
                        Future<?> extTx = pool.submit(() -> tx.executeWithoutResult(status -> {
                                jdbc.queryForObject(
                                                "SELECT version FROM finance_schema.operational_shift WHERE id = ? FOR UPDATE",
                                                Long.class, shift.id());
                                extHolding.countDown();
                                try {
                                        assertTrue(extRelease.await(10, TimeUnit.SECONDS));
                                } catch (InterruptedException ex) {
                                        Thread.currentThread().interrupt();
                                        throw new AssertionError(ex);
                                }
                                bindMember(mgr1, merchantId, "STORE", store1);
                                try {
                                        operationalShiftService.extendShift(
                                                        store1, shift.id(), extended.version(), deadline3,
                                                        "Gia han truoc closing", "ext-vs-close");
                                } finally {
                                        clearThreadContext();
                                }
                        }));
                        assertTrue(extHolding.await(5, TimeUnit.SECONDS));
                        Future<BusinessException> staleClosing = pool.submit(() -> {
                                bindMember(mgr2, merchantId, "STORE", store1);
                                try {
                                        operationalShiftService.startClosing(store1, shift.id(), extended.version());
                                        return null;
                                } catch (BusinessException ex) {
                                        return ex;
                                } finally {
                                        clearThreadContext();
                                }
                        });
                        assertThrows(TimeoutException.class, () -> staleClosing.get(150, TimeUnit.MILLISECONDS));
                        extRelease.countDown();
                        extTx.get(10, TimeUnit.SECONDS);
                        BusinessException staleErr = staleClosing.get(10, TimeUnit.SECONDS);
                        assertNotNull(staleErr);
                        assertEquals(HttpStatus.CONFLICT, staleErr.getStatus());

                        // #13 Cho phép quản lý startClosing + close trực tiếp khi ca mới hết hạn lại
                        // (không cần gia hạn trước).
                        TEST_CLOCK.set(deadline3.toInstant().plusSeconds(30));
                        bindMember(mgr1, merchantId, "STORE", store1);
                        OperationalShiftService.ShiftView reloaded = operationalShiftService.list(store1, 0, true)
                                        .stream()
                                        .filter(s -> s.id().equals(shift.id())).findFirst().orElseThrow();
                        assertEquals("EXPIRED", reloaded.effectiveStatus());
                        OperationalShiftService.ShiftView closing = operationalShiftService.startClosing(
                                        store1, reloaded.id(), reloaded.version());
                        assertEquals("CLOSED", operationalShiftService.close(
                                        store1, closing.id(), closing.version(), null).status());
                }
        }

        private void runExtend(String merchantId, String store1, MemberFixture mgr,
                        OperationalShiftService.ShiftView shift,
                        OffsetDateTime nextDeadline, String key, CountDownLatch ready, CountDownLatch go,
                        AtomicReference<OperationalShiftService.ShiftView> winner, int[] conflicts) {
                bindMember(mgr, merchantId, "STORE", store1);
                ready.countDown();
                try {
                        go.await(5, TimeUnit.SECONDS);
                        var out = operationalShiftService.extendShift(
                                        store1, shift.id(), shift.version(), nextDeadline, "Gia han dong thoi", key);
                        winner.set(out);
                } catch (BusinessException ex) {
                        if (!"OPERATIONAL_SHIFT_STATE_CONFLICT".equals(ex.getMessage())) {
                                throw new AssertionError("Unexpected exception: " + ex.getMessage(), ex);
                        }
                        synchronized (conflicts) {
                                conflicts[0]++;
                        }
                } catch (InterruptedException ex) {
                        Thread.currentThread().interrupt();
                        throw new AssertionError(ex);
                } finally {
                        clearThreadContext();
                }
        }

        private OperationalShiftService.ShiftView testConcurrentOpen(String merchantId, String store1,
                        MemberFixture cashier, MemberFixture m1, MemberFixture m2, OffsetDateTime deadline)
                        throws Exception {
                CountDownLatch ready = new CountDownLatch(2);
                CountDownLatch go = new CountDownLatch(1);
                AtomicReference<OperationalShiftService.ShiftView> winner = new AtomicReference<>();
                int[] conflicts = { 0 };
                try (var pool = Executors.newFixedThreadPool(2)) {
                        Future<?> f1 = pool.submit(() -> runOpen(merchantId, store1, cashier, m1, deadline, ready, go,
                                        winner, conflicts));
                        Future<?> f2 = pool.submit(() -> runOpen(merchantId, store1, cashier, m2, deadline, ready, go,
                                        winner, conflicts));
                        assertTrue(ready.await(5, TimeUnit.SECONDS));
                        go.countDown();
                        f1.get(10, TimeUnit.SECONDS);
                        f2.get(10, TimeUnit.SECONDS);
                }
                assertNotNull(winner.get());
                assertEquals(1, conflicts[0]);
                return winner.get();
        }

        private void runOpen(String merchantId, String store1, MemberFixture cashier, MemberFixture mgr,
                        OffsetDateTime deadline, CountDownLatch ready, CountDownLatch go,
                        AtomicReference<OperationalShiftService.ShiftView> winner, int[] conflicts) {
                bindMember(mgr, merchantId, "STORE", store1);
                ready.countDown();
                try {
                        go.await(5, TimeUnit.SECONDS);
                        OperationalShiftService.ShiftView s = operationalShiftService.openShift(
                                        store1, cashier.membershipId(), MembershipDomain.STORE.name(), deadline);
                        winner.set(s);
                } catch (BusinessException ex) {
                        if (!"OPERATIONAL_SHIFT_STATE_CONFLICT".equals(ex.getMessage())) {
                                throw new AssertionError(
                                                "Unexpected BusinessException in openShift: " + ex.getMessage(), ex);
                        }
                        synchronized (conflicts) {
                                conflicts[0]++;
                        }
                } catch (InterruptedException ex) {
                        Thread.currentThread().interrupt();
                        throw new AssertionError(ex);
                } finally {
                        clearThreadContext();
                }
        }

        private void stubServiceProductAndQuote(String merchantId, String storeId, String productId, BigDecimal price) {
                ProductSummaryDto summary = new ProductSummaryDto(
                                productId, merchantId, storeId, "cat-1", "Dich vu Cat toc",
                                "SKU-" + productId.substring(0, 6),
                                "LAN", false, "ACTIVE", null, "SERVICE", null);
                org.mockito.Mockito.doReturn(Optional.of(summary)).when(catalogAdapter).getProductSummary(merchantId,
                                productId);
                org.mockito.Mockito.doReturn(Map.of(productId, true)).when(catalogAdapter)
                                .checkProductsEnabledAtStore(anyString(), anyList());
                doAnswer(inv -> {
                        CountDownLatch holding = pausePricingLatch.getAndSet(null);
                        CountDownLatch release = releasePricingLatch.getAndSet(null);
                        if (holding != null && release != null) {
                                holding.countDown();
                                assertTrue(release.await(10, TimeUnit.SECONDS));
                        }
                        PriceQuoteRequest req = inv.getArgument(0);
                        BigDecimal total = price.multiply(req.getQuantity());
                        return PriceQuoteResponse.builder()
                                        .merchantId(merchantId).storeId(storeId).merchantProductId(productId)
                                        .quantity(req.getQuantity()).baseUnitPrice(price).unitPriceAfterDiscount(price)
                                        .lineSubtotal(total).lineDiscountTotal(BigDecimal.ZERO).lineTotal(total)
                                        .currencyCode("VND").priceSource(PriceSource.STORE_BASE).priceVersion(1L)
                                        .build();
                }).when(pricingFacade).calculatePrice(any(PriceQuoteRequest.class));
                doAnswer(inv -> {
                        PosSaleDeductRequest deduct = inv.getArgument(0);
                        List<PosSaleItemCostSnapshot> snaps = deduct.getItems().stream()
                                        .map(it -> new PosSaleItemCostSnapshot(
                                                        it.getOrderItemId(), it.getMerchantProductId(),
                                                        it.getQuantity(), BigDecimal.ZERO, false, null))
                                        .toList();
                        return PosSaleDeductResponse.builder().status("SUCCESS").costSnapshots(snaps).build();
                }).when(inventoryReservationApi).deductForSale(any(PosSaleDeductRequest.class));
        }

        private CreateOrderRequest cashOrderReq(String storeId, String productId, String key) {
                return CreateOrderRequest.builder()
                                .storeId(storeId)
                                .paymentMethod("CASH")
                                .idempotencyKey(key)
                                .items(List.of(new CreateOrderItemRequest(productId, BigDecimal.ONE)))
                                .build();
        }

        private void bindMember(MemberFixture m, String merchantId, String domain, String storeId) {
                bindActor(m.subject(), merchantId, m.membershipId(), domain, storeId);
        }

        private void bindActor(String subject, String merchantId, String membershipId, String domain, String storeId) {
                Jwt jwt = Jwt.withTokenValue("tok-" + subject).header("alg", "none").issuer(ISSUER).subject(subject)
                                .claim("email_verified", true).claim("email", subject + "@posadvance.test")
                                .claim("name", "User " + subject).issuedAt(Instant.now())
                                .expiresAt(Instant.now().plusSeconds(600)).build();
                SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt, List.of()));
                when(invitationIdentityProvider.currentVerified()).thenAnswer(inv -> new AuthenticatedIdentity(
                                subject, subject + "@posadvance.test", true));
                MockHttpServletRequest req = new MockHttpServletRequest("POST", "/api/v1/orders");
                if (merchantId != null)
                        req.addHeader("X-Merchant-Id", merchantId);
                if (membershipId != null)
                        req.addHeader("X-Membership-Id", membershipId);
                if (domain != null)
                        req.addHeader("X-Membership-Domain", domain);
                if (storeId != null)
                        req.addHeader("X-Store-Id", storeId);
                RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(req));
        }

        private void ensureBaselineSeed() {
                jdbc.update("""
                                INSERT INTO merchants_schema.business_activities
                                    (activities_id, code, created_at, description, group_code, name, sort_order, status, updated_at)
                                VALUES ('act-cp01a-01', 'RETAIL_CP01A', now(), 'Retail', 'RETAIL', 'Ban le CP01A', 1, 'ACTIVE', now())
                                ON CONFLICT (activities_id) DO NOTHING
                                """);
                jdbc.update("""
                                INSERT INTO authorization_schema.business_roles
                                    (role_id, code, name, description, is_system_role, role_scope, status, initial_role, owner_scope, created_at, updated_at, version)
                                VALUES ('iam-rbac-04-group-owner', 'GROUP_OWNER', 'Group Owner', 'System Group Owner', true, 'GROUP', 'ACTIVE', true, 'SYSTEM', now(), now(), 0)
                                ON CONFLICT (role_id) DO NOTHING
                                """);
                for (String code : List.of("GROUP_DIRECTORY", "GROUP_MANAGEMENT", "STORE_MANAGEMENT")) {
                        String scope = "STORE_MANAGEMENT".equals(code) ? "STORE" : "GROUP";
                        jdbc.update("""
                                        INSERT INTO authorization_schema.permissions
                                            (permission_id, code, action, description, resource, service_code, permission_scope, status, created_at, updated_at)
                                        VALUES (?, ?, 'MANAGE', ?, ?, 'POSADVANCE', ?, 'ACTIVE', now(), now())
                                        ON CONFLICT (code) DO NOTHING
                                        """,
                                        "perm-" + code.toLowerCase(), code, code, scope, scope);
                        jdbc.update("""
                                        INSERT INTO authorization_schema.role_permissions_assignment
                                            (role_permission_id, role_id, permission_id, active, created_by, created_at)
                                        SELECT ?, 'iam-rbac-04-group-owner', permission_id, true, 'test-seed', now()
                                        FROM authorization_schema.permissions WHERE code = ?
                                        ON CONFLICT (role_id, permission_id) DO NOTHING
                                        """, "rpa-" + code.toLowerCase(), code);
                }
        }

        private String insertGroupRole(String groupId, String scope, List<String> perms) {
                String id = "role-" + UUID.randomUUID();
                jdbc.update("""
                                INSERT INTO authorization_schema.business_roles
                                    (role_id, code, name, description, is_system_role, role_scope, status, initial_role, owner_scope, owner_id, created_at, updated_at, version)
                                VALUES (?, ?, 'CP01A Role', 'CP01A fixture role', false, ?, 'ACTIVE', false, 'GROUP', ?, now(), now(), 0)
                                """,
                                id, id, scope, groupId);
                for (String p : perms) {
                        jdbc.update("""
                                        INSERT INTO authorization_schema.permissions
                                            (permission_id, code, action, description, resource, service_code, permission_scope, status, created_at, updated_at)
                                        VALUES (?, ?, ?, ?, 'ORDER', 'POSADVANCE', ?, 'ACTIVE', now(), now())
                                        ON CONFLICT (code) DO NOTHING
                                        """,
                                        "perm-" + p.toLowerCase(), p, p, p, scope);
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

        private record MemberFixture(String subject, String membershipId, String workingId) {
        }

        private MemberFixture insertStoreWorker(String storeId, String roleId, String memberType) {
                String id = "mem-" + UUID.randomUUID();
                String workId = "wrk-" + UUID.randomUUID();
                jdbc.update("""
                                INSERT INTO membership_schema.membership
                                    (membership_id, subject, email, first_name, last_name, full_name, status, version, created_at, updated_at)
                                VALUES (?, ?, ?, 'NV', 'Test', 'NV Test', 'ACTIVE', 0, now(), now())
                                """,
                                id, id, id + "@posadvance.test");
                jdbc.update("""
                                INSERT INTO membership_schema.member_working_context
                                    (working_id, member_id, working_space_id, working_scope, member_type, role_id, working_start,
                                     time_zone_id, working_status, invitation_domain, created_by, created_at, version)
                                VALUES (?, ?, ?, 'STORE', ?, ?, current_date, 'Asia/Ho_Chi_Minh', 'WORKING', 'STORE', 'fixture', now(), 0)
                                """,
                                workId, id, storeId, memberType, roleId);
                return new MemberFixture(id, id, workId);
        }

        private GroupSetupWizardRequest validWizard(String suffix, List<ActivitiesRequest> acts) {
                var profile = CreateMerchantRequest.builder()
                                .displayName("Shop " + suffix).legalName("Cong Ty " + suffix)
                                .legalAddress("12 Nguyen Hue")
                                .representativeName("Nguyen Van A").phone("0912345678").timeZoneId("Asia/Ho_Chi_Minh")
                                .build();
                var store = GroupOrganizationSetupRequest.OptionalStoreSetupRequest.builder()
                                .storeName("Store " + suffix).storeAddress("12 Nguyen Hue").storePhone("0912345678")
                                .storeType("PHYSICAL_STORE").timeZoneId("Asia/Ho_Chi_Minh").build();
                var org = GroupOrganizationSetupRequest.builder()
                                .merchantProfile(profile).store(store).businessActivities(acts)
                                .storeBusinessActivities(acts).build();
                return new GroupSetupWizardRequest("Group " + suffix, "Asia/Ho_Chi_Minh", Set.of(Capability.SALES),
                                org);
        }
}
