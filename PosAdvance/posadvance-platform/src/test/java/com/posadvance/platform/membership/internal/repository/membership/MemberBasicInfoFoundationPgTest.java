package com.posadvance.platform.membership.internal.repository.membership;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/**
 * Integration test MB-01 trên PostgreSQL thật (không mock repository).
 * Tạo database tạm riêng cho từng ca, không đụng DB QA. Cần biến môi trường:
 * MB01_PG_ADMIN_URL (vd jdbc:postgresql://127.0.0.1:55432/postgres),
 * MB01_PG_USER, MB01_PG_PASSWORD (user cần quyền CREATEDB).
 * Thiếu biến môi trường thì test tự skip (Assumptions).
 */
class MemberBasicInfoFoundationPgTest {

    private static String adminUrl;
    private static String user;
    private static String password;

    @BeforeAll
    static void requirePostgres() {
        adminUrl = System.getenv("MB01_PG_ADMIN_URL");
        user = System.getenv("MB01_PG_USER");
        password = System.getenv("MB01_PG_PASSWORD");
        Assumptions.assumeTrue(adminUrl != null && user != null && password != null,
                "Thiếu MB01_PG_ADMIN_URL/MB01_PG_USER/MB01_PG_PASSWORD");
    }

    private interface DbWork {
        void run(JdbcTemplate jdbc, String jdbcUrl) throws Exception;
    }

    private void withTempDb(DbWork work) throws Exception {
        String db = "mb01_" + UUID.randomUUID().toString().replace("-", "");
        try (Connection c = DriverManager.getConnection(adminUrl, user, password)) {
            c.createStatement().execute("CREATE DATABASE " + db);
        }
        String url = adminUrl.substring(0, adminUrl.lastIndexOf('/') + 1) + db;
        try {
            work.run(new JdbcTemplate(new DriverManagerDataSource(url, user, password)), url);
        } finally {
            try (Connection c = DriverManager.getConnection(adminUrl, user, password)) {
                c.createStatement().execute(
                        "SELECT pg_terminate_backend(pid) FROM pg_stat_activity WHERE datname = '" + db + "'");
                c.createStatement().execute("DROP DATABASE IF EXISTS " + db);
            }
        }
    }

    private void createLegacyMembership(JdbcTemplate jdbc) {
        jdbc.execute("CREATE SCHEMA membership_schema");
        jdbc.execute("""
                CREATE TABLE membership_schema.membership (
                    membership_id text PRIMARY KEY,
                    subject text NOT NULL UNIQUE,
                    first_name text, last_name text, full_name text,
                    email text, phone text,
                    status text NOT NULL DEFAULT 'ACTIVE',
                    status_reason text,
                    created_at timestamptz NOT NULL DEFAULT clock_timestamp(),
                    updated_at timestamptz,
                    version bigint NOT NULL DEFAULT 0)
                """);
    }

