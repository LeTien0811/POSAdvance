package com.posadvance.platform.membership.internal.passwordreset;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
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
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.membership.internal.passwordreset.KeycloakPasswordResetPort.Portal;
import com.posadvance.platform.membership.internal.passwordreset.MemberPasswordResetEngine.Command;
import com.posadvance.platform.membership.internal.passwordreset.MemberPasswordResetEngine.PasswordResetRetryException;
import com.posadvance.platform.membership.internal.passwordreset.MemberPasswordResetEngine.Result;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;

/**
 * Integration test reset mật khẩu (commit 2/3) trên PostgreSQL thật:
 * migration V5_131/V5_132 trên schema V5_128 giữ action cũ, audit +
 * REVOKE cùng transaction, thất bại chắc chắn nhả claim không audit
 * thành công mồ côi, hai request song song chỉ một lần gọi Keycloak,
 * lỗi DB ở TX2 sau 2xx giữ claim + log ERROR không PII, timeout mơ hồ
 * giữ claim khoảng 120 giây, cooldown/trần đếm đúng loại audit.
 * Dùng chung biến môi trường MB01_PG_* như các PgTest MB; thiếu thì
 * tự skip.
 */
class MemberPasswordResetEnginePgTest {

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

    /** Port giả lập Keycloak: đếm lần gọi, hành vi do từng test đặt. */
    private static class StubPort implements KeycloakPasswordResetPort {
        final AtomicInteger calls = new AtomicInteger();
        Supplier<Result> behavior = () -> new Result("me•••@example.test",
                false, true);

        @Override
        public Result requestPasswordReset(String subject, String membershipEmail,
                Portal portal) {
            calls.incrementAndGet();
            return behavior.get();
        }
    }

    private interface DbWork {
        void run(JdbcTemplate jdbc, StubPort port,
                DataSourceTransactionManager txManager) throws Exception;
    }

