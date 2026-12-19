package com.posadvance.platform.membership.internal.accountstatus;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.membership.internal.repository.membership.MembershipIdentityJdbcRepository;

/**
 * Integration test nền tảng khóa/đình chỉ (commit 1/4) trên PostgreSQL
 * thật: migration V5_128, chặn tự kích hoạt lại ADMIN_LOCK ở identity
 * upsert, mã lỗi ACCOUNT_LOCKED/ACCOUNT_SUSPENDED, lazy expiry ghi
 * audit + mail đúng một lần. Dùng chung biến môi trường MB01_PG_* như
 * MemberBasicInfoFoundationPgTest; thiếu thì tự skip.
 */
class AccountLockSuspendFoundationPgTest {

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
        String db = "lock1_" + UUID.randomUUID().toString().replace("-", "");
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

    private void runMigration(String jdbcUrl) throws Exception {
        // V5_129 (commit 2) thêm cột before/after cho audit trạng thái;
        // SuspensionExpiryService ghi các cột này nên schema test phải có.
        for (String migration : new String[] {
                "/db/migration/V5_128__member_account_lock_suspend_foundation.sql",
                "/db/migration/V5_129__member_account_status_audit_before_after.sql"}) {
            String sql;
            try (InputStream in = getClass().getResourceAsStream(migration)) {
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
    }

    private void seed(JdbcTemplate jdbc, String id, String status, String reason) {
        jdbc.update("""
                INSERT INTO membership_schema.membership
                    (membership_id, subject, full_name, email, status, status_reason)
                VALUES (?, ?, ?, ?, ?, ?)
                """, id, "sub-" + id, "Member " + id, id + "@example.test", status, reason);
    }

    @Test
    void migrationBackfillsLifecycleAndWidensChecks() throws Exception {
        withTempDb((jdbc, url) -> {
            createPreV128Schema(jdbc);
            seed(jdbc, "legacy-inactive", "INACTIVE", "WORK_ENDED");
            seed(jdbc, "legacy-active", "ACTIVE", null);
            jdbc.update("""
                    INSERT INTO membership_schema.member_session_refresh_outbox
                        (refresh_id, subject, correlation_id) VALUES (?, 'sub-x', 'corr-old')
                    """, UUID.randomUUID());
            runMigration(url);

            assertEquals("LIFECYCLE", jdbc.queryForObject(
                    "SELECT status_origin FROM membership_schema.membership WHERE membership_id='legacy-inactive'",
                    String.class));
            assertNull(jdbc.queryForObject(
                    "SELECT status_origin FROM membership_schema.membership WHERE membership_id='legacy-active'",
                    String.class));
            assertEquals("REFRESH", jdbc.queryForObject(
                    "SELECT event_type FROM membership_schema.member_session_refresh_outbox WHERE correlation_id='corr-old'",
                    String.class));
            // CHECK audit/mail/outbox đã mở rộng.
            jdbc.update("""
                    INSERT INTO membership_schema.member_profile_audit
                        (audit_id, membership_id, subject, actor_membership_id, actor_domain, action)
                    VALUES (?, 'legacy-active', 'sub-legacy-active', 'admin', 'SYSTEM', 'ACCOUNT_LOCK')
                    """, UUID.randomUUID());
            jdbc.update("""
                    INSERT INTO membership_schema.member_session_refresh_outbox
                        (refresh_id, subject, correlation_id, event_type)
                    VALUES (?, 'sub-x', 'corr-revoke', 'REVOKE')
                    """, UUID.randomUUID());
            // ADMIN_LOCK không được nằm ngoài INACTIVE; suspended_until
            // không được nằm ngoài SUSPENDED.
            assertThrows(Exception.class, () -> jdbc.update(
                    "UPDATE membership_schema.membership SET status_origin='ADMIN_LOCK' WHERE membership_id='legacy-active'"));
            assertThrows(Exception.class, () -> jdbc.update(
                    "UPDATE membership_schema.membership SET suspended_until=clock_timestamp() WHERE membership_id='legacy-active'"));
        });
    }

    @Test
    void identityUpsertBlocksAdminLockAndSuspendButAllowsLifecycleOwner() throws Exception {
        withTempDb((jdbc, url) -> {
            createPreV128Schema(jdbc);
            runMigration(url);
            seed(jdbc, "locked", "INACTIVE", "WORK_ENDED");
            jdbc.update("UPDATE membership_schema.membership SET status_origin='ADMIN_LOCK' WHERE membership_id='locked'");
            seed(jdbc, "suspended", "SUSPENDED", null);
            // PostgreSQL timestamptz chỉ giữ microsecond, cắt expected
            // về microsecond để so khớp sau vòng ghi/đọc DB.
            Instant until = Instant.now().plusSeconds(3600).truncatedTo(ChronoUnit.MICROS);
            jdbc.update("UPDATE membership_schema.membership SET suspended_until=? WHERE membership_id='suspended'",
                    Timestamp.from(until));
            seed(jdbc, "lifecycle", "INACTIVE", "WORK_ENDED");
            jdbc.update("UPDATE membership_schema.membership SET status_origin='LIFECYCLE' WHERE membership_id='lifecycle'");

            var repo = new MembershipIdentityJdbcRepository(jdbc);
            // allowInactiveOwner không tự mở khóa ADMIN_LOCK, kể cả reason WORK_ENDED.
            var lockedEx = assertThrows(BusinessException.class, () -> repo.upsertVerifiedIdentity(
                    "sub-locked", "A", "B", "B A", "locked@example.test", true, Instant.now()));
            assertEquals("ACCOUNT_LOCKED", lockedEx.getMessage());
            assertEquals("INACTIVE", jdbc.queryForObject(
                    "SELECT status FROM membership_schema.membership WHERE membership_id='locked'", String.class));

            var suspendedEx = assertThrows(BusinessException.class, () -> repo.upsertVerifiedIdentity(
                    "sub-suspended", "A", "B", "B A", "suspended@example.test", true, Instant.now()));
            assertEquals("ACCOUNT_SUSPENDED", suspendedEx.getMessage());
            assertEquals(until.toString(), suspendedEx.getDetails().get("suspendedUntil"));

            // INACTIVE vòng đời + allowInactiveOwner vẫn kích hoạt lại, origin xóa.
            assertEquals("lifecycle", repo.upsertVerifiedIdentity(
                    "sub-lifecycle", "A", "B", "B A", "lifecycle@example.test", true, Instant.now()));
            assertEquals("ACTIVE", jdbc.queryForObject(
                    "SELECT status FROM membership_schema.membership WHERE membership_id='lifecycle'", String.class));
            assertNull(jdbc.queryForObject(
                    "SELECT status_origin FROM membership_schema.membership WHERE membership_id='lifecycle'",
                    String.class));
        });
    }

    @Test
    void lazyExpiryActivatesOnceWithAuditAndMail() throws Exception {
        withTempDb((jdbc, url) -> {
            createPreV128Schema(jdbc);
            runMigration(url);
            seed(jdbc, "due", "SUSPENDED", "truncated-reason");
            jdbc.update("UPDATE membership_schema.membership SET suspended_until=clock_timestamp() - interval '1 minute' WHERE membership_id='due'");
            jdbc.update("""
                    INSERT INTO membership_schema.member_profile_audit
                        (audit_id, membership_id, subject, actor_membership_id, actor_domain, action, reason)
                    VALUES (?, 'due', 'sub-due', 'admin-1', 'SYSTEM', 'ACCOUNT_SUSPEND', 'full reason')
                    """, UUID.randomUUID());
            seed(jdbc, "not-due", "SUSPENDED", null);
            jdbc.update("UPDATE membership_schema.membership SET suspended_until=clock_timestamp() + interval '1 hour' WHERE membership_id='not-due'");

            var expiry = new SuspensionExpiryService(jdbc);
            assertFalse(expiry.expireSuspensionIfNeeded("not-due"));
            assertTrue(expiry.expireSuspensionIfNeeded("due"));
            // Lần hai là no-op: audit/mail vẫn đúng một bản ghi hết hạn.
            assertFalse(expiry.expireSuspensionIfNeeded("due"));
            assertFalse(expiry.expireSuspensionIfNeededBySubject("sub-due"));

            assertEquals("ACTIVE", jdbc.queryForObject(
                    "SELECT status FROM membership_schema.membership WHERE membership_id='due'", String.class));
            assertNull(jdbc.queryForObject(
                    "SELECT suspended_until FROM membership_schema.membership WHERE membership_id='due'",
                    Timestamp.class));
            assertEquals(1, jdbc.queryForObject("""
                    SELECT count(*) FROM membership_schema.member_profile_audit
                    WHERE membership_id='due' AND action='ACCOUNT_SUSPEND_EXPIRED'
                      AND actor_membership_id='admin-1' AND actor_domain='SYSTEM'
                    """, Integer.class));
            assertEquals(1, jdbc.queryForObject("""
                    SELECT count(*) FROM membership_schema.member_profile_mail_queue
                    WHERE membership_id='due' AND field_kind='ACCOUNT_STATUS'
                      AND before_value='SUSPENDED' AND after_value='ACTIVE' AND reason IS NULL
                    """, Integer.class));
            assertEquals("SUSPENDED", jdbc.queryForObject(
                    "SELECT status FROM membership_schema.membership WHERE membership_id='not-due'", String.class));
        });
    }
}
