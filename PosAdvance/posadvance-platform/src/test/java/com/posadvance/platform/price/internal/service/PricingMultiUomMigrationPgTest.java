package com.posadvance.platform.price.internal.service;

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
 * Đợt 4 Commit 1: kiểm chứng V5_145 trên PostgreSQL QA local theo mẫu
 * ProductOneTableMigrationPgTest: credential từ env QA_CORE_DB_USER/
 * QA_CORE_DB_PASSWORD, thiếu env/DB thì tự skip (skip không phải
 * PASS). Chưa chạy phía Muse (NOT_RUN). Owner chạy sau khi backup DB
 * + restart Core để Flyway áp V5_145 (đọc NOTICE dirty-data gate):
 * mvn -Dtest=PricingMultiUomMigrationPgTest test
 */
class PricingMultiUomMigrationPgTest {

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
    void multiUomColumnsAndUniqueKeysExist() throws Exception {
        try (Connection c = DriverManager.getConnection(url, user, password)) {
            // product_id + unit_code trên cả 3 bảng tenant, tz trên lịch.
            assertEquals(6, scalar(c, """
                    SELECT count(*) FROM information_schema.columns
                    WHERE table_schema = 'catalog_schema'
                      AND table_name IN ('merchant_product_base_prices',
                                         'store_product_base_prices',
                                         'scheduled_product_pricings')
                      AND column_name IN ('product_id', 'unit_code')"""));
            assertEquals(2, scalar(c, """
                    SELECT count(*) FROM information_schema.columns
                    WHERE table_schema = 'catalog_schema'
                      AND table_name = 'scheduled_product_pricings'
                      AND column_name IN ('starts_at_tz', 'ends_at_tz')
                      AND data_type = 'timestamp with time zone'"""));
            // UNIQUE mới có unit_code, UNIQUE cũ không unit_code đã gỡ.
            assertEquals(2, scalar(c, """
                    SELECT count(*) FROM pg_constraint
                    WHERE conname IN ('uq_merchant_base_price_unit',
                                      'uq_store_base_price_unit')"""));
            assertEquals(0, scalar(c, """
                    SELECT count(*) FROM pg_constraint
                    WHERE conname IN ('uk1jjj67gfwebc1ydbjucmc9wxm',
                                      'uks9yh54jc4r8vrjw6c7i5n50vt')"""));
        }
    }

    @Test
    void scheduledStatusNormalizedAndTzBackfilled() throws Exception {
        try (Connection c = DriverManager.getConnection(url, user, password)) {
            assertEquals(0, scalar(c, """
                    SELECT count(*) FROM catalog_schema.scheduled_product_pricings
                    WHERE status = 'PUBLISHED'"""));
            assertEquals(0, scalar(c, """
                    SELECT count(*) FROM catalog_schema.scheduled_product_pricings
                    WHERE starts_at_tz IS NULL OR ends_at_tz IS NULL"""));
            // Mốc tz phải bằng giờ tường Asia/Ho_Chi_Minh của cột cũ.
            assertEquals(0, scalar(c, """
                    SELECT count(*) FROM catalog_schema.scheduled_product_pricings
                    WHERE starts_at_tz <> starts_at AT TIME ZONE 'Asia/Ho_Chi_Minh'
                       OR ends_at_tz <> ends_at AT TIME ZONE 'Asia/Ho_Chi_Minh'"""));
        }
    }

    @Test
    void sellingUnitPricesAbsorbedWithoutConflictLoss() throws Exception {
        try (Connection c = DriverManager.getConnection(url, user, password)) {
            // Mọi dòng ACTIVE cấp Chuỗi hoặc đã có dòng đích cùng khóa
            // (hợp nhất/xung đột khác tiền được NOTICE, không ghi đè).
            assertEquals(0, scalar(c, """
                    SELECT count(*) FROM catalog_schema.product_selling_unit_prices s
                    WHERE s.status = 'ACTIVE' AND s.store_id IS NULL
                      AND NOT EXISTS (
                          SELECT 1 FROM catalog_schema.merchant_product_base_prices b
                          WHERE b.merchant_id = s.merchant_id
                            AND b.product_id = s.product_id
                            AND b.unit_code = s.selling_unit_code)"""));
            assertEquals(0, scalar(c, """
                    SELECT count(*) FROM catalog_schema.product_selling_unit_prices s
                    WHERE s.status = 'ACTIVE' AND s.store_id IS NOT NULL
                      AND NOT EXISTS (
                          SELECT 1 FROM catalog_schema.store_product_base_prices b
                          WHERE b.merchant_id = s.merchant_id
                            AND b.store_id = s.store_id
                            AND b.product_id = s.product_id
                            AND b.unit_code = s.selling_unit_code)"""));
        }
    }

