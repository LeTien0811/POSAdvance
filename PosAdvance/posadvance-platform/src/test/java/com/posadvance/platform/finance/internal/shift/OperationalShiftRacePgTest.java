package com.posadvance.platform.finance.internal.shift;

import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.MembershipDomain;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class OperationalShiftRacePgTest {
    @Test
    void checkoutAndPaymentFenceBlocksClosingAndRejectsOperationsAfterClosing() throws Exception {
        String port = System.getenv("POSADVANCE_OPERATIONAL_SHIFT_TEST_PG_PORT");
        assumeTrue(port != null && port.matches("[0-9]+"), "Cần PostgreSQL disposable cho Operational Shift");
        String url = "jdbc:postgresql://127.0.0.1:" + port + "/order_cp01_fixture";
        Flyway.configure().dataSource(url, "postgres", "").defaultSchema("merchants_schema")
                .schemas("merchants_schema", "authorization_schema", "catalog_schema", "product_schema",
                        "order_schema", "finance_schema", "accounting_schema").cleanDisabled(true).load().migrate();
        var database = new DriverManagerDataSource(url, "postgres", "");
        var jdbc = new JdbcTemplate(database);
        assertEquals(3, jdbc.queryForObject("""
                SELECT count(*) FROM authorization_schema.permissions
                WHERE code IN ('POS_OPERATION', 'PRICE_CATALOG', 'ORDER_PAYMENT_CONFIRM_OWN')
                  AND status = 'ACTIVE' AND permission_scope IN ('STORE', 'MERCHANT')
                """, Integer.class));
        var tx = new TransactionTemplate(new DataSourceTransactionManager(database));
        var store = new OperationalShiftStore(jdbc);
        String member = UUID.randomUUID().toString();
        var actor = new CurrentActorContext("STORE", "subject", member, "merchant", "STORE_STAFF",
                MembershipDomain.STORE, "store", null, null, 0L, null, null, "issuer",
                "ACTIVE", "binding", 0L, "group", "work", "role");
        UUID id = UUID.randomUUID();
        assertTrue(store.open(id, actor, "manager"));
        assertFalse(store.open(UUID.randomUUID(), actor, "other-manager"));

        var held = new CountDownLatch(1);
        var closing = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        try (var workers = Executors.newFixedThreadPool(2)) {
            var admission = workers.submit(() -> tx.executeWithoutResult(status -> {
                assertEquals("OPEN", store.current(actor, "store", true).orElseThrow().status());
                held.countDown();
                await(release);
            }));
            var close = workers.submit(() -> tx.executeWithoutResult(status -> {
                await(held);
                closing.countDown();
                store.lock("merchant", "store", id).orElseThrow();
                store.startClosing(id, "manager");
            }));
            try {
                await(closing);
                assertThrows(java.util.concurrent.TimeoutException.class, () -> close.get(150, TimeUnit.MILLISECONDS));
            } finally {
                release.countDown();
            }
            admission.get(8, TimeUnit.SECONDS);
            close.get(8, TimeUnit.SECONDS);
            assertEquals("CLOSING", store.current(actor, "store", false).orElseThrow().status());
            assertTrue(store.lock("merchant", "other-store", id).isEmpty());
            tx.executeWithoutResult(status -> {
                var shift = store.lock("merchant", "store", id).orElseThrow();
                assertTrue(store.cashReconciled("merchant", shift, null));
                store.close(id, "manager", null);
            });
            assertTrue(store.current(actor, "store", false).isEmpty());
        } finally {
            jdbc.update("DELETE FROM finance_schema.operational_shift WHERE id = ?", id);
        }
    }

    private static void await(CountDownLatch signal) {
        try {
            assertTrue(signal.await(8, TimeUnit.SECONDS));
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new AssertionError(ex);
        }
    }
}
