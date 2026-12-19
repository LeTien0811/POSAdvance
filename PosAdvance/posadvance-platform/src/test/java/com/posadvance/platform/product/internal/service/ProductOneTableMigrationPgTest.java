package com.posadvance.platform.product.internal.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.InetSocketAddress;
import java.net.Socket;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Dot 3B Commit 1: kiem chung V5_143 tren PostgreSQL QA local theo
 * mau UomVatMigrationPgTest: credential tu env QA_CORE_DB_USER/
 * QA_CORE_DB_PASSWORD, thieu env/DB thi tu skip (skip khong phai
 * PASS). Chua chay phia Muse (NOT_RUN). Owner chay sau khi Core
 * restart de Flyway ap V5_143:
 * mvn -Dtest=ProductOneTableMigrationPgTest test
 */
class ProductOneTableMigrationPgTest {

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
    void initialProductIsBooleanAndTemplatesMerged() throws Exception {
        try (Connection c = DriverManager.getConnection(url, user, password)) {
            assertEquals(1, scalar(c, """
                    SELECT count(*) FROM information_schema.columns
                    WHERE table_schema = 'product_schema' AND table_name = 'products'
                      AND column_name = 'initial_product' AND data_type = 'boolean'"""));
            // Moi template cu deu co ban thang trong products theo template_code.
            assertEquals(0, scalar(c, """
                    SELECT count(*) FROM product_schema.product_templates t
                    WHERE NOT EXISTS (SELECT 1 FROM product_schema.products p
                                      WHERE p.initial_product = true
                                        AND lower(p.template_code) = lower(t.template_code))"""));
            // Mau khong co assignment, san pham Merchant khong co template_code.
            assertEquals(0, scalar(c, """
                    SELECT count(*) FROM product_schema.products p
                    WHERE p.initial_product = true AND EXISTS (
                        SELECT 1 FROM product_schema.merchant_product_assignment mpa
                        WHERE mpa.product_id = p.product_id)"""));
        }
    }

    @Test
    void adoptBackfillAndBaseRows() throws Exception {
        try (Connection c = DriverManager.getConnection(url, user, password)) {
            // Adopt cu tro ban thang qua source_product_id.
            assertEquals(0, scalar(c, """
                    SELECT count(*) FROM product_schema.product_template_adoptions pta
                    JOIN product_schema.product_templates t
                      ON t.template_id = pta.template_id
                    WHERE NOT EXISTS (
                        SELECT 1 FROM product_schema.merchant_product_assignment mpa
                        JOIN product_schema.products src
                          ON src.product_id = mpa.source_product_id
                         AND src.initial_product = true
                         AND lower(src.template_code) = lower(t.template_code)
                        WHERE mpa.merchant_id = pta.merchant_id
                          AND mpa.product_id = pta.product_id)"""));
            // San pham Merchant co base_uom thi co dung mot dong base factor 1.
            assertEquals(0, scalar(c, """
                    SELECT count(*) FROM product_schema.products p
                    JOIN product_schema.merchant_product_assignment mpa
                      ON mpa.product_id = p.product_id
                    WHERE p.initial_product = false AND p.base_uom_code IS NOT NULL
                      AND (SELECT count(*) FROM product_schema.product_unit_conversions cv
                           WHERE cv.product_id = p.product_id AND cv.is_base
                             AND cv.conversion_factor = 1
                             AND cv.selling_unit_code = p.base_uom_code) <> 1"""));
            // Dong INACTIVE khong giu co base/mac dinh.
            assertEquals(0, scalar(c, """
                    SELECT count(*) FROM product_schema.product_unit_conversions
                    WHERE status <> 'ACTIVE'
                      AND (is_base OR is_default_selling OR is_default_purchasing)"""));
        }
    }

