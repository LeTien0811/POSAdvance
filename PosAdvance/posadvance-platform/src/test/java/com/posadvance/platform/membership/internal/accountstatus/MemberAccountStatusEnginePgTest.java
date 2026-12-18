package com.posadvance.platform.membership.internal.accountstatus;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.membership.internal.accountstatus.MemberAccountStatusEngine.Action;
import com.posadvance.platform.membership.internal.accountstatus.MemberAccountStatusEngine.Command;
import com.posadvance.platform.membership.internal.accountstatus.MemberAccountStatusEngine.Result;

/**
 * Integration test khóa/đình chỉ (commit 2/4) trên PostgreSQL thật:
 * máy trạng thái, audit + outbox REVOKE + mail ACCOUNT_STATUS cùng
 * transaction, no-op không audit/version, lệch version 409, worker
 * hết hạn đình chỉ dùng chung SuspensionExpiryService. Dùng chung biến
 * môi trường MB01_PG_* như các PgTest MB; thiếu thì tự skip.
 */
class MemberAccountStatusEnginePgTest {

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
        void run(JdbcTemplate jdbc, MemberAccountStatusEngine engine,
                DriverManagerDataSource dataSource) throws Exception;
    }

    private void withTempDb(DbWork work) throws Exception {
        String db = "lock2_" + UUID.randomUUID().toString().replace("-", "");
        try (Connection c = DriverManager.getConnection(adminUrl, user, password)) {
            c.createStatement().execute("CREATE DATABASE " + db);
        }
        String url = adminUrl.substring(0, adminUrl.lastIndexOf('/') + 1) + db;
        try {
            DriverManagerDataSource dataSource =
                    new DriverManagerDataSource(url, user, password);
            JdbcTemplate jdbc = new JdbcTemplate(dataSource);
            createPreV128Schema(jdbc);
            runMigration(url, "/db/migration/V5_128__member_account_lock_suspend_foundation.sql");
            runMigration(url, "/db/migration/V5_129__member_account_status_audit_before_after.sql");
            seed(jdbc, "actor-1", "ACTIVE", null, null);
            work.run(jdbc, new MemberAccountStatusEngine(
                    jdbc, new DataSourceTransactionManager(dataSource)), dataSource);
        } finally {
            try (Connection c = DriverManager.getConnection(adminUrl, user, password)) {
                c.createStatement().execute(
                        "SELECT pg_terminate_backend(pid) FROM pg_stat_activity WHERE datname = '"
                                + db + "'");
                c.createStatement().execute("DROP DATABASE IF EXISTS " + db);
            }
        }
    }

    /** Schema tối thiểu đúng trạng thái trước V5_128 (MB-01 + MB-05). */
    private void createPreV128Schema(JdbcTemplate jdbc) {
        jdbc.execute("CREATE SCHEMA membership_schema");
        jdbc.execute("""
                CREATE TABLE membership_schema.membership (
                    membership_id text PRIMARY KEY,
                    subject text NOT NULL UNIQUE,
                    first_name text, last_name text, full_name text,
                    email text, phone text, name_synced_at timestamptz,
                    status text NOT NULL DEFAULT 'ACTIVE',
                    status_reason text,
                    created_at timestamptz NOT NULL DEFAULT clock_timestamp(),
                    updated_at timestamptz,
                    version bigint NOT NULL DEFAULT 0)
                """);
        jdbc.execute("""
                CREATE TABLE membership_schema.member_profile_audit (
                    audit_id uuid PRIMARY KEY,
                    membership_id text NOT NULL,
                    subject text NOT NULL,
                    actor_membership_id text NOT NULL,
                    actor_domain text NOT NULL,
                    action text NOT NULL,
                    reason text,
                    correlation_id text,
                    created_at timestamptz NOT NULL DEFAULT clock_timestamp(),
                    CONSTRAINT ck_member_profile_audit_actor_domain
                        CHECK (actor_domain IN ('SYSTEM', 'CUSTOMER')),
                    CONSTRAINT ck_member_profile_audit_action
                        CHECK (action IN ('PROFILE_UPDATE', 'NAME_SYNC', 'NAME_SYNC_FAILED')))
                """);
        jdbc.execute("""
                CREATE TABLE membership_schema.member_session_refresh_outbox (
                    refresh_id uuid PRIMARY KEY,
                    subject text NOT NULL,
                    correlation_id text NOT NULL UNIQUE,
                    status text NOT NULL DEFAULT 'PENDING')
                """);
        jdbc.execute("""
                CREATE TABLE membership_schema.member_profile_mail_queue (
                    mail_id uuid PRIMARY KEY,
                    correlation_id text NOT NULL,
                    field_kind text NOT NULL,
                    membership_id text NOT NULL,
                    recipient_email text NOT NULL,
                    member_name text,
                    actor_display text NOT NULL,
                    before_value text, after_value text, reason text,
                    status text NOT NULL DEFAULT 'PENDING',
                    attempt_count int NOT NULL DEFAULT 0,
                    next_attempt_at timestamptz,
                    created_at timestamptz NOT NULL DEFAULT clock_timestamp(),
                    updated_at timestamptz NOT NULL DEFAULT clock_timestamp(),
                    CONSTRAINT uq_profile_mail_correlation_field UNIQUE (correlation_id, field_kind),
                    CONSTRAINT ck_profile_mail_field CHECK (field_kind IN ('PHONE', 'NAME')))
                """);
    }

    private void runMigration(String jdbcUrl, String path) throws Exception {
        String sql;
        try (InputStream in = getClass().getResourceAsStream(path)) {
            sql = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        try (Connection c = DriverManager.getConnection(jdbcUrl, user, password)) {
            c.setAutoCommit(false);
            try {
                c.createStatement().execute(sql);
                c.commit();
            } catch (Exception e) {
                c.rollback();
                throw e;
            }
        }
    }

    private void seed(JdbcTemplate jdbc, String id, String status, String origin,
            Instant suspendedUntil) {
        jdbc.update("""
                INSERT INTO membership_schema.membership
                    (membership_id, subject, full_name, email, status, status_origin,
                     suspended_until)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """, id, "sub-" + id, "Member " + id, id + "@example.test", status, origin,
                suspendedUntil == null ? null : Timestamp.from(suspendedUntil));
    }

    private Command cmd(String memberId, Action action, String reason,
            Instant until, long expectedVersion) {
        return new Command(memberId, action, "SYSTEM", "actor-1", reason, until,
                expectedVersion, null);
    }

    private long count(JdbcTemplate jdbc, String sql, Object... args) {
        Long value = jdbc.queryForObject(sql, Long.class, args);
        return value == null ? 0 : value;
    }

    @Test
    void lockWritesAuditRevokeMailAndTruncatedReason() throws Exception {
        withTempDb((jdbc, engine, dataSource) -> {
            seed(jdbc, "member-1", "ACTIVE", null, null);
            String longReason = "ly do ".repeat(30).trim();
            Result result = engine.execute(
                    cmd("member-1", Action.LOCK, longReason, null, 0));
            assertEquals("UPDATED", result.outcome());
            assertEquals("INACTIVE", result.status());
            assertEquals("ADMIN_LOCK", result.statusOrigin());
            assertEquals(1, result.version());

            assertEquals(64, jdbc.queryForObject("""
                    SELECT length(status_reason) FROM membership_schema.membership
                    WHERE membership_id = 'member-1'
                    """, Integer.class));
            assertEquals(longReason, jdbc.queryForObject("""
                    SELECT reason FROM membership_schema.member_profile_audit
                    WHERE membership_id = 'member-1' AND action = 'ACCOUNT_LOCK'
                      AND before_status = 'ACTIVE' AND after_status = 'INACTIVE'
                    """, String.class));
            assertEquals(1, count(jdbc, """
                    SELECT count(*) FROM membership_schema.member_session_refresh_outbox
                    WHERE subject = 'sub-member-1' AND event_type = 'REVOKE'
                    """));
            // Mail ACCOUNT_STATUS không chứa nguyên văn lý do.
            assertEquals(1, count(jdbc, """
                    SELECT count(*) FROM membership_schema.member_profile_mail_queue
                    WHERE membership_id = 'member-1' AND field_kind = 'ACCOUNT_STATUS'
                      AND reason IS NULL AND after_value = 'INACTIVE'
                    """));

            // Khóa lại member đã khóa: no-op, không audit/version mới.
            Result again = engine.execute(cmd("member-1", Action.LOCK, "khoa lai", null, 1));
            assertEquals("UNCHANGED", again.outcome());
            assertEquals(1, again.version());
            assertEquals(1, count(jdbc, """
                    SELECT count(*) FROM membership_schema.member_profile_audit
                    WHERE membership_id = 'member-1'
                    """));

            // Mở khóa về ACTIVE, xóa origin + status_reason, không REVOKE thêm.
            Result unlocked = engine.execute(
                    cmd("member-1", Action.UNLOCK, "da xu ly xong", null, 1));
            assertEquals("ACTIVE", unlocked.status());
            assertNull(unlocked.statusOrigin());
            assertNull(jdbc.queryForObject("""
                    SELECT status_reason FROM membership_schema.membership
                    WHERE membership_id = 'member-1'
                    """, String.class));
            assertEquals(1, count(jdbc, """
                    SELECT count(*) FROM membership_schema.member_session_refresh_outbox
                    WHERE subject = 'sub-member-1' AND event_type = 'REVOKE'
                    """));
        });
    }

    @Test
    void lifecycleUpgradeAndInvalidTransitions() throws Exception {
        withTempDb((jdbc, engine, dataSource) -> {
            seed(jdbc, "member-1", "INACTIVE", "LIFECYCLE", null);
            // Mở khóa INACTIVE vòng đời qua luồng này: 409.
            BusinessException ex = assertThrows(BusinessException.class,
                    () -> engine.execute(cmd("member-1", Action.UNLOCK, "mo", null, 0)));
            assertEquals("MEMBER_STATUS_CONFLICT", ex.getErrorCode());
            // Đình chỉ member đang INACTIVE: 409.
            assertThrows(BusinessException.class, () -> engine.execute(cmd("member-1",
                    Action.SUSPEND, "dinh chi",
                    Instant.now().plus(Duration.ofDays(1)), 0)));

            // Nâng mức LIFECYCLE -> ADMIN_LOCK ghi audit.
            Result upgraded = engine.execute(
                    cmd("member-1", Action.LOCK, "khoa boi admin", null, 0));
            assertEquals("UPDATED", upgraded.outcome());
            assertEquals("ADMIN_LOCK", upgraded.statusOrigin());
            assertEquals(1, count(jdbc, """
                    SELECT count(*) FROM membership_schema.member_profile_audit
                    WHERE membership_id = 'member-1' AND action = 'ACCOUNT_LOCK'
                      AND before_status = 'INACTIVE' AND after_status = 'INACTIVE'
                    """));
        });
    }

    @Test
    void suspendExtendLockFromSuspendedAndVersionConflict() throws Exception {
        withTempDb((jdbc, engine, dataSource) -> {
            seed(jdbc, "member-1", "ACTIVE", null, null);
            Instant until = Instant.now().plus(Duration.ofDays(7));
            Result suspended = engine.execute(
                    cmd("member-1", Action.SUSPEND, "dinh chi 7 ngay", until, 0));
            assertEquals("SUSPENDED", suspended.status());
            assertEquals(until, suspended.suspendedUntil());

            // Lệch expectedVersion: 409, không đổi trạng thái.
            BusinessException ex = assertThrows(BusinessException.class,
                    () -> engine.execute(cmd("member-1", Action.UNSUSPEND, "go", null, 0)));
            assertEquals("MEMBER_VERSION_CONFLICT", ex.getErrorCode());

            // Gia hạn đổi mốc, không enqueue REVOKE lần hai.
            Instant later = until.plus(Duration.ofDays(3));
            Result extended = engine.execute(
                    cmd("member-1", Action.SUSPEND, "gia han", later, 1));
            assertEquals(later, extended.suspendedUntil());
            assertEquals(1, count(jdbc, """
                    SELECT count(*) FROM membership_schema.member_session_refresh_outbox
                    WHERE subject = 'sub-member-1' AND event_type = 'REVOKE'
                    """));
            assertTrue(jdbc.queryForObject("""
                    SELECT after_value FROM membership_schema.member_profile_mail_queue
                    WHERE membership_id = 'member-1' AND field_kind = 'ACCOUNT_STATUS'
                    ORDER BY created_at DESC LIMIT 1
                    """, String.class).startsWith("SUSPENDED"));

            // Khóa nâng mức từ SUSPENDED: xóa suspended_until.
            Result locked = engine.execute(
                    cmd("member-1", Action.LOCK, "nang muc khoa", null, 2));
            assertEquals("INACTIVE", locked.status());
            assertNull(locked.suspendedUntil());
            assertNull(jdbc.queryForObject("""
                    SELECT suspended_until FROM membership_schema.membership
                    WHERE membership_id = 'member-1'
                    """, Timestamp.class));
        });
    }

    @Test
    void workerExpiresDueSuspensionExactlyOnce() throws Exception {
        withTempDb((jdbc, engine, dataSource) -> {
            seed(jdbc, "member-1", "SUSPENDED", null,
                    Instant.now().minus(Duration.ofMinutes(5)));
            seed(jdbc, "member-2", "SUSPENDED", null,
                    Instant.now().plus(Duration.ofDays(1)));
            var worker = new SuspensionExpiryWorker(jdbc,
                    new DataSourceTransactionManager(dataSource),
                    new SuspensionExpiryService(jdbc), 50);

            assertEquals(1, worker.poll());
            assertEquals("ACTIVE", jdbc.queryForObject("""
                    SELECT status FROM membership_schema.membership
                    WHERE membership_id = 'member-1'
                    """, String.class));
            assertEquals("SUSPENDED", jdbc.queryForObject("""
                    SELECT status FROM membership_schema.membership
                    WHERE membership_id = 'member-2'
                    """, String.class));

            // Lượt quét hai không ghi audit/mail trùng.
            assertEquals(0, worker.poll());
            assertEquals(1, count(jdbc, """
                    SELECT count(*) FROM membership_schema.member_profile_audit
                    WHERE membership_id = 'member-1'
                      AND action = 'ACCOUNT_SUSPEND_EXPIRED'
                    """));
            assertEquals(1, count(jdbc, """
                    SELECT count(*) FROM membership_schema.member_profile_mail_queue
                    WHERE membership_id = 'member-1' AND field_kind = 'ACCOUNT_STATUS'
                    """));
        });
    }
}