    private void withTempDb(boolean runResetMigrations, DbWork work) throws Exception {
        String db = "pwreset2_" + UUID.randomUUID().toString().replace("-", "");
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
            if (runResetMigrations) {
                runMigration(url, "/db/migration/V5_131__member_password_reset_foundation.sql");
                runMigration(url, "/db/migration/V5_132__member_password_reset_audit_detail.sql");
            }
            seed(jdbc, "actor-1", "ACTIVE");
            work.run(jdbc, new StubPort(),
                    new DataSourceTransactionManager(dataSource));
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

    private void seed(JdbcTemplate jdbc, String id, String status) {
        jdbc.update("""
                INSERT INTO membership_schema.membership
                    (membership_id, subject, full_name, email, status)
                VALUES (?, ?, ?, ?, ?)
                """, id, "sub-" + id, "Member " + id, id + "@example.test", status);
    }

    private void seedAudit(JdbcTemplate jdbc, String memberId, String actorId,
            String action, boolean ambiguous, Instant createdAt) {
        jdbc.update("""
                INSERT INTO membership_schema.member_profile_audit (
                    audit_id, membership_id, subject, actor_membership_id,
                    actor_domain, action, reason, correlation_id, ambiguous,
                    created_at)
                VALUES (gen_random_uuid(), ?, ?, ?, 'SYSTEM', ?, 'seed', ?, ?, ?)
                """, memberId, "sub-" + memberId, actorId, action,
                UUID.randomUUID().toString(), ambiguous,
                Timestamp.from(createdAt));
    }

    private Command cmd(String memberId, String actorId) {
        return new Command(memberId, "SYSTEM", actorId, "quen mat khau",
                Portal.SYSTEM, null);
    }

    private MemberPasswordResetEngine engine(JdbcTemplate jdbc,
            DataSourceTransactionManager txManager, StubPort port) {
        return new MemberPasswordResetEngine(jdbc, txManager, port);
    }

    private long count(JdbcTemplate jdbc, String sql, Object... args) {
        Long value = jdbc.queryForObject(sql, Long.class, args);
        return value == null ? 0 : value;
    }

    @Test
    void migrationOnV128SchemaPreservesActions() throws Exception {
        withTempDb(false, (jdbc, port, txManager) -> {
            // Audit cũ trước V5_131: PROFILE_UPDATE + ACCOUNT_LOCK.
            for (String action : new String[] { "PROFILE_UPDATE", "ACCOUNT_LOCK" }) {
                jdbc.update("""
                        INSERT INTO membership_schema.member_profile_audit (
                            audit_id, membership_id, subject, actor_membership_id,
                            actor_domain, action, reason, correlation_id)
                        VALUES (gen_random_uuid(), 'actor-1', 'sub-actor-1',
                                'actor-1', 'SYSTEM', ?, 'seed', ?)
                        """, action, UUID.randomUUID().toString());
            }
            // Chạy V5_131 + V5_132 qua chính kết nối của jdbc.
            jdbc.execute(new String(getClass().getResourceAsStream(
                    "/db/migration/V5_131__member_password_reset_foundation.sql")
                    .readAllBytes(), StandardCharsets.UTF_8));
            jdbc.execute(new String(getClass().getResourceAsStream(
                    "/db/migration/V5_132__member_password_reset_audit_detail.sql")
                    .readAllBytes(), StandardCharsets.UTF_8));
            seedAudit(jdbc, "actor-1", "actor-1", "PASSWORD_RESET_REQUESTED",
                    false, Instant.now());
            seedAudit(jdbc, "actor-1", "actor-1", "PASSWORD_RESET_FAILED",
                    true, Instant.now());
            assertEquals(4, count(jdbc,
                    "SELECT count(*) FROM membership_schema.member_profile_audit"));
            jdbc.update("""
                    INSERT INTO membership_schema.member_password_reset_state
                        (membership_id, claimed_by_membership_id, claim_correlation_id)
                    VALUES ('actor-1', 'actor-1', 'corr-1')
                    """);
            assertEquals(1, count(jdbc,
                    "SELECT count(*) FROM membership_schema.member_password_reset_state"));
        });
    }

    @Test
    void successWritesAuditAndRevokeInOneTxWithoutVersionChange() throws Exception {
        withTempDb(true, (jdbc, port, txManager) -> {
            seed(jdbc, "member-1", "ACTIVE");
            jdbc.update("UPDATE membership_schema.membership SET version = 7 "
                    + "WHERE membership_id = 'member-1'");
            Result result = engine(jdbc, txManager, port)
                    .execute(cmd("member-1", "actor-1"));
            assertEquals("RESET_EMAIL_SENT", result.status());
            assertEquals("me•••@example.test", result.maskedEmail());
            assertNotNull(result.requestedAt());
            assertEquals(1, port.calls.get());

            assertEquals(1, count(jdbc, """
                    SELECT count(*) FROM membership_schema.member_profile_audit
                    WHERE membership_id = 'member-1'
                      AND action = 'PASSWORD_RESET_REQUESTED'
                      AND actor_membership_id = 'actor-1' AND actor_domain = 'SYSTEM'
                      AND reason = 'quen mat khau'
                      AND masked_email = 'me•••@example.test'
                      AND correlation_id IS NOT NULL
                    """));
            // Audit không chứa email raw.
            assertEquals(0, count(jdbc, """
                    SELECT count(*) FROM membership_schema.member_profile_audit
                    WHERE masked_email LIKE '%member-1@example.test%'
                       OR reason LIKE '%@example.test%'
                    """));
            assertEquals(1, count(jdbc, """
                    SELECT count(*) FROM membership_schema.member_session_refresh_outbox
                    WHERE subject = 'sub-member-1' AND event_type = 'REVOKE'
                    """));
            // Correlation audit = correlation outbox (cùng TX2).
            assertEquals(1, count(jdbc, """
                    SELECT count(*) FROM membership_schema.member_profile_audit a
                    JOIN membership_schema.member_session_refresh_outbox o
                      ON o.correlation_id = a.correlation_id
                    WHERE a.membership_id = 'member-1'
                    """));
            assertEquals(7L, jdbc.queryForObject("""
                    SELECT version FROM membership_schema.membership
                    WHERE membership_id = 'member-1'
                    """, Long.class));
            assertNotNull(jdbc.queryForObject("""
                    SELECT last_requested_at
                    FROM membership_schema.member_password_reset_state
                    WHERE membership_id = 'member-1'
                    """, Timestamp.class));
            assertNull(jdbc.queryForObject("""
                    SELECT claimed_until
                    FROM membership_schema.member_password_reset_state
                    WHERE membership_id = 'member-1'
                    """, Timestamp.class));

            // Bấm lại ngay: cooldown 429, không gọi Keycloak lần hai.
            PasswordResetRetryException cooldown = assertThrows(
                    PasswordResetRetryException.class,
                    () -> engine(jdbc, txManager, port)
                            .execute(cmd("member-1", "actor-1")));
            assertEquals(HttpStatus.TOO_MANY_REQUESTS, cooldown.getStatus());
            assertTrue(cooldown.retryAfterSeconds() > 240
                    && cooldown.retryAfterSeconds() <= 300);
            assertEquals(1, port.calls.get());

            // Đích không ACTIVE 409, không tồn tại 404: không gọi port.
            seed(jdbc, "member-2", "SUSPENDED");
            assertEquals("MEMBER_STATUS_CONFLICT",
                    assertThrows(BusinessException.class,
                            () -> engine(jdbc, txManager, port)
                                    .execute(cmd("member-2", "actor-1")))
                            .getErrorCode());
            assertEquals("MEMBER_NOT_FOUND",
                    assertThrows(BusinessException.class,
                            () -> engine(jdbc, txManager, port)
                                    .execute(cmd("member-x", "actor-1")))
                            .getErrorCode());
            assertEquals(1, port.calls.get());
        });
    }

    @Test
    void definiteFailureReleasesClaimAmbiguousKeepsIt120s() throws Exception {
        withTempDb(true, (jdbc, port, txManager) -> {
            seed(jdbc, "member-1", "ACTIVE");
            port.behavior = () -> {
                throw new PasswordResetDispatchException("MEMBER_EMAIL_MISSING",
                        false, true, false, null, null);
            };
            BusinessException ex = assertThrows(BusinessException.class,
                    () -> engine(jdbc, txManager, port)
                            .execute(cmd("member-1", "actor-1")));
            assertEquals("MEMBER_EMAIL_MISSING", ex.getErrorCode());
            assertEquals(HttpStatus.CONFLICT, ex.getStatus());
            assertEquals(1, count(jdbc, """
                    SELECT count(*) FROM membership_schema.member_profile_audit
                    WHERE membership_id = 'member-1'
                      AND action = 'PASSWORD_RESET_FAILED' AND NOT ambiguous
                      AND error_code = 'MEMBER_EMAIL_MISSING'
                    """));
            assertEquals(0, count(jdbc, """
                    SELECT count(*) FROM membership_schema.member_profile_audit
                    WHERE membership_id = 'member-1'
                      AND action = 'PASSWORD_RESET_REQUESTED'
                    """));
            assertEquals(0, count(jdbc,
                    "SELECT count(*) FROM membership_schema.member_session_refresh_outbox"));
            assertNull(jdbc.queryForObject("""
                    SELECT claimed_until
                    FROM membership_schema.member_password_reset_state
                    WHERE membership_id = 'member-1'
                    """, Timestamp.class));

            // Mơ hồ (read timeout sau execute-actions): giữ claim ~120s.
            seed(jdbc, "member-2", "ACTIVE");
            port.behavior = () -> {
                throw new PasswordResetDispatchException("KEYCLOAK_SEND_AMBIGUOUS",
                        true, false, false, null, null);
            };
            Instant before = Instant.now();
            BusinessException ambiguous = assertThrows(BusinessException.class,
                    () -> engine(jdbc, txManager, port)
                            .execute(cmd("member-2", "actor-1")));
            assertEquals(HttpStatus.BAD_GATEWAY, ambiguous.getStatus());
            Timestamp claimedUntil = jdbc.queryForObject("""
                    SELECT claimed_until
                    FROM membership_schema.member_password_reset_state
                    WHERE membership_id = 'member-2'
                    """, Timestamp.class);
            assertNotNull(claimedUntil);
            long claimSeconds = Duration.between(before,
                    claimedUntil.toInstant()).getSeconds();
            assertTrue(claimSeconds >= 100 && claimSeconds <= 125,
                    "claimSeconds=" + claimSeconds);
            assertEquals(1, count(jdbc, """
                    SELECT count(*) FROM membership_schema.member_profile_audit
                    WHERE membership_id = 'member-2'
                      AND action = 'PASSWORD_RESET_FAILED' AND ambiguous
                    """));
            // Bấm lại trong lúc giữ claim: 429, không gọi port thêm.
            int callsBefore = port.calls.get();
            assertThrows(PasswordResetRetryException.class,
                    () -> engine(jdbc, txManager, port)
                            .execute(cmd("member-2", "actor-1")));
            assertEquals(callsBefore, port.calls.get());
        });
    }

    @Test
    void concurrentSameMemberCallsKeycloakOnceOther429() throws Exception {
        withTempDb(true, (jdbc, port, txManager) -> {
            seed(jdbc, "member-1", "ACTIVE");
            CountDownLatch entered = new CountDownLatch(1);
            CountDownLatch release = new CountDownLatch(1);
            port.behavior = () -> {
                entered.countDown();
                try {
                    if (!release.await(30, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("release timeout");
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException(e);
                }
                return new KeycloakPasswordResetPort.Result(
                        "me•••@example.test", false, true);
            };
            var engine = engine(jdbc, txManager, port);
            try (var executor = Executors.newFixedThreadPool(2)) {
                var first = executor.submit(
                        () -> engine.execute(cmd("member-1", "actor-1")));
                assertTrue(entered.await(30, TimeUnit.SECONDS));
                // Request thứ hai trong lúc request đầu đang gọi Keycloak:
                // claim TX1 đã commit nên nhận 429 ngay.
                PasswordResetRetryException ex = assertThrows(
                        PasswordResetRetryException.class,
                        () -> engine.execute(cmd("member-1", "actor-1")));
                assertEquals(HttpStatus.TOO_MANY_REQUESTS, ex.getStatus());
                release.countDown();
                assertEquals("RESET_EMAIL_SENT",
                        first.get(30, TimeUnit.SECONDS).status());
            }
            assertEquals(1, port.calls.get());
            assertEquals(1, count(jdbc, """
                    SELECT count(*) FROM membership_schema.member_profile_audit
                    WHERE membership_id = 'member-1'
                      AND action = 'PASSWORD_RESET_REQUESTED'
                    """));
        });
    }

    @Test
    void tx2DbErrorAfterKeycloak2xxLogsErrorNoPiiAndKeepsClaim() throws Exception {
        withTempDb(true, (jdbc, port, txManager) -> {
            seed(jdbc, "member-1", "ACTIVE");
            // Phá TX2: audit ghi được nhưng enqueue REVOKE lỗi -> rollback.
            jdbc.execute("DROP TABLE membership_schema.member_session_refresh_outbox");
            Logger logger = (Logger) LoggerFactory
                    .getLogger(MemberPasswordResetEngine.class);
            ListAppender<ILoggingEvent> appender = new ListAppender<>();
            appender.start();
            logger.addAppender(appender);
            try {
                BusinessException ex = assertThrows(BusinessException.class,
                        () -> engine(jdbc, txManager, port)
                                .execute(cmd("member-1", "actor-1")));
                assertEquals("PASSWORD_RESET_AUDIT_FAILED", ex.getErrorCode());
                assertEquals(HttpStatus.SERVICE_UNAVAILABLE, ex.getStatus());
            } finally {
                logger.detachAppender(appender);
                appender.stop();
            }
            assertEquals(1, port.calls.get());
            // Rollback TX2: không audit mồ côi.
            assertEquals(0, count(jdbc,
                    "SELECT count(*) FROM membership_schema.member_profile_audit"));
            // Claim vẫn được giữ (kéo dài best-effort sau lỗi).
            Timestamp claimedUntil = jdbc.queryForObject("""
                    SELECT claimed_until
                    FROM membership_schema.member_password_reset_state
                    WHERE membership_id = 'member-1'
                    """, Timestamp.class);
            assertNotNull(claimedUntil);
            assertTrue(claimedUntil.toInstant().isAfter(Instant.now()));
            String logs = appender.list.stream()
                    .map(ILoggingEvent::getFormattedMessage)
                    .reduce("", (a, b) -> a + "\n" + b);
            assertTrue(logs.contains("correlationId="), logs);
            assertTrue(logs.contains("actorMembershipId=actor-1"), logs);
            assertTrue(logs.contains("membershipId=member-1"), logs);
            assertTrue(logs.contains("subject=sub-member-1"), logs);
            assertFalse(logs.contains("member-1@example.test"), logs);
        });
    }

    @Test
    void cooldownAndCapsCountRequestedAndAmbiguousNotDefiniteFailed()
            throws Exception {
        withTempDb(true, (jdbc, port, txManager) -> {
            Instant now = Instant.now();
            // Cooldown: REQUESTED 2 phút trước.
            seed(jdbc, "member-1", "ACTIVE");
            seedAudit(jdbc, "member-1", "actor-1", "PASSWORD_RESET_REQUESTED",
                    false, now.minus(Duration.ofMinutes(2)));
            assertThrows(PasswordResetRetryException.class,
                    () -> engine(jdbc, txManager, port)
                            .execute(cmd("member-1", "actor-1")));

            // Trần member 5/24h: lần gần nhất 1h trước (hết cooldown).
            seed(jdbc, "member-2", "ACTIVE");
            for (int i = 1; i <= 5; i++) {
                seedAudit(jdbc, "member-2", "actor-2",
                        "PASSWORD_RESET_REQUESTED", false,
                        now.minus(Duration.ofHours(i)));
            }
            PasswordResetRetryException memberCap = assertThrows(
                    PasswordResetRetryException.class,
                    () -> engine(jdbc, txManager, port)
                            .execute(cmd("member-2", "actor-2")));
            assertTrue(memberCap.retryAfterSeconds() > Duration.ofHours(18).getSeconds());

            // FAILED chắc chắn không tính: 10 lần hụt vẫn gửi được.
            seed(jdbc, "member-3", "ACTIVE");
            for (int i = 0; i < 10; i++) {
                seedAudit(jdbc, "member-3", "actor-3", "PASSWORD_RESET_FAILED",
                        false, now.minus(Duration.ofMinutes(10 + i)));
            }
            assertEquals("RESET_EMAIL_SENT", engine(jdbc, txManager, port)
                    .execute(cmd("member-3", "actor-3")).status());

            // FAILED mơ hồ tính như đã gửi: cooldown từ lần mơ hồ.
            seed(jdbc, "member-4", "ACTIVE");
            seedAudit(jdbc, "member-4", "actor-4", "PASSWORD_RESET_FAILED",
                    true, now.minus(Duration.ofMinutes(2)));
            assertThrows(PasswordResetRetryException.class,
                    () -> engine(jdbc, txManager, port)
                            .execute(cmd("member-4", "actor-4")));

            // Trần actor 20/1h trên nhiều member khác nhau.
            seed(jdbc, "member-5", "ACTIVE");
            for (int i = 0; i < 20; i++) {
                seedAudit(jdbc, "other-" + i, "actor-9",
                        "PASSWORD_RESET_REQUESTED", false,
                        now.minus(Duration.ofMinutes(i + 1L)));
            }
            assertThrows(PasswordResetRetryException.class,
                    () -> engine(jdbc, txManager, port)
                            .execute(cmd("member-5", "actor-9")));
            // Actor khác vẫn gửi cho member-5 được.
            assertEquals("RESET_EMAIL_SENT", engine(jdbc, txManager, port)
                    .execute(cmd("member-5", "actor-1")).status());
        });
    }
}
