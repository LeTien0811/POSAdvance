package com.posadvance.platform.customer.internal;

import static org.junit.jupiter.api.Assertions.*;

import java.sql.Connection;
import java.sql.DriverManager;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

/**
 * Kiem chung that khoa dong thoi so moi tren PostgreSQL (6B-1C-BE):
 * pg_advisory_xact_lock theo (merchantId, SDT chuan hoa) chan giao
 * dich thu hai cung khoa cho toi khi giao dich dau ket thuc, ke ca
 * khi dong khach chua ton tai (SELECT FOR UPDATE khong lam duoc).
 * Chi chay khi co DB thu nghiem rieng qua bien moi truong
 * POSADVANCE_TEST_PG_URL/USER/PASSWORD; bi bo qua (skip) khong phai PASS.
 */
class CustomerPosDebtLockPgTest {

    @Test void advisoryLockSerializesSameMerchantPhone() throws Exception {
        String url = System.getenv("POSADVANCE_TEST_PG_URL");
        Assumptions.assumeTrue(url != null && !url.isBlank(),
                "Can PostgreSQL thu nghiem rieng qua POSADVANCE_TEST_PG_URL");
        String user = System.getenv().getOrDefault("POSADVANCE_TEST_PG_USER", "postgres");
        String password = System.getenv().getOrDefault("POSADVANCE_TEST_PG_PASSWORD", "");
        String key = "posadvance:pos-customer-debt:pgtest-merchant:0912345678";
        try (Connection first = DriverManager.getConnection(url, user, password);
             Connection second = DriverManager.getConnection(url, user, password)) {
            first.setAutoCommit(false);
            second.setAutoCommit(false);
            lock(first, key);
            // Giao dich thu hai cung khoa chua lay duoc khoa khi giao dich dau chua xong.
            assertFalse(tryLock(second, key));
            // Khoa khac SDT khong bi chan.
            assertTrue(tryLock(second, key + "-other"));
            second.rollback();
            first.commit();
            // Sau khi giao dich dau ket thuc, khoa duoc nha cho giao dich sau.
            assertTrue(tryLock(second, key));
            second.rollback();
        }
    }

    private void lock(Connection c, String key) throws Exception {
        try (var ps = c.prepareStatement(
                "select pg_advisory_xact_lock(hashtextextended(?, 0))")) {
            ps.setString(1, key);
            ps.execute();
        }
    }

    private boolean tryLock(Connection c, String key) throws Exception {
        try (var ps = c.prepareStatement(
                "select pg_try_advisory_xact_lock(hashtextextended(?, 0))")) {
            ps.setString(1, key);
            try (var rs = ps.executeQuery()) {
                assertTrue(rs.next());
                return rs.getBoolean(1);
            }
        }
    }
}
