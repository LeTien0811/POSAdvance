package com.posadvance.platform.product.internal.uom;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.InetSocketAddress;
import java.net.Socket;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.UUID;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Dot 3A Commit 1: kiem chung V5_142 tren PostgreSQL QA local theo mau
 * MediaMigrationPgTest: credential tu env QA_CORE_DB_USER/
 * QA_CORE_DB_PASSWORD, thieu env/DB thi tu skip (skip khong phai
 * PASS). Insert kiem chung nam trong transaction rollback. Chua chay
 * phia Muse (NOT_RUN). Owner chay sau khi Core restart de Flyway ap
 * V5_142: mvn -Dtest=UomVatMigrationPgTest test
 */
class UomVatMigrationPgTest {

    private static String url;
    private static String user;
    private static String password;

    @BeforeAll
    static void checkPgAvailable() {
        url = System.getenv().getOrDefault("QA_CORE_DB_URL",
                "jdbc:postgresql://127.0.0.1:55432/posadvance_core_qa_02");
        user = System.getenv("QA_CORE_DB_USER");
        password = System.getenv("QA_CORE_DB_PASSWORD");
        Assumptions.assumeTrue(user != null && password != null,
                "QA_CORE_DB_USER/QA_CORE_DB_PASSWORD chua dat, bo qua Pg migration test");
        boolean reachable = false;
        try (Socket s = new Socket()) {
            s.connect(new InetSocketAddress("127.0.0.1", 55432), 1000);
            reachable = true;
        } catch (Exception ignored) {
        }
        Assumptions.assumeTrue(reachable, "QA Postgres 127.0.0.1:55432 not reachable");
    }

    private long scalar(Connection c, String sql) throws Exception {
        try (PreparedStatement ps = c.prepareStatement(sql);
                var rs = ps.executeQuery()) {
            assertTrue(rs.next(), sql);
            return rs.getLong(1);
        }
    }

    @Test
    void vatSeedSixCodesWithLegacyMapping() throws Exception {
        try (Connection c = DriverManager.getConnection(url, user, password)) {
            assertEquals(6, scalar(c, """
                    SELECT count(*) FROM product_schema.vat_classifications
                    WHERE code IN ('VAT_0','VAT_5','VAT_8','VAT_10','KCT','KKKNT')
                      AND legacy_enum_code IS NOT NULL
                      AND einvoice_tax_code IS NULL"""));
            assertEquals(1, scalar(c, """
                    SELECT count(*) FROM product_schema.vat_classifications
                    WHERE code = 'VAT_8' AND legacy_enum_code = 'RATE_8'
                      AND tax_treatment = 'TAXABLE' AND rate_percent = 8.00"""));
            assertEquals(2, scalar(c, """
                    SELECT count(*) FROM product_schema.vat_classifications
                    WHERE code IN ('KCT','KKKNT') AND rate_percent IS NULL"""));
        }
    }

    @Test
    void permissionSeedAndGrantsActive() throws Exception {
        try (Connection c = DriverManager.getConnection(url, user, password)) {
            assertEquals(6, scalar(c, """
                    SELECT count(*) FROM authorization_schema.permissions
                    WHERE code IN ('UOM_READ','UOM_MANAGE','SYSTEM_UOM_READ',
                                   'SYSTEM_UOM_MANAGE','SYSTEM_VAT_READ',
                                   'SYSTEM_VAT_MANAGE')
                      AND status = 'ACTIVE'"""));
            assertEquals(4, scalar(c, """
                    SELECT count(*) FROM authorization_schema.business_roles r
                    JOIN authorization_schema.permissions p
                      ON p.code IN ('SYSTEM_UOM_READ','SYSTEM_UOM_MANAGE',
                                    'SYSTEM_VAT_READ','SYSTEM_VAT_MANAGE')
                    JOIN authorization_schema.role_permissions_assignment a
                      ON a.role_id = r.role_id AND a.permission_id = p.permission_id
                     AND a.active = true
                    WHERE r.code = 'SYSTEM_ADMIN' AND r.status = 'ACTIVE'"""));
            assertEquals(4, scalar(c, """
                    SELECT count(*) FROM authorization_schema.business_roles r
                    JOIN authorization_schema.permissions p
                      ON p.code IN ('UOM_READ','UOM_MANAGE')
                    JOIN authorization_schema.role_permissions_assignment a
                      ON a.role_id = r.role_id AND a.permission_id = p.permission_id
                     AND a.active = true
                    WHERE r.code IN ('GROUP_OWNER','V2_MERCHANT_OWNER')
                      AND r.merchant_id IS NULL AND r.initial_role = true
                      AND r.status = 'ACTIVE'"""));
        }
    }

    @Test
    void merchantUnitsUniquePerMerchantAndPrecisionCheck() throws Exception {
        try (Connection c = DriverManager.getConnection(url, user, password)) {
            c.setAutoCommit(false);
            try {
                String merchantA = "pgtest-merchant-a-" + UUID.randomUUID();
                String merchantB = "pgtest-merchant-b-" + UUID.randomUUID();
                insertMerchantUnit(c, merchantA, "RO", false, 0);
                // Cung ma rieng o Merchant khac phai ton tai song song.
                insertMerchantUnit(c, merchantB, "RO", false, 0);
                // Trung ma khong phan biet hoa/thuong trong cung Merchant bi chan.
                assertThrows(SQLException.class,
                        () -> insertMerchantUnit(c, merchantA, "ro", false, 0));
                c.rollback();
            } finally {
                c.setAutoCommit(true);
            }
            c.setAutoCommit(false);
            try {
                // Khong cho phep thap phan ma precision > 0.
                assertThrows(SQLException.class, () -> insertMerchantUnit(
                        c, "pgtest-merchant-c-" + UUID.randomUUID(), "BO", false, 2));
                c.rollback();
            } finally {
                c.setAutoCommit(true);
            }
        }
    }

    @Test
    void vatRateTreatmentCheckRejectsExemptWithRate() throws Exception {
        try (Connection c = DriverManager.getConnection(url, user, password)) {
            c.setAutoCommit(false);
            try {
                assertThrows(SQLException.class, () -> {
                    try (PreparedStatement ps = c.prepareStatement("""
                            INSERT INTO product_schema.vat_classifications
                                (id, code, name, tax_treatment, rate_percent, status)
                            VALUES (?, 'VAT_PGTEST_EXEMPT', 'PgTest', 'EXEMPT', 5.00, 'ACTIVE')
                            """)) {
                        ps.setString(1, UUID.randomUUID().toString());
                        ps.executeUpdate();
                    }
                });
                c.rollback();
            } finally {
                c.setAutoCommit(true);
            }
        }
    }

    private void insertMerchantUnit(Connection c, String merchantId, String code,
            boolean allowFractional, int precision) throws Exception {
        try (PreparedStatement ps = c.prepareStatement("""
                INSERT INTO product_schema.merchant_units
                    (id, merchant_id, code, display_name, symbol, unit_group,
                     allow_fractional, decimal_precision, status, version)
                VALUES (?, ?, ?, 'Ro', 'ro', 'COUNT', ?, ?, 'ACTIVE', 0)
                """)) {
            ps.setString(1, UUID.randomUUID().toString());
            ps.setString(2, merchantId);
            ps.setString(3, code);
            ps.setBoolean(4, allowFractional);
            ps.setInt(5, precision);
            ps.executeUpdate();
        }
    }
}