    @Test
    void storeSettingsVarcharAndOverrideGrant() throws Exception {
        try (Connection c = DriverManager.getConnection(url, user, password)) {
            assertEquals(3, scalar(c, """
                    SELECT count(*) FROM information_schema.columns
                    WHERE table_schema = 'catalog_schema'
                      AND table_name = 'store_product_selling_settings'
                      AND column_name IN ('merchant_id', 'store_id', 'product_id')
                      AND data_type = 'character varying'"""));
            assertEquals(2, scalar(c, """
                    SELECT count(*) FROM authorization_schema.business_roles r
                    JOIN authorization_schema.permissions p
                      ON p.code = 'STORE_PRODUCT_OVERRIDE'
                     AND p.permission_scope = 'STORE'
                     AND p.grant_classification = 'REDELEGABLE'
                     AND p.status = 'ACTIVE'
                    JOIN authorization_schema.role_permissions_assignment a
                      ON a.role_id = r.role_id AND a.permission_id = p.permission_id
                     AND a.active = true
                    WHERE r.code IN ('GROUP_OWNER', 'V2_MERCHANT_OWNER')
                      AND r.merchant_id IS NULL AND r.initial_role = true"""));
        }
    }

    @Test
    void legacyTablesRetainedAndV5144IndexesExist() throws Exception {
        try (Connection c = DriverManager.getConnection(url, user, password)) {
            // Quyet dinh 7: Dot 3B chua DROP bang/cot cu, chi don sau
            // Owner UAT sach luong moi o commit/ dot rieng.
            assertEquals(2, scalar(c, """
                    SELECT count(*) FROM information_schema.tables
                    WHERE table_schema = 'product_schema'
                      AND table_name IN ('product_templates',
                                         'product_template_adoptions')"""));
            assertEquals(4, scalar(c, """
                    SELECT count(*) FROM information_schema.columns
                    WHERE table_schema = 'product_schema'
                      AND table_name = 'products'
                      AND column_name IN ('unit_code', 'vat_classification',
                                          'sku', 'barcode')"""));
            // Index POS/giao dich V5_144 (tao IF NOT EXISTS vo dieu
            // kien) + index barcode POS V5_143.
            assertEquals(5, scalar(c, """
                    SELECT count(*) FROM pg_indexes
                    WHERE indexname IN (
                        'idx_puc_merchant_barcode',
                        'idx_mpa_merchant_lower_sku',
                        'idx_store_setting_merchant_store_display',
                        'idx_order_items_product_selling_unit',
                        'idx_inventory_movements_merchant_product')"""));
            // Cot van hanh Diem + da don vi mot bang.
            assertEquals(3, scalar(c, """
                    SELECT count(*) FROM information_schema.columns
                    WHERE table_schema = 'catalog_schema'
                      AND table_name = 'store_product_selling_settings'
                      AND column_name IN ('pos_visible', 'display_order',
                                          'local_note')"""));
            assertEquals(5, scalar(c, """
                    SELECT count(*) FROM information_schema.columns
                    WHERE table_schema = 'product_schema'
                      AND table_name = 'product_unit_conversions'
                      AND column_name IN ('is_base', 'barcode',
                          'is_default_selling', 'is_default_purchasing',
                          'status')"""));
            // Audit append-only ton tai.
            assertEquals(1, scalar(c, """
                    SELECT count(*) FROM information_schema.tables
                    WHERE table_schema = 'product_schema'
                      AND table_name = 'product_change_audit'"""));
        }
    }

    @Test
    void oneTableShapeInvariantsHoldOnData() throws Exception {
        try (Connection c = DriverManager.getConnection(url, user, password)) {
            // San pham Merchant khong mang template_code; mau khong
            // bi gan assignment (da kiem o test tren, giu invariant
            // hinh dang mot bang ke ca khi CHECK bi dung vi du lieu
            // ban: dong vi pham o day la tin hieu Owner xu ly).
            assertEquals(0, scalar(c, """
                    SELECT count(*) FROM product_schema.products
                    WHERE initial_product = false
                      AND template_code IS NOT NULL"""));
            // Toi da mot mac dinh ban/nhap ACTIVE moi san pham.
            assertEquals(0, scalar(c, """
                    SELECT count(*) FROM (
                        SELECT product_id
                        FROM product_schema.product_unit_conversions
                        WHERE status = 'ACTIVE' AND is_default_selling
                        GROUP BY product_id HAVING count(*) > 1) d"""));
            assertEquals(0, scalar(c, """
                    SELECT count(*) FROM (
                        SELECT product_id
                        FROM product_schema.product_unit_conversions
                        WHERE status = 'ACTIVE' AND is_default_purchasing
                        GROUP BY product_id HAVING count(*) > 1) d"""));
        }
    }
}
