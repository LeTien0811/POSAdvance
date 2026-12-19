package com.posadvance.platform.membership.internal.service.invitation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.InetSocketAddress;
import java.net.Socket;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Commit 6/6: kiểm chứng schema sau migration V5_135/V5_136 trên PostgreSQL
 * QA local (127.0.0.1:55432/posadvance_core_qa_02) theo mẫu
 * GroupInvitationServicePgTest, nhưng credential lấy từ biến môi trường
 * QA_CORE_DB_USER/QA_CORE_DB_PASSWORD thay vì ghi cứng trong source; thiếu
 * env hoặc DB không reachable thì test tự skip (Assumptions), không fail oan.
 * Chỉ đọc metadata schema, không ghi dữ liệu. Chưa chạy phía Muse (NOT_RUN).
 * Chạy local: đặt QA_CORE_DB_PASSWORD rồi mvn -Dtest=InvitationRenewalMigrationPgTest test
 * sau khi Core đã restart để Flyway áp V5_135/V5_136.
 */
class InvitationRenewalMigrationPgTest {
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

    private boolean columnExists(Connection c, String table, String column) throws Exception {
        try (PreparedStatement ps = c.prepareStatement("""
                SELECT 1 FROM information_schema.columns
                 WHERE table_schema = 'membership_schema' AND table_name = ? AND column_name = ?
                """)) {
            ps.setString(1, table);
            ps.setString(2, column);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    @Test
    void v5135AddsResendCooldownAndGroupPhoneColumns() throws Exception {
        try (Connection c = DriverManager.getConnection(url, user, password)) {
            assertTrue(columnExists(c, "invitation", "last_sent_at"),
                    "V5_135: invitation.last_sent_at phải tồn tại cho cooldown resend Staff/Store");
            assertTrue(columnExists(c, "group_invitation", "last_sent_at"),
                    "V5_135: group_invitation.last_sent_at phải tồn tại cho cooldown resend Group");
            assertTrue(columnExists(c, "group_invitation", "phone"),
                    "V5_135: group_invitation.phone phải tồn tại cho contract mời hợp nhất");
        }
    }

    @Test
    void v5136LiveRenewalIndexExcludesApplied() throws Exception {
        try (Connection c = DriverManager.getConnection(url, user, password);
                PreparedStatement ps = c.prepareStatement("""
                        SELECT indexdef FROM pg_indexes
                         WHERE schemaname = 'membership_schema'
                           AND indexname = 'uq_renewal_live_work'
                        """);
                ResultSet rs = ps.executeQuery()) {
            assertTrue(rs.next(), "uq_renewal_live_work phải tồn tại (V5_41, thay ở V5_136)");
            String definition = rs.getString(1);
            assertTrue(definition.contains("UNIQUE"), definition);
            for (String live : new String[] {"DRAFT", "PENDING_SIGNATURE", "PENDING_APPROVAL", "APPROVED"}) {
                assertTrue(definition.contains(live),
                        "Đơn sống phải gồm " + live + ": " + definition);
            }
            assertFalse(definition.contains("APPLIED"),
                    "V5_136: APPLIED là terminal, không được nằm trong partial unique: " + definition);
            assertEquals(1, countRows(c), "Chỉ một index uq_renewal_live_work");
        }
    }

    private int countRows(Connection c) throws Exception {
        try (PreparedStatement ps = c.prepareStatement("""
                SELECT count(*) FROM pg_indexes
                 WHERE schemaname = 'membership_schema' AND indexname = 'uq_renewal_live_work'
                """);
                ResultSet rs = ps.executeQuery()) {
            rs.next();
            return rs.getInt(1);
        }
    }
}
