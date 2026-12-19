package com.posadvance.platform.media.internal.service;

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
 * Media Đợt 2 Commit 1a: kiểm chứng V5_140 trên PostgreSQL QA local
 * theo mẫu CategoryOwnerMigrationPgTest: credential từ env
 * QA_CORE_DB_USER/QA_CORE_DB_PASSWORD, thiếu env/DB thì tự skip
 * (skip không phải PASS). Insert kiểm chứng nằm trong transaction
 * rollback. Chưa chạy phía Muse (NOT_RUN). Owner chạy sau khi Core
 * restart để Flyway áp V5_140+V5_141:
 * mvn -Dtest=MediaMigrationPgTest test
 */
class MediaMigrationPgTest {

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
                var rs = ps.executeQuery()) {
            assertTrue(rs.next(), sql);
            return rs.getLong(1);
        }
    }

    private void insertAsset(Connection c, String domain, String merchantId,
            String actor, String key, String status) throws Exception {
        String sql = """
                INSERT INTO media_schema.media_asset
                    (id, public_id, domain, merchant_id, actor_membership_id,
                     idempotency_key, request_fingerprint, status, secure_url,
                     mime_type, byte_size, width, height, claim_token,
                     attempt_count, last_attempt_at, correlation_id,
                     created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, repeat('a', 64), ?,
                        CASE WHEN ? IN ('UNATTACHED','ATTACHED')
                             THEN 'https://res.cloudinary.com/demo/image/upload/x.jpg'
                             ELSE NULL END,
                        'image/jpeg', 100, 10, 10, ?, 1, now(), ?, now(), now())
                """;
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            String id = UUID.randomUUID().toString();
            ps.setString(1, id);
            ps.setString(2, "posadvance/test/" + id);
            ps.setString(3, domain);
            ps.setString(4, merchantId);
            ps.setString(5, actor);
            ps.setString(6, key);
            ps.setString(7, status);
            ps.setString(8, status);
            ps.setString(9, UUID.randomUUID().toString());
            ps.setString(10, UUID.randomUUID().toString());
            ps.executeUpdate();
        }
    }

    @Test
    void v5140TableIndexesPermissionsAndGrantsExist() throws Exception {
        try (Connection c = DriverManager.getConnection(url, user, password)) {
            assertEquals(1, scalar(c, """
                    SELECT count(*) FROM information_schema.tables
                    WHERE table_schema='media_schema' AND table_name='media_asset'"""));
            // V5_141: request_fingerprint phai la varchar(64) khop
            // entity MediaAsset; char(64) o V5_140 lam Hibernate
            // schema validation chan khoi dong Core.
            assertEquals(1, scalar(c, """
                    SELECT count(*) FROM information_schema.columns
                    WHERE table_schema='media_schema'
                      AND table_name='media_asset'
                      AND column_name='request_fingerprint'
                      AND data_type='character varying'
                      AND character_maximum_length=64
                      AND is_nullable='NO'"""));
            assertEquals(1, scalar(c, """
                    SELECT count(*) FROM pg_indexes
                    WHERE schemaname='media_schema'
                      AND indexname='uk_media_asset_idempotency'
                      AND indexdef LIKE '%WHERE%idempotency_key IS NOT NULL%'
                      AND indexdef LIKE '%FAILED%'"""));
            assertEquals(3, scalar(c, """
                    SELECT count(*) FROM authorization_schema.permissions
                    WHERE code IN ('PRODUCT_MANAGE','SYSTEM_PRODUCT_READ',
                                   'SYSTEM_PRODUCT_MANAGE')
                      AND status='ACTIVE'"""));
            assertEquals(2, scalar(c, """
                    SELECT count(*) FROM authorization_schema.business_roles r
                    JOIN authorization_schema.permissions p ON p.code='PRODUCT_MANAGE'
                    JOIN authorization_schema.role_permissions_assignment a
                      ON a.role_id=r.role_id AND a.permission_id=p.permission_id
                     AND a.active=true
                    WHERE r.code IN ('GROUP_OWNER','V2_MERCHANT_OWNER')
                      AND r.merchant_id IS NULL AND r.initial_role=true
                      AND r.status='ACTIVE'"""));
            assertEquals(2, scalar(c, """
                    SELECT count(*) FROM authorization_schema.business_roles r
                    JOIN authorization_schema.permissions p
                      ON p.code IN ('SYSTEM_PRODUCT_READ','SYSTEM_PRODUCT_MANAGE')
                    JOIN authorization_schema.role_permissions_assignment a
                      ON a.role_id=r.role_id AND a.permission_id=p.permission_id
                     AND a.active=true
                    WHERE r.code='SYSTEM_ADMIN' AND r.merchant_id IS NULL
                      AND r.is_system_role=true AND r.status='ACTIVE'"""));
        }
    }

    @Test
    void partialUniqueIdempotencyThreeConsequences() throws Exception {
        try (Connection c = DriverManager.getConnection(url, user, password)) {
            c.setAutoCommit(false);
            try {
                String actor = "pg-actor-" + UUID.randomUUID();
                // Key null không chặn nhau.
                insertAsset(c, "MERCHANT", "m1", actor, null, "UPLOADING");
                insertAsset(c, "MERCHANT", "m1", actor, null, "UPLOADING");
                // FAILED giải phóng key.
                insertAsset(c, "MERCHANT", "m1", actor, "k1", "FAILED");
                insertAsset(c, "MERCHANT", "m1", actor, "k1", "UPLOADING");
                // UPLOADING giữ key: trùng phạm vi bị chặn.
                assertThrows(SQLException.class,
                        () -> insertAsset(c, "MERCHANT", "m1", actor, "k1", "UPLOADING"));
            } finally {
                c.rollback();
            }
        }
    }

    @Test
    void checkConstraintsRejectInvalidDomainMerchantAndAttach() throws Exception {
        try (Connection c = DriverManager.getConnection(url, user, password)) {
            c.setAutoCommit(false);
            try {
                String actor = "pg-actor-" + UUID.randomUUID();
                // Savepoint: loi CHECK abort transaction, rollback ve
                // savepoint de ca hai truong hop deu duoc kiem chung that.
                var sp1 = c.setSavepoint();
                assertThrows(SQLException.class,
                        () -> insertAsset(c, "SYSTEM", "m1", actor, null, "UPLOADING"));
                c.rollback(sp1);
                var sp2 = c.setSavepoint();
                assertThrows(SQLException.class,
                        () -> insertAsset(c, "MERCHANT", null, actor, null, "UPLOADING"));
                c.rollback(sp2);
            } finally {
                c.rollback();
            }
        }
    }
}
