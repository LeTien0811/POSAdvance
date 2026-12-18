package com.posadvance.platform.inventory.internal.reservation;

import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.spi.AuthorizationFenceApi;
import com.posadvance.platform.common.spi.MembershipAuthorityApi;
import com.posadvance.platform.common.spi.ScopedPermissionApi;
import com.posadvance.platform.inventory.api.InventoryHoldApi;
import com.posadvance.platform.inventory.api.ReservationIntegrationFence;
import com.posadvance.platform.inventory.internal.inventory.entity.InventoryBalance;
import com.posadvance.platform.inventory.internal.inventory.entity.InventoryMovement;
import com.posadvance.platform.inventory.internal.stock.entity.LotBalance;
import com.posadvance.platform.inventory.internal.stock.entity.StockLot;
import com.posadvance.platform.product.api.ProductApi;
import com.posadvance.platform.product.api.ProductConfigurationApi;
import com.posadvance.platform.product.api.enums.InventoryTrackingMode;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.when;

/**
 * Kiểm định độc lập InventoryHoldService trên PostgreSQL QA cô lập (DEC-09 & partial lot allocation).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
// Close the cached context and unregister its authoritative actor provider before subsequent unit tests.
@org.springframework.test.annotation.DirtiesContext(classMode = org.springframework.test.annotation.DirtiesContext.ClassMode.AFTER_CLASS)
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:postgresql://127.0.0.1:55432/posadvance_core_qa_02",
        "spring.datasource.username=qa_core_user",
        "spring.datasource.password=qa_core_pass",
        "spring.jpa.hibernate.ddl-auto=validate",
        "spring.flyway.enabled=false",
        "spring.security.oauth2.resourceserver.jwt.issuer-uri=http://127.0.0.1:18080/realms/posadvance-qa",
        "spring.security.oauth2.resourceserver.jwt.jwk-set-uri=http://127.0.0.1:18080/jwks",
        "staff.invitation.token-key=qa-ephemeral-invitation-key-longer-than-32-chars",
        "finance.security.aes-secret-key=0123456789abcdef0123456789abcdef",
        "spring.kafka.listener.auto-startup=false",
        "keycloak.auth-server-url=http://127.0.0.1:18080",
        "keycloak.realm=posadvance-qa",
        "keycloak.client-id=qa",
        "keycloak.client-secret=qa",
        "identity.keycloak.client-id=qa-identity-client",
        "identity.keycloak.client-secret=qa-identity-secret-not-real",
        "inventory.reservation.checkout-admission-enabled=true",
        "inventory.reservation.payment-ttl-minutes=30"
})
class InventoryHoldServicePgAuditTest {

    private static final String MERCHANT = "QA-INV-AUDIT-M1";
    private static final String STORE = "QA-INV-AUDIT-S1";
    private static final String PRODUCT = "QA-INV-AUDIT-P1";
    private static final UUID CONFIG_ID = UUID.fromString("11111111-1111-1111-1111-111111111111");

    @Autowired private InventoryHoldService service;
    @Autowired private EntityManager em;
    @Autowired private TransactionTemplate tx;

    @MockitoBean private ProductApi productApi;
    @MockitoBean private ProductConfigurationApi configApi;
    @MockitoBean private ReservationIntegrationFence integrationFence;
    @MockitoBean private CurrentActorContextProvider actorProvider;
    @MockitoBean private MembershipAuthorityApi authorityApi;
    @MockitoBean private ScopedPermissionApi permissionApi;
    @MockitoBean private AuthorizationFenceApi sourceFence;

    @BeforeAll
    static void checkPgAvailable() {
        boolean reachable = false;
        try (Socket s = new Socket()) {
            s.connect(new InetSocketAddress("127.0.0.1", 55432), 1000);
            reachable = true;
        } catch (Exception ignored) {}
        Assumptions.assumeTrue(reachable, "QA Postgres 127.0.0.1:55432 not reachable");
    }

    @BeforeEach
    void setupAuthAndMocks() {
        cleanupData();
        Jwt jwt = Jwt.withTokenValue("qa-jwt").header("alg", "none").subject("qa-user").build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt, List.of()));
        var actor = new CurrentActorContext("MERCHANT", "qa-user", "mem-1", MERCHANT, "MERCHANT_OWNER");
        when(actorProvider.current()).thenReturn(actor);
        when(authorityApi.resolve(any())).thenReturn(new MembershipAuthorityApi.Resolved(actor));
        when(permissionApi.allowed(any(), anyString())).thenReturn(true);
        when(sourceFence.within(anyString(), anyString(), anyList(), anyList(), anyList(), any()))
                .thenAnswer(inv -> ((Supplier<?>) inv.getArgument(5)).get());
        when(integrationFence.hasOrderAuthority(any())).thenReturn(true);

        var snap = new ProductConfigurationApi.Snapshot(CONFIG_ID, InventoryTrackingMode.LOT_TRACKED, "PCS", "FIFO");
        when(configApi.requirePinned(eq(MERCHANT), eq(STORE), eq(PRODUCT), eq(CONFIG_ID))).thenReturn(snap);
        when(configApi.historical(eq(MERCHANT), eq(STORE), eq(PRODUCT), eq(CONFIG_ID))).thenReturn(snap);
        ReflectionTestUtils.setField(service, "valuationMethod", "FIFO");
    }

    @AfterEach
    void cleanupData() {
        SecurityContextHolder.clearContext();
        tx.executeWithoutResult(status -> {
            em.createNativeQuery("DELETE FROM catalog_schema.inventory_hold_transitions WHERE reservation_id IN (SELECT id FROM catalog_schema.inventory_holds WHERE merchant_id = :m)").setParameter("m", MERCHANT).executeUpdate();
            em.createNativeQuery("DELETE FROM catalog_schema.inventory_hold_lots WHERE reservation_id IN (SELECT id FROM catalog_schema.inventory_holds WHERE merchant_id = :m)").setParameter("m", MERCHANT).executeUpdate();
            em.createNativeQuery("DELETE FROM catalog_schema.inventory_hold_lines WHERE reservation_id IN (SELECT id FROM catalog_schema.inventory_holds WHERE merchant_id = :m)").setParameter("m", MERCHANT).executeUpdate();
            em.createNativeQuery("DELETE FROM catalog_schema.inventory_holds WHERE merchant_id = :m").setParameter("m", MERCHANT).executeUpdate();
            em.createNativeQuery("DELETE FROM catalog_schema.inventory_movements WHERE merchant_id = :m").setParameter("m", MERCHANT).executeUpdate();
            em.createNativeQuery("DELETE FROM catalog_schema.lot_balances WHERE merchant_id = :m").setParameter("m", MERCHANT).executeUpdate();
            em.createNativeQuery("DELETE FROM catalog_schema.stock_lots WHERE merchant_id = :m").setParameter("m", MERCHANT).executeUpdate();
            em.createNativeQuery("DELETE FROM catalog_schema.inventory_balances WHERE merchant_id = :m").setParameter("m", MERCHANT).executeUpdate();
        });
    }

    private void seedTwoLots(BigDecimal lot1Qty, BigDecimal lot1Cost, BigDecimal lot2Qty, BigDecimal lot2Cost) {
        tx.executeWithoutResult(status -> {
            var now = LocalDateTime.now();
            var bal = InventoryBalance.builder()
                    .merchantId(MERCHANT).storeId(STORE).merchantProductId(PRODUCT)
                    .onHandQty(lot1Qty.add(lot2Qty))
                    .averageUnitCost(new BigDecimal("150.0000"))
                    .build();
            em.persist(bal);

            var l1 = StockLot.builder()
                    .lotId("QA-LOT-1").configurationId(CONFIG_ID).merchantId(MERCHANT).storeId(STORE)
                    .merchantProductId(PRODUCT).lotCode("L1").receivedAt(now.minusDays(10))
                    .initialQty(lot1Qty).unitCost(lot1Cost).status("ACTIVE").build();
            var l2 = StockLot.builder()
                    .lotId("QA-LOT-2").configurationId(CONFIG_ID).merchantId(MERCHANT).storeId(STORE)
                    .merchantProductId(PRODUCT).lotCode("L2").receivedAt(now.minusDays(5))
                    .initialQty(lot2Qty).unitCost(lot2Cost).status("ACTIVE").build();
            em.persist(l1);
            em.persist(l2);

            var lb1 = LotBalance.builder()
                    .lotBalanceId(UUID.randomUUID().toString()).configurationId(CONFIG_ID)
                    .merchantId(MERCHANT).storeId(STORE).lotId("QA-LOT-1").merchantProductId(PRODUCT)
                    .onHandQty(lot1Qty).reservedQty(BigDecimal.ZERO).build();
            var lb2 = LotBalance.builder()
                    .lotBalanceId(UUID.randomUUID().toString()).configurationId(CONFIG_ID)
                    .merchantId(MERCHANT).storeId(STORE).lotId("QA-LOT-2").merchantProductId(PRODUCT)
                    .onHandQty(lot2Qty).reservedQty(BigDecimal.ZERO).build();
            em.persist(lb1);
            em.persist(lb2);
            em.flush();
        });
    }

    @Test
    void partialCommitRespectsDec09FifoAndSpecificAndPeriodicMethods() {
        seedTwoLots(new BigDecimal("10"), new BigDecimal("100.0000"),
                    new BigDecimal("10"), new BigDecimal("200.0000"));

        UUID orderId = UUID.randomUUID();
        UUID lineId = UUID.randomUUID();
        var hold = service.hold(new InventoryHoldApi.Hold(
                MERCHANT, STORE, "ORDER", orderId, 1L, "req-hold-fifo",
                List.of(new InventoryHoldApi.Line(lineId, PRODUCT, new BigDecimal("12"), CONFIG_ID))));

        // 1. FIFO partial commit 6 units (all from QA-LOT-1 @ 100 -> lineCogs MUST be 600.0000, NOT 900.0000)
        ReflectionTestUtils.setField(service, "valuationMethod", "FIFO");
        service.commitPartial(new InventoryHoldApi.PartialTransition(
                hold.id(), 1L, "req-commit-fifo-1", orderId,
                List.of(new InventoryHoldApi.PartialLine(lineId, new BigDecimal("6")))));

        List<InventoryMovement> m1 = em.createQuery(
                "select m from InventoryMovement m where m.reservationId = :r order by m.occurredAt", InventoryMovement.class)
                .setParameter("r", hold.id()).getResultList();
        assertEquals(1, m1.size());
        assertEquals(0, new BigDecimal("600.0000").compareTo(m1.get(0).getLineCogs()),
                "FIFO partial commit should use LOT-1 cost 100*6=600, not averageUnitCost 150*6=900");
        assertEquals("FIFO", m1.get(0).getCostingMethod());

        // 2. PERIODIC_WEIGHTED_AVERAGE partial commit remaining 6 units -> must carry _PROVISIONAL suffix
        ReflectionTestUtils.setField(service, "valuationMethod", "PERIODIC_WEIGHTED_AVERAGE");
        service.commitPartial(new InventoryHoldApi.PartialTransition(
                hold.id(), 2L, "req-commit-per-2", orderId,
                List.of(new InventoryHoldApi.PartialLine(lineId, new BigDecimal("6")))));

        List<InventoryMovement> m2 = em.createQuery(
                "select m from InventoryMovement m where m.reservationId = :r order by m.occurredAt", InventoryMovement.class)
                .setParameter("r", hold.id()).getResultList();
        assertEquals(2, m2.size());
        assertEquals("PERIODIC_WEIGHTED_AVERAGE_PROVISIONAL", m2.get(1).getCostingMethod());
    }

    @Test
    void partialTransitionDoesNotStealOtherReservationOnSameLot() {
        seedTwoLots(new BigDecimal("12"), new BigDecimal("100.0000"),
                    new BigDecimal("10"), new BigDecimal("200.0000"));

        UUID orderB = UUID.randomUUID();
        var holdB = service.hold(new InventoryHoldApi.Hold(
                MERCHANT, STORE, "ORDER", orderB, 1L, "req-hold-B",
                List.of(new InventoryHoldApi.Line(UUID.randomUUID(), PRODUCT, new BigDecimal("6"), CONFIG_ID))));

        UUID orderA = UUID.randomUUID();
        UUID lineA = UUID.randomUUID();
        var holdA = service.hold(new InventoryHoldApi.Hold(
                MERCHANT, STORE, "ORDER", orderA, 1L, "req-hold-A",
                List.of(new InventoryHoldApi.Line(lineA, PRODUCT, new BigDecimal("10"), CONFIG_ID))));

        // A commits 6 (consumes QA-LOT-1=6). Now QA-LOT-1 has onHand=6, reserved=6 (belongs to B!).
        service.commitPartial(new InventoryHoldApi.PartialTransition(
                holdA.id(), 1L, "req-A-commit-6", orderA,
                List.of(new InventoryHoldApi.PartialLine(lineA, new BigDecimal("6")))));

        // A releases remaining 4 (MUST release QA-LOT-2=4, NOT steal from QA-LOT-1 reserved=6 of B!).
        service.releasePartial(new InventoryHoldApi.PartialTransition(
                holdA.id(), 2L, "req-A-release-4", orderA,
                List.of(new InventoryHoldApi.PartialLine(lineA, new BigDecimal("4")))));

        LotBalance lb1 = em.createQuery("select b from LotBalance b where b.lotId = 'QA-LOT-1' and b.merchantId = :m", LotBalance.class)
                .setParameter("m", MERCHANT).getSingleResult();
        LotBalance lb2 = em.createQuery("select b from LotBalance b where b.lotId = 'QA-LOT-2' and b.merchantId = :m", LotBalance.class)
                .setParameter("m", MERCHANT).getSingleResult();

        assertEquals(0, new BigDecimal("6").compareTo(lb1.getReservedQty()),
                "Reservation B's 6 reserved units on QA-LOT-1 must remain intact!");
        assertEquals(0, BigDecimal.ZERO.compareTo(lb2.getReservedQty()),
                "QA-LOT-2's 4 reserved units from Reservation A must be released!");

        var committedB = service.commitOwned(new InventoryHoldApi.Transition(holdB.id(), 1L, "req-B-commit", orderB));
        assertEquals("COMMITTED", committedB.state().status());
    }

    @Test
    void partialTransitionIdempotencyAndConcurrency() throws Exception {
        seedTwoLots(new BigDecimal("10"), new BigDecimal("100.0000"),
                    new BigDecimal("10"), new BigDecimal("200.0000"));
        UUID orderId = UUID.randomUUID();
        UUID lineId = UUID.randomUUID();
        var hold = service.hold(new InventoryHoldApi.Hold(
                MERCHANT, STORE, "ORDER", orderId, 1L, "req-hold-conc",
                List.of(new InventoryHoldApi.Line(lineId, PRODUCT, new BigDecimal("10"), CONFIG_ID))));

        var cmd = new InventoryHoldApi.PartialTransition(
                hold.id(), 1L, "req-idem-1", orderId,
                List.of(new InventoryHoldApi.PartialLine(lineId, new BigDecimal("4"))));
        service.commitPartial(cmd);
        service.commitPartial(cmd);
        long movCount = em.createQuery("select count(m) from InventoryMovement m where m.reservationId = :r", Long.class)
                .setParameter("r", hold.id()).getSingleResult();
        assertEquals(1L, movCount, "Retry with same requestKey must not create duplicate movement");

        assertThrows(BusinessException.class, () -> service.commitPartial(new InventoryHoldApi.PartialTransition(
                hold.id(), 1L, "req-idem-1", orderId,
                List.of(new InventoryHoldApi.PartialLine(lineId, new BigDecimal("5"))))));

        var pool = Executors.newFixedThreadPool(2);
        var startLatch = new CountDownLatch(1);
        var ok = new AtomicInteger();
        var fail = new AtomicInteger();
        var f1 = pool.submit(() -> runConcurrent(startLatch, ok, fail, hold.id(), orderId, lineId, "conc-k1"));
        var f2 = pool.submit(() -> runConcurrent(startLatch, ok, fail, hold.id(), orderId, lineId, "conc-k2"));
        startLatch.countDown();
        f1.get();
        f2.get();
        pool.shutdown();
        assertEquals(1, ok.get());
        assertEquals(1, fail.get());
    }

    private void runConcurrent(CountDownLatch startLatch, AtomicInteger ok, AtomicInteger fail,
                               UUID resId, UUID orderId, UUID lineId, String key) {
        try {
            Jwt jwt = Jwt.withTokenValue("qa-jwt").header("alg", "none").subject("qa-user").build();
            SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt, List.of()));
            startLatch.await();
            service.commitPartial(new InventoryHoldApi.PartialTransition(
                    resId, 2L, key, orderId,
                    List.of(new InventoryHoldApi.PartialLine(lineId, new BigDecimal("4")))));
            ok.incrementAndGet();
        } catch (Exception ex) {
            fail.incrementAndGet();
        } finally {
            SecurityContextHolder.clearContext();
        }
    }
}