    private void runMigration(String jdbcUrl) throws Exception {
        String sql;
        try (InputStream in = getClass().getResourceAsStream(
                "/db/migration/V5_123__member_basic_info_foundation.sql")) {
            sql = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        try (Connection c = DriverManager.getConnection(jdbcUrl, user, password)) {
            c.setAutoCommit(false);
            try {
                c.createStatement().execute(sql);
                c.commit();
            } catch (SQLException e) {
                c.rollback();
                throw e;
            }
        }
    }

    private void seed(JdbcTemplate jdbc, String id, String phone) {
        jdbc.update("INSERT INTO membership_schema.membership (membership_id, subject, phone) VALUES (?, ?, ?)",
                id, "sub-" + id, phone);
    }

    @Test
    void migrationOnFreshAndLegacyDataNormalizesPhone() throws Exception {
        withTempDb((jdbc, url) -> {
            createLegacyMembership(jdbc);
            runMigration(url); // DB mới, bảng rỗng
            seed(jdbc, "a", null);
            seed(jdbc, "b", null); // nhiều NULL hợp lệ
        });
        withTempDb((jdbc, url) -> {
            createLegacyMembership(jdbc);
            seed(jdbc, "dash", "---");
            seed(jdbc, "dots", "...");
            seed(jdbc, "plus840", "+840 912.345-678");
            seed(jdbc, "plus84", "+84 (987) 654 321");
            seed(jdbc, "plain", "0901 234 567");
            runMigration(url);
            assertNull(jdbc.queryForObject(
                    "SELECT phone FROM membership_schema.membership WHERE membership_id='dash'", String.class));
            assertNull(jdbc.queryForObject(
                    "SELECT phone FROM membership_schema.membership WHERE membership_id='dots'", String.class));
            assertEquals("0912345678", jdbc.queryForObject(
                    "SELECT phone FROM membership_schema.membership WHERE membership_id='plus840'", String.class));
            assertEquals("0987654321", jdbc.queryForObject(
                    "SELECT phone FROM membership_schema.membership WHERE membership_id='plus84'", String.class));
            assertEquals("0901234567", jdbc.queryForObject(
                    "SELECT phone FROM membership_schema.membership WHERE membership_id='plain'", String.class));
            // Partial unique index chặn trùng số đã chuẩn hóa
            assertThrows(Exception.class, () -> seed(jdbc, "dup", "0912345678"));
        });
    }

    @Test
    void migrationFailsSafeOnDuplicatePhone() throws Exception {
        withTempDb((jdbc, url) -> {
            createLegacyMembership(jdbc);
            seed(jdbc, "x", "+84912345678");
            seed(jdbc, "y", "0912 345 678");
            assertThrows(SQLException.class, () -> runMigration(url));
        });
    }

    @Test
    void jwtGuardBlocksOldTokenWithoutVersionIncrease() throws Exception {
        withTempDb((jdbc, url) -> {
            createLegacyMembership(jdbc);
            runMigration(url);
            var repo = new MembershipIdentityJdbcRepository(jdbc);
            String id = repo.upsertVerifiedIdentity("s1", "An", "Nguyen", "Nguyen An",
                    "an@example.test", false, Instant.parse("2026-12-19T00:00:00Z"));
            jdbc.update("UPDATE membership_schema.membership SET name_synced_at = ? WHERE membership_id = ?",
                    java.sql.Timestamp.from(Instant.parse("2026-12-19T01:00:00.500Z")), id);
            long version = jdbc.queryForObject(
                    "SELECT version FROM membership_schema.membership WHERE membership_id=?", Long.class, id);

            // JWT cũ: tên giữ nguyên, email không đổi -> no-op, version không tăng
            assertEquals(id, repo.upsertVerifiedIdentity("s1", "Cu", "Ten", "Ten Cu",
                    "an@example.test", false, Instant.parse("2026-12-19T00:30:00Z")));
            assertEquals(version, jdbc.queryForObject(
                    "SELECT version FROM membership_schema.membership WHERE membership_id=?", Long.class, id));
            assertEquals("An", jdbc.queryForObject(
                    "SELECT first_name FROM membership_schema.membership WHERE membership_id=?", String.class, id));

            // iat bằng mốc (độ phân giải giây): vẫn bị chặn; thiếu iat: bị chặn
            repo.upsertVerifiedIdentity("s1", "Cu", "Ten", "Ten Cu",
                    "an@example.test", false, Instant.parse("2026-12-19T01:00:00Z"));
            repo.upsertVerifiedIdentity("s1", "Cu", "Ten", "Ten Cu", "an@example.test", false, null);
            assertEquals("An", jdbc.queryForObject(
                    "SELECT first_name FROM membership_schema.membership WHERE membership_id=?", String.class, id));
            assertEquals(version, jdbc.queryForObject(
                    "SELECT version FROM membership_schema.membership WHERE membership_id=?", Long.class, id));

            // JWT cũ nhưng email đổi: email cập nhật, tên giữ, version tăng
            repo.upsertVerifiedIdentity("s1", "Cu", "Ten", "Ten Cu",
                    "new@example.test", false, Instant.parse("2026-12-19T00:30:00Z"));
            assertEquals("new@example.test", jdbc.queryForObject(
                    "SELECT email FROM membership_schema.membership WHERE membership_id=?", String.class, id));
            assertEquals("An", jdbc.queryForObject(
                    "SELECT first_name FROM membership_schema.membership WHERE membership_id=?", String.class, id));

            // JWT mới hơn mốc: tên cập nhật bình thường
            repo.upsertVerifiedIdentity("s1", "Moi", "Ten", "Ten Moi",
                    "new@example.test", false, Instant.parse("2026-12-19T02:00:00Z"));
            assertEquals("Moi", jdbc.queryForObject(
                    "SELECT first_name FROM membership_schema.membership WHERE membership_id=?", String.class, id));
        });
    }

    @Test
    void concurrentUpsertAndOutboxInsertAreSafe() throws Exception {
        withTempDb((jdbc, url) -> {
            createLegacyMembership(jdbc);
            runMigration(url);
            try (var pool = Executors.newFixedThreadPool(8)) {
                List<Callable<String>> upserts = new ArrayList<>();
                for (int i = 0; i < 8; i++) {
                    upserts.add(() -> new MembershipIdentityJdbcRepository(
                            new JdbcTemplate(new DriverManagerDataSource(url, user, password)))
                            .upsertVerifiedIdentity("race", "An", "Nguyen", "Nguyen An",
                                    "race@example.test", false, Instant.parse("2026-12-19T00:00:00Z")));
                }
                var ids = new java.util.HashSet<String>();
                for (var f : pool.invokeAll(upserts)) {
                    ids.add(f.get());
                }
                assertEquals(1, ids.size());
                assertEquals(1, jdbc.queryForObject(
                        "SELECT count(*) FROM membership_schema.membership WHERE subject='race'", Integer.class));

                List<Callable<Boolean>> inserts = new ArrayList<>();
                for (int i = 0; i < 8; i++) {
                    int seq = i + 1;
                    inserts.add(() -> {
                        try {
                            new JdbcTemplate(new DriverManagerDataSource(url, user, password)).update("""
                                    INSERT INTO membership_schema.member_name_change_outbox
                                    (outbox_id, membership_id, subject, name_change_seq,
                                     new_first_name, new_last_name, actor_membership_id)
                                    VALUES (?, 'm1', 'race', ?, 'An', 'Nguyen', 'm1')
                                    """, UUID.randomUUID(), seq);
                            return true;
                        } catch (Exception e) {
                            return false;
                        }
                    });
                }
                long winners = 0;
                for (var f : pool.invokeAll(inserts)) {
                    if (f.get()) {
                        winners++;
                    }
                }
                assertEquals(1, winners); // partial unique PENDING: một thắng
            }
            // FAILED không chặn PENDING mới; trùng (subject, seq) bị chặn; CHECK hoạt động
            jdbc.update("UPDATE membership_schema.member_name_change_outbox SET status='FAILED' WHERE subject='race'");
            jdbc.update("""
                    INSERT INTO membership_schema.member_name_change_outbox
                    (outbox_id, membership_id, subject, name_change_seq, new_first_name, new_last_name, actor_membership_id)
                    VALUES (?, 'm1', 'race', 99, 'An', 'Nguyen', 'm1')""", UUID.randomUUID());
            assertThrows(Exception.class, () -> jdbc.update("""
                    INSERT INTO membership_schema.member_name_change_outbox
                    (outbox_id, membership_id, subject, name_change_seq, status, new_first_name, new_last_name, actor_membership_id)
                    VALUES (?, 'm1', 'race', 99, 'FAILED', 'An', 'Nguyen', 'm1')""", UUID.randomUUID()));
            assertThrows(Exception.class, () -> jdbc.update("""
                    INSERT INTO membership_schema.member_name_change_outbox
                    (outbox_id, membership_id, subject, name_change_seq, status, new_first_name, new_last_name, actor_membership_id)
                    VALUES (?, 'm1', 'other', 0, 'PENDING', 'An', 'Nguyen', 'm1')""", UUID.randomUUID()));
            assertTrue(jdbc.queryForObject(
                    "SELECT count(*) FROM membership_schema.member_profile_audit", Integer.class) == 0);
        });
    }
}
