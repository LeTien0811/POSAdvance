package com.posadvance.platform.membership.internal.basicinfo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.util.UUID;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.membership.internal.basicinfo.MemberBasicInfoEngine.RetryCommand;
import com.posadvance.platform.membership.internal.basicinfo.MemberBasicInfoEngine.UpdateCommand;

/**
 * Integration test MB-03 trên PostgreSQL thật (không mock repository).
 * Dùng chung MB01_PG_ADMIN_URL/MB01_PG_USER/MB01_PG_PASSWORD, thiếu thì skip.
 */
class MemberBasicInfoEnginePgTest {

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
        void run(JdbcTemplate jdbc, MemberBasicInfoEngine engine) throws Exception;
    }

    private void withTempDb(DbWork work) throws Exception {
        String db = "mb03_" + UUID.randomUUID().toString().replace("-", "");
        try (Connection c = DriverManager.getConnection(adminUrl, user, password)) {
            c.createStatement().execute("CREATE DATABASE " + db);
        }
        String url = adminUrl.substring(0, adminUrl.lastIndexOf('/') + 1) + db;
        try {
            DriverManagerDataSource dataSource = new DriverManagerDataSource(url, user, password);
            JdbcTemplate jdbc = new JdbcTemplate(dataSource);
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
            runMigration(url, "/db/migration/V5_123__member_basic_info_foundation.sql");
            runMigration(url, "/db/migration/V5_124__member_name_change_poller.sql");
            jdbc.update("""
                    INSERT INTO membership_schema.membership
                        (membership_id, subject, first_name, last_name, full_name, email, phone)
                    VALUES ('member-1', 'subject-1', 'Cu', 'Nguyen', 'Nguyen Cu',
                            'cu@example.test', '0901111111'),
                           ('member-2', 'subject-2', 'Hai', 'Le', 'Le Hai',
                            'hai@example.test', '0902222222')
                    """);
            work.run(jdbc, new MemberBasicInfoEngine(
                    jdbc, new DataSourceTransactionManager(dataSource)));
        } finally {
            try (Connection c = DriverManager.getConnection(adminUrl, user, password)) {
                c.createStatement().execute(
                        "SELECT pg_terminate_backend(pid) FROM pg_stat_activity WHERE datname = '"
                                + db + "'");
                c.createStatement().execute("DROP DATABASE IF EXISTS " + db);
            }
        }
    }

    private void runMigration(String jdbcUrl, String resource) throws Exception {
        String sql;
        try (InputStream in = getClass().getResourceAsStream(resource)) {
            sql = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        try (Connection c = DriverManager.getConnection(jdbcUrl, user, password)) {
            c.createStatement().execute(sql);
        }
    }

    private UpdateCommand update(String first, String last, String phone, long version) {
        return new UpdateCommand("member-1", "SYSTEM", "actor-1", first, last, phone,
                version, "ly do", null);
    }

    @Test
    void updatePhoneAndNameAtomicallyWithAudit() throws Exception {
        withTempDb((jdbc, engine) -> {
            var result = engine.update(update("Moi", "Tran", "+84 903 333 333", 0));
            assertEquals("UPDATED", result.phoneStatus());
            assertEquals("PENDING", result.nameSyncStatus());
            assertEquals(1L, result.nameChangeSeq());
            assertEquals(1L, result.version());
            assertEquals("0903333333", jdbc.queryForObject(
                    "SELECT phone FROM membership_schema.membership WHERE membership_id='member-1'",
                    String.class));
            // Tên trên Membership chưa đổi tới khi poller SYNCED.
            assertEquals("Cu", jdbc.queryForObject(
                    "SELECT first_name FROM membership_schema.membership WHERE membership_id='member-1'",
                    String.class));
            assertEquals(1, jdbc.queryForObject(
                    "SELECT count(*) FROM membership_schema.member_profile_audit "
                            + "WHERE sync_status='PENDING' AND after_phone='0903333333'",
                    Integer.class));
            var detail = engine.detail("member-1");
            assertEquals("PENDING", detail.nameSync().status());
            assertEquals("Moi", detail.nameSync().newFirstName());
        });
    }

    @Test
    void duplicatePhoneAndPendingBlockWholeRequest() throws Exception {
        withTempDb((jdbc, engine) -> {
            assertEquals("MEMBER_PHONE_DUPLICATED", assertThrows(BusinessException.class,
                    () -> engine.update(update("Moi", "Tran", "0902222222", 0))).getErrorCode());
            assertEquals(0, jdbc.queryForObject(
                    "SELECT count(*) FROM membership_schema.member_name_change_outbox",
                    Integer.class));
            engine.update(update("Moi", "Tran", "0901111111", 0));
            assertEquals("MEMBER_NAME_SYNC_PENDING", assertThrows(BusinessException.class,
                    () -> engine.update(update("Khac", "Pham", "0904444444", 0))).getErrorCode());
            assertEquals("0901111111", jdbc.queryForObject(
                    "SELECT phone FROM membership_schema.membership WHERE membership_id='member-1'",
                    String.class));
        });
    }

    @Test
    void clearPhoneNoopAndVersionConflict() throws Exception {
        withTempDb((jdbc, engine) -> {
            var noop = engine.update(update("Cu", "Nguyen", "+840901111111", 0));
            assertEquals("UNCHANGED", noop.phoneStatus());
            assertEquals("UNCHANGED", noop.nameSyncStatus());
            assertEquals(0L, noop.version());
            assertEquals(0, jdbc.queryForObject(
                    "SELECT count(*) FROM membership_schema.member_profile_audit", Integer.class));
            assertEquals("MEMBER_VERSION_CONFLICT", assertThrows(BusinessException.class,
                    () -> engine.update(update("Cu", "Nguyen", null, 9))).getErrorCode());
            var cleared = engine.update(update("Cu", "Nguyen", "", 0));
            assertEquals("UPDATED", cleared.phoneStatus());
            assertNull(jdbc.queryForObject(
                    "SELECT phone FROM membership_schema.membership WHERE membership_id='member-1'",
                    String.class));
        });
    }

    @Test
    void failedSupersededByEditAndRetryChecksSeq() throws Exception {
        withTempDb((jdbc, engine) -> {
            engine.update(update("Moi", "Tran", "0901111111", 0));
            jdbc.update("UPDATE membership_schema.member_name_change_outbox "
                    + "SET status='FAILED', attempt_count=5, last_error='X'");
            assertEquals("MEMBER_NAME_SYNC_NOT_RETRYABLE", assertThrows(BusinessException.class,
                    () -> engine.retry(new RetryCommand("member-1", "SYSTEM", "actor-1",
                            99L, "thu lai", null))).getErrorCode());
            var retried = engine.retry(new RetryCommand("member-1", "SYSTEM", "actor-1",
                    1L, "thu lai", null));
            assertEquals("PENDING", retried.nameSyncStatus());
            assertEquals(0, retried.attemptCount());
            jdbc.update("UPDATE membership_schema.member_name_change_outbox "
                    + "SET status='FAILED' WHERE name_change_seq=1");
            var edited = engine.update(update("Moi2", "Tran", "0901111111", 0));
            assertEquals(2L, edited.nameChangeSeq());
            assertEquals("SUPERSEDED", jdbc.queryForObject(
                    "SELECT status FROM membership_schema.member_name_change_outbox "
                            + "WHERE name_change_seq=1", String.class));
        });
    }
}
