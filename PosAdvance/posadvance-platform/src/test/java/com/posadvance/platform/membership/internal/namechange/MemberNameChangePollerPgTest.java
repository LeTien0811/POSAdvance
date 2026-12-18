package com.posadvance.platform.membership.internal.namechange;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import com.posadvance.platform.membership.internal.namechange.MemberNameChangeOutboxStore.ClaimedNameChange;

/**
 * Integration test MB-02 trên PostgreSQL thật (không mock repository),
 * Keycloak thay bằng fake port. Dùng chung biến môi trường với MB-01:
 * MB01_PG_ADMIN_URL, MB01_PG_USER, MB01_PG_PASSWORD (quyền CREATEDB).
 * Thiếu biến môi trường thì test tự skip.
 */
class MemberNameChangePollerPgTest {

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
        void run(JdbcTemplate jdbc, JdbcMemberNameChangeOutboxStore store) throws Exception;
    }

    private void withTempDb(DbWork work) throws Exception {
        String db = "mb02_" + UUID.randomUUID().toString().replace("-", "");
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
            work.run(jdbc, new JdbcMemberNameChangeOutboxStore(
                    jdbc, new DataSourceTransactionManager(dataSource)));
        } finally {
            try (Connection c = DriverManager.getConnection(adminUrl, user, password)) {
                c.createStatement().execute(
                        "SELECT pg_terminate_backend(pid) FROM pg_stat_activity WHERE datname = '" + db + "'");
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

    private UUID seed(JdbcTemplate jdbc, String membershipId, String subject) {
        jdbc.update("""
                INSERT INTO membership_schema.membership
                    (membership_id, subject, first_name, last_name, full_name, email)
                VALUES (?, ?, 'Cu', 'Nguyen', 'Nguyen Cu', 'cu@example.test')
                """, membershipId, subject);
        UUID outboxId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO membership_schema.member_name_change_outbox
                    (outbox_id, membership_id, subject, name_change_seq,
                     old_first_name, old_last_name, new_first_name, new_last_name,
                     actor_membership_id, reason, correlation_id)
                VALUES (?, ?, ?, 1, 'Cu', 'Nguyen', 'Moi', 'Tran', 'actor-1', 'sua ten', 'corr-1')
                """, outboxId, membershipId, subject);
        return outboxId;
    }

    @Test
    void syncedUpdatesMembershipOutboxAndAudit() throws Exception {
        withTempDb((jdbc, store) -> {
            UUID outboxId = seed(jdbc, "member-1", "subject-1");
            List<ClaimedNameChange> claimed = store.claimBatch(20, Duration.ofMinutes(2));
            assertEquals(1, claimed.size());
            assertTrue(store.markSynced(claimed.get(0)));

            assertEquals("Moi", jdbc.queryForObject(
                    "SELECT first_name FROM membership_schema.membership WHERE membership_id='member-1'",
                    String.class));
            assertEquals("Tran Moi", jdbc.queryForObject(
                    "SELECT full_name FROM membership_schema.membership WHERE membership_id='member-1'",
                    String.class));
            assertNotNull(jdbc.queryForObject(
                    "SELECT name_synced_at FROM membership_schema.membership WHERE membership_id='member-1'",
                    Object.class));
            assertEquals("SYNCED", jdbc.queryForObject(
                    "SELECT status FROM membership_schema.member_name_change_outbox WHERE outbox_id=?",
                    String.class, outboxId));
            assertEquals(1, jdbc.queryForObject(
                    "SELECT count(*) FROM membership_schema.member_profile_audit "
                            + "WHERE action='NAME_SYNC' AND actor_domain='SYSTEM' AND correlation_id='corr-1'",
                    Integer.class));
        });
    }

    @Test
    void staleClaimTokenRollsBackEverything() throws Exception {
        withTempDb((jdbc, store) -> {
            seed(jdbc, "member-1", "subject-1");
            ClaimedNameChange claimed = store.claimBatch(20, Duration.ofMinutes(2)).get(0);
            ClaimedNameChange stale = new ClaimedNameChange(
                    claimed.outboxId(), claimed.membershipId(), claimed.subject(), claimed.nameChangeSeq(),
                    claimed.oldFirstName(), claimed.oldLastName(), claimed.newFirstName(), claimed.newLastName(),
                    claimed.attemptCount(), claimed.actorMembershipId(), claimed.reason(),
                    claimed.correlationId(), UUID.randomUUID());
            assertFalse(store.markSynced(stale));
            assertEquals("Cu", jdbc.queryForObject(
                    "SELECT first_name FROM membership_schema.membership WHERE membership_id='member-1'",
                    String.class));
            assertEquals(0, jdbc.queryForObject(
                    "SELECT count(*) FROM membership_schema.member_profile_audit", Integer.class));
        });
    }

    @Test
    void concurrentClaimOnlyOneWinsAndFailedRetryWorks() throws Exception {
        withTempDb((jdbc, store) -> {
            seed(jdbc, "member-1", "subject-1");
            var pool = Executors.newFixedThreadPool(2);
            try {
                Callable<Integer> claim = () -> store.claimBatch(20, Duration.ofMinutes(2)).size();
                int total = pool.submit(claim).get() + pool.submit(claim).get();
                assertEquals(1, total);
            } finally {
                pool.shutdownNow();
            }
            // Mô phỏng MB-03 thử đồng bộ lại: FAILED -> PENDING, attempt_count=0.
            jdbc.update("UPDATE membership_schema.member_name_change_outbox "
                    + "SET status='FAILED', claimed_at=NULL, claim_token=NULL");
            jdbc.update("UPDATE membership_schema.member_name_change_outbox "
                    + "SET status='PENDING', attempt_count=0, next_attempt_at=NULL");
            List<ClaimedNameChange> claimed = store.claimBatch(20, Duration.ofMinutes(2));
            assertEquals(1, claimed.size());
            assertEquals(0, claimed.get(0).attemptCount());
        });
    }
}
