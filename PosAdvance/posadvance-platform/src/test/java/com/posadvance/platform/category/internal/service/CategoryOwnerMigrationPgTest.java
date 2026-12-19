package com.posadvance.platform.category.internal.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.InetSocketAddress;
import java.net.Socket;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.UUID;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Commit 1/7 Category đợt 1: kiểm chứng V5_137 trên PostgreSQL QA local
 * (127.0.0.1:55432/posadvance_core_qa_02) theo mẫu
 * InvitationRenewalMigrationPgTest: credential từ env
 * QA_CORE_DB_USER/QA_CORE_DB_PASSWORD, thiếu env/DB thì tự skip.
 * Mọi insert kiểm chứng nằm trong transaction rollback, không để lại dữ liệu.
 * Chưa chạy phía Muse (NOT_RUN). Owner chạy sau khi Core restart để Flyway
 * áp V5_137: đặt QA_CORE_DB_PASSWORD rồi
 * mvn -Dtest=CategoryOwnerMigrationPgTest test
 */
class CategoryOwnerMigrationPgTest {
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
                "QA_CORE_DB_USER/QA_CORE_DB_PASSWORD chưa đặt, bỏ qua Pg migration test");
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
                ResultSet rs = ps.executeQuery()) {
            assertTrue(rs.next(), sql);
            return rs.getLong(1);
        }
    }

    private String text(Connection c, String sql) throws Exception {
        try (PreparedStatement ps = c.prepareStatement(sql);
                ResultSet rs = ps.executeQuery()) {
            return rs.next() ? rs.getString(1) : null;
        }
    }

    @Test
    void v5137OwnerColumnCheckUniquesIndexesAndAuditExist() throws Exception {
        try (Connection c = DriverManager.getConnection(url, user, password)) {
            assertEquals(1, scalar(c, """
                    SELECT count(*) FROM information_schema.columns
                     WHERE table_schema='category_schema' AND table_name='categories'
                       AND column_name='owner_merchant_id'"""));
            assertEquals(1, scalar(c, """
                    SELECT count(*) FROM pg_constraint
                     WHERE conname='chk_categories_owner_by_initial'
                       AND conrelid='category_schema.categories'::regclass"""));
            // Partial index đọc Merchant đúng predicate initial_category=false.
            String merchantIndex = text(c, """
                    SELECT indexdef FROM pg_indexes
                     WHERE schemaname='category_schema'
                       AND indexname='idx_categories_merchant_owner_status_sort'""");
            assertTrue(merchantIndex != null
                    && merchantIndex.contains("owner_merchant_id")
                    && merchantIndex.contains("initial_category = false"), merchantIndex);
            assertEquals(1, scalar(c, """
                    SELECT count(*) FROM pg_indexes
                     WHERE schemaname='category_schema'
                       AND indexname='uq_categories_system_code_lower'"""));
            assertEquals(1, scalar(c, """
                    SELECT count(*) FROM pg_indexes
                     WHERE schemaname='category_schema'
                       AND indexname='uq_categories_merchant_owner_code_lower'"""));
            assertEquals(1, scalar(c, """
                    SELECT count(*) FROM information_schema.tables
                     WHERE table_schema='category_schema'
                       AND table_name='category_change_audit'"""));
            // Adopt cũ đã dọn: không còn dòng ownership trỏ Category SYSTEM.
            assertEquals(0, scalar(c, """
                    SELECT count(*) FROM category_schema.merchant_categories_assignment a
                      JOIN category_schema.categories cat ON cat.category_id=a.category_id
                     WHERE a.merchant_id IS NOT NULL AND a.product_id IS NULL
                       AND cat.initial_category=true"""));
            // Backfill đầy đủ: không Category riêng nào thiếu owner.
            assertEquals(0, scalar(c, """
                    SELECT count(*) FROM category_schema.categories
                     WHERE initial_category=false AND owner_merchant_id IS NULL"""));
        }
    }

    @Test
    void v5137CheckAndUniqueRejectViolations() throws Exception {
        try (Connection c = DriverManager.getConnection(url, user, password)) {
            c.setAutoCommit(false);
            try {
                // CHECK: Category riêng thiếu owner bị DB chặn.
                assertThrows(SQLException.class, () -> {
                    try (PreparedStatement ps = c.prepareStatement("""
                            INSERT INTO category_schema.categories
                              (category_id, code, name, status, sort_order,
                               initial_category, owner_merchant_id,
                               created_at, updated_at, version)
                            VALUES (?, ?, 'Pg check', 'ACTIVE', 0, false, NULL, now(), now(), 0)""")) {
                        ps.setString(1, UUID.randomUUID().toString());
                        ps.setString(2, "PGCHK" + UUID.randomUUID().toString().substring(0, 8));
                        ps.executeUpdate();
                    }
                });
                c.rollback();

                // CHECK: Category SYSTEM có owner bị DB chặn.
                assertThrows(SQLException.class, () -> {
                    try (PreparedStatement ps = c.prepareStatement("""
                            INSERT INTO category_schema.categories
                              (category_id, code, name, status, sort_order,
                               initial_category, owner_merchant_id,
                               created_at, updated_at, version)
                            VALUES (?, ?, 'Pg check', 'ACTIVE', 0, true, 'merchant-x', now(), now(), 0)""")) {
                        ps.setString(1, UUID.randomUUID().toString());
                        ps.setString(2, "SYS_PG" + UUID.randomUUID().toString().substring(0, 8));
                        ps.executeUpdate();
                    }
                });
                c.rollback();
            } finally {
                c.rollback();
                c.setAutoCommit(true);
            }
        }
    }

    @Test
    void v5137PermissionGrantsActive() throws Exception {
        try (Connection c = DriverManager.getConnection(url, user, password)) {
            assertEquals(2, scalar(c, """
                    SELECT count(*) FROM authorization_schema.business_roles r
                      JOIN authorization_schema.permissions p
                        ON p.code IN ('SYSTEM_CATEGORY_READ','SYSTEM_CATEGORY_MANAGE')
                       AND p.permission_scope='SYSTEM' AND p.status='ACTIVE'
                      JOIN authorization_schema.role_permissions_assignment a
                        ON a.role_id=r.role_id AND a.permission_id=p.permission_id AND a.active=true
                     WHERE r.code='SYSTEM_ADMIN' AND r.merchant_id IS NULL"""));
            assertEquals(4, scalar(c, """
                    SELECT count(*) FROM authorization_schema.business_roles r
                      JOIN authorization_schema.permissions p
                        ON p.code IN ('CATEGORY_READ','CATEGORY_MANAGE')
                       AND p.permission_scope='MERCHANT' AND p.status='ACTIVE'
                      JOIN authorization_schema.role_permissions_assignment a
                        ON a.role_id=r.role_id AND a.permission_id=p.permission_id AND a.active=true
                     WHERE r.code IN ('GROUP_OWNER','V2_MERCHANT_OWNER')
                       AND r.merchant_id IS NULL"""));
        }
    }

    @Test
    void v5138CategoryOwnerGrantsRepairedActive() throws Exception {
        try (Connection c = DriverManager.getConnection(url, user, password)) {
            // Metadata chuẩn Owner đã khóa: MERCHANT/REDELEGABLE/ACTIVE.
            assertEquals(2, scalar(c, """
                    SELECT count(*) FROM authorization_schema.permissions
                     WHERE code IN ('CATEGORY_READ','CATEGORY_MANAGE')
                       AND permission_scope='MERCHANT' AND status='ACTIVE'
                       AND grant_classification='REDELEGABLE'"""));
            // Đủ 4 grant ACTIVE: GROUP_OWNER + V2_MERCHANT_OWNER x READ/MANAGE.
            assertEquals(4, scalar(c, """
                    SELECT count(*) FROM authorization_schema.business_roles r
                      JOIN authorization_schema.permissions p
                        ON p.code IN ('CATEGORY_READ','CATEGORY_MANAGE')
                       AND p.permission_scope='MERCHANT' AND p.status='ACTIVE'
                      JOIN authorization_schema.role_permissions_assignment a
                        ON a.role_id=r.role_id AND a.permission_id=p.permission_id AND a.active=true
                     WHERE r.code IN ('GROUP_OWNER','V2_MERCHANT_OWNER')
                       AND r.merchant_id IS NULL AND r.owner_scope='SYSTEM'
                       AND r.owner_id IS NULL AND r.initial_role=true
                       AND r.status='ACTIVE'"""));
        }
    }

    @Test
    void v5139AuditMovedTemplateCountColumnExists() throws Exception {
        try (Connection c = DriverManager.getConnection(url, user, password)) {
            assertEquals(1, scalar(c, """
                    SELECT count(*) FROM information_schema.columns
                    WHERE table_schema='category_schema'
                      AND table_name='category_change_audit'
                      AND column_name='moved_template_count'
                      AND data_type='integer'"""));
        }
    }
}
