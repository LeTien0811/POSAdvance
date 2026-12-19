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
 * Đợt 5 Commit 1: kiểm chứng V5_147 trên PostgreSQL QA local theo mẫu
 * PricingMultiUomMigrationPgTest: credential từ env QA_CORE_DB_USER/
 * QA_CORE_DB_PASSWORD, thiếu env/DB thì tự skip (skip không phải
 * PASS). Chưa chạy phía Muse (NOT_RUN). Owner chạy sau khi backup DB
 * + restart Core để Flyway áp V5_147 (đọc NOTICE dirty-data gate):
 * mvn -Dtest=PromotionDot5Commit1MigrationPgTest test
 */
class PromotionDot5Commit1MigrationPgTest {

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
    void multiUomColumnsUniqueAndChecksExist() throws Exception {
        try (Connection c = DriverManager.getConnection(url, user, password)) {
            assertEquals(1, scalar(c, """
                    SELECT count(*) FROM information_schema.columns
                    WHERE table_schema = 'catalog_schema'
                      AND table_name = 'promotion_items'
                      AND column_name = 'unit_code'
                      AND character_maximum_length = 32"""));
            assertEquals(2, scalar(c, """
                    SELECT count(*) FROM information_schema.columns
                    WHERE table_schema = 'catalog_schema'
                      AND table_name = 'promotions'
                      AND column_name IN ('starts_at_tz', 'ends_at_tz')
                      AND data_type = 'timestamp with time zone'"""));
            assertEquals(2, scalar(c, """
                    SELECT count(*) FROM information_schema.columns
                    WHERE table_schema = 'catalog_schema'
                      AND table_name = 'promotions'
                      AND column_name IN ('concentrated_program', 'legal_reference')"""));
            // UNIQUE mới có unit_code, UNIQUE cũ không unit_code đã gỡ.
            assertEquals(1, scalar(c, """
                    SELECT count(*) FROM pg_constraint
                    WHERE conname = 'uk_promotion_item_product_unit'"""));
            assertEquals(0, scalar(c, """
                    SELECT count(*) FROM pg_constraint
                    WHERE conname = 'ukjoc4rt7ca2ar6xdjty4oph5n1'"""));
            assertEquals(1, scalar(c, """
                    SELECT count(*) FROM pg_constraint
                    WHERE conname = 'ck_promotions_concentrated_legal'"""));
            // Claim/release unique idempotent hiện hữu được giữ nguyên.
            assertEquals(2, scalar(c, """
                    SELECT count(*) FROM pg_constraint
                    WHERE conname IN ('uk_promotion_claim_source',
                                      'uk_promotion_claim_release_return')"""));
            // Audit append-only + trigger chặn sửa/xóa.
            assertEquals(1, scalar(c, """
                    SELECT count(*) FROM information_schema.tables
                    WHERE table_schema = 'catalog_schema'
                      AND table_name = 'promotion_change_audit'"""));
            assertEquals(1, scalar(c, """
                    SELECT count(*) FROM pg_trigger
                    WHERE tgname = 'promotion_audit_immutable'
                      AND NOT tgisinternal"""));
            // Snapshot OrderItem additive Mục 10.4.
            assertEquals(5, scalar(c, """
                    SELECT count(*) FROM information_schema.columns
                    WHERE table_schema = 'order_schema'
                      AND table_name = 'order_items'
                      AND column_name IN ('promotion_unit_code',
                                          'promotion_nominal_discount',
                                          'promotion_applied_discount',
                                          'promotion_capped_by_legal_limit',
                                          'promotion_concentrated_program')"""));
        }
    }

    @Test
    void promotionManageSeededWithActiveOwnerGrants() throws Exception {
        try (Connection c = DriverManager.getConnection(url, user, password)) {
            assertEquals(1, scalar(c, """
                    SELECT count(*) FROM authorization_schema.permissions
                    WHERE code = 'PROMOTION_MANAGE' AND status = 'ACTIVE'
                      AND permission_scope = 'MERCHANT'
                      AND grant_classification = 'REDELEGABLE'"""));
            assertEquals(2, scalar(c, """
                    SELECT count(*)
                    FROM authorization_schema.business_roles r
                    JOIN authorization_schema.permissions p
                      ON p.code = 'PROMOTION_MANAGE' AND p.status = 'ACTIVE'
                    JOIN authorization_schema.role_permissions_assignment a
                      ON a.role_id = r.role_id AND a.permission_id = p.permission_id
                     AND a.active = true
                    WHERE r.code IN ('GROUP_OWNER', 'V2_MERCHANT_OWNER')
                      AND r.merchant_id IS NULL AND r.owner_scope = 'SYSTEM'
                      AND r.owner_id IS NULL AND r.initial_role = true
                      AND r.status = 'ACTIVE'"""));
            // Legacy song song, không bị gỡ.
            assertEquals(2, scalar(c, """
                    SELECT count(*) FROM authorization_schema.permissions
                    WHERE code IN ('PROMOTION_CATALOG', 'PROMOTION_MANAGEMENT')"""));
        }
    }

    @Test
    void promotionIndexesAndConcentratedLegalInvariantHold() throws Exception {
        // Commit 4 bổ sung: index tra cứu engine/list/audit của
        // V5_147 tồn tại, và bất biến dữ liệu tập trung luôn kèm
        // legalReference + khoảng tz hợp lệ trên dữ liệu QA thật
        // (đọc NOTICE dirty-data gate trước khi kết luận).
        try (Connection c = DriverManager.getConnection(url, user, password)) {
            assertEquals(4, scalar(c, """
                    SELECT count(*) FROM pg_indexes
                    WHERE schemaname = 'catalog_schema'
                      AND indexname IN ('idx_promotions_merchant_status_time',
                                        'idx_promotion_items_product_unit',
                                        'idx_promotion_stores_store_promotion',
                                        'idx_promotion_audit_promotion_time')"""));
            assertEquals(0, scalar(c, """
                    SELECT count(*) FROM catalog_schema.promotions
                    WHERE concentrated_program
                      AND (legal_reference IS NULL
                           OR length(btrim(legal_reference)) = 0)"""));
            assertEquals(0, scalar(c, """
                    SELECT count(*) FROM catalog_schema.promotions
                    WHERE starts_at_tz IS NOT NULL AND ends_at_tz IS NOT NULL
                      AND ends_at_tz <= starts_at_tz"""));
            // Item đã backfill đơn vị cơ sở không còn unit_code rỗng
            // ở chương trình đang chạy; dòng bẩn (nếu có) phải lộ ở
            // NOTICE V5_147 và dừng UAT phần liên quan.
            assertEquals(0, scalar(c, """
                    SELECT count(*) FROM catalog_schema.promotion_items i
                    JOIN catalog_schema.promotions p ON p.id = i.promotion_id
                    WHERE p.status = 'PUBLISHED'
                      AND (i.unit_code IS NULL OR btrim(i.unit_code) = '')"""));
        }
    }
}