    @Test
    void auditTableAndPricingManageGrantExist() throws Exception {
        try (Connection c = DriverManager.getConnection(url, user, password)) {
            assertEquals(1, scalar(c, """
                    SELECT count(*) FROM information_schema.tables
                    WHERE table_schema = 'catalog_schema'
                      AND table_name = 'pricing_change_audit'"""));
            assertEquals(1, scalar(c, """
                    SELECT count(*) FROM authorization_schema.permissions
                    WHERE code = 'PRICING_MANAGE' AND status = 'ACTIVE'
                      AND permission_scope = 'MERCHANT'
                      AND grant_classification = 'REDELEGABLE'"""));
            assertEquals(2, scalar(c, """
                    SELECT count(*)
                    FROM authorization_schema.business_roles r
                    JOIN authorization_schema.permissions p
                      ON p.code = 'PRICING_MANAGE' AND p.status = 'ACTIVE'
                    JOIN authorization_schema.role_permissions_assignment a
                      ON a.role_id = r.role_id AND a.permission_id = p.permission_id
                     AND a.active = true
                    WHERE r.code IN ('GROUP_OWNER', 'V2_MERCHANT_OWNER')
                      AND r.merchant_id IS NULL AND r.initial_role = true
                      AND r.status = 'ACTIVE'"""));
        }
    }

    @Test
    void v5146GateAndExclusionConstraintsAreConsistent() throws Exception {
        try (Connection c = DriverManager.getConnection(url, user, password)) {
            // V5_146 da chay: flyway ghi nhan ca V5_145 va V5_146.
            assertEquals(2, scalar(c, """
                    SELECT count(*) FROM flyway_schema_history
                    WHERE version IN ('5.145', '5.146') AND success"""));
            // Exclusion chong lich ACTIVE hai scope: co ca hai khi
            // btree_gist dung duoc va du lieu sach; thieu ca hai thi
            // NOTICE SKIPPED o V5_145 (chi advisory lock) — khong duoc
            // co dung mot constraint nua voi.
            long exclusion = scalar(c, """
                    SELECT count(*) FROM pg_constraint
                    WHERE contype = 'x'
                      AND conrelid = 'catalog_schema.scheduled_product_pricings'::regclass""");
            assertTrue(exclusion == 0 || exclusion == 2,
                    "exclusion constraints=" + exclusion);
            // Khong lich ACTIVE nao chong nhau trong cung scope
            // (nua mo: lien ke [T1,T2)+[T2,T3) khong tinh chong).
            assertEquals(0, scalar(c, """
                    SELECT count(*) FROM catalog_schema.scheduled_product_pricings a
                    JOIN catalog_schema.scheduled_product_pricings b
                      ON a.pricing_id < b.pricing_id
                     AND a.merchant_id = b.merchant_id
                     AND a.product_id = b.product_id
                     AND a.unit_code = b.unit_code
                     AND a.store_id IS NOT DISTINCT FROM b.store_id
                     AND a.starts_at_tz < COALESCE(b.ends_at_tz, 'infinity'::timestamptz)
                     AND b.starts_at_tz < COALESCE(a.ends_at_tz, 'infinity'::timestamptz)
                    WHERE a.status = 'ACTIVE' AND b.status = 'ACTIVE'"""));
            // Gia am khong ton tai sau gate CHECK gia >= 0 (gia 0 hop le).
            assertEquals(0, scalar(c, """
                    SELECT (SELECT count(*) FROM catalog_schema.merchant_product_base_prices
                             WHERE base_sale_price < 0)
                         + (SELECT count(*) FROM catalog_schema.store_product_base_prices
                             WHERE base_sale_price < 0)
                         + (SELECT count(*) FROM catalog_schema.scheduled_product_pricings
                             WHERE base_sale_price < 0)"""));
        }
    }

    @Test
    void backfillReconciliationAndLegacyTablesStillPresent() throws Exception {
        try (Connection c = DriverManager.getConnection(url, user, password)) {
            // Doi soat hap thu: dong ACTIVE cap Chuoi trung khoa cung
            // so tien phai khop so tien dich; khac so tien la xung dot
            // NOTICE (khong ghi de) nen test chi khoa phan cung tien
            // va bao so xung dot qua assertion mem bang count >= 0.
            assertEquals(0, scalar(c, """
                    SELECT count(*) FROM catalog_schema.product_selling_unit_prices s
                    JOIN catalog_schema.merchant_product_base_prices b
                      ON b.merchant_id = s.merchant_id
                     AND b.product_id = s.product_id
                     AND b.unit_code = s.selling_unit_code
                    WHERE s.status = 'ACTIVE' AND s.store_id IS NULL
                      AND b.base_sale_price = s.sale_price
                      AND b.currency_code <> s.currency_code"""));
            // Expand-contract: bang cu CHUA DROP o Dot 4 Commit 4,
            // chi DROP o Commit 5 sau Owner UAT sach + lenh rieng.
            assertEquals(2, scalar(c, """
                    SELECT count(*) FROM information_schema.tables
                    WHERE table_schema = 'catalog_schema'
                      AND table_name IN ('product_selling_unit_prices',
                                         'system_product_base_prices')"""));
            // Mot san pham nhieu don vi: UNIQUE moi khong chan da don vi
            // (khong co hai dong trung khoa dich).
            assertEquals(0, scalar(c, """
                    SELECT count(*) FROM (
                        SELECT merchant_id, product_id, unit_code, count(*) AS n
                        FROM catalog_schema.merchant_product_base_prices
                        WHERE product_id IS NOT NULL AND unit_code IS NOT NULL
                        GROUP BY merchant_id, product_id, unit_code
                        HAVING count(*) > 1) dup"""));
        }
    }
}
