package com.posadvance.platform.membership.internal.service.invitation;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;

import java.net.InetSocketAddress;
import java.net.Socket;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Kiểm chứng GroupInvitationService.expire() qua Spring ApplicationContext + CGLIB proxy thật trên PostgreSQL QA.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
// Close the cached context and unregister its authoritative actor provider before subsequent unit tests.
@org.springframework.test.annotation.DirtiesContext(classMode = org.springframework.test.annotation.DirtiesContext.ClassMode.AFTER_CLASS)
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:postgresql://127.0.0.1:55432/posadvance_core_qa_02",
        "spring.datasource.username=qa_core_user",
        "spring.datasource.password=qa_core_pass",
        "spring.jpa.hibernate.ddl-auto=validate",
        "spring.flyway.enabled=false",
        "spring.security.oauth2.resourceserver.jwt.issuer-uri=http://127.0.0.1:18080/realms/posadvance-qa",
        "spring.security.oauth2.resourceserver.jwt.jwk-set-uri=http://127.0.0.1:18080/jwks",
        "spring.kafka.listener.auto-startup=false",
        "keycloak.auth-server-url=http://127.0.0.1:18080",
        "keycloak.realm=posadvance-qa",
        "keycloak.client-id=qa",
        "keycloak.client-secret=qa",
        "identity.keycloak.client-id=qa-identity-client",
        "identity.keycloak.client-secret=qa-identity-secret-not-real",
        "staff.invitation.token-key=qa-ephemeral-invitation-key-longer-than-32-chars",
        "finance.security.aes-secret-key=0123456789abcdef0123456789abcdef"
})
class GroupInvitationServicePgTest {

    private static final String GROUP_ID = "QA-GRP-INV-EXPIRE-1";
    private static final String ISSUER_ID = "qa-grp-inv-issuer-1";
    private static final String ID_EXPIRED = "qa-grp-inv-expired-1";
    private static final String ID_ACTIVE = "qa-grp-inv-active-1";
    private static final String ID_REVOKED = "qa-grp-inv-revoked-1";

    @Autowired private GroupInvitationService service;
    @Autowired private JdbcTemplate jdbc;

    @BeforeAll
    static void checkPgAvailable() {
        boolean reachable = false;
        try (Socket s = new Socket()) {
            s.connect(new InetSocketAddress("127.0.0.1", 55432), 1000);
            reachable = true;
        } catch (Exception ignored) {}
        Assumptions.assumeTrue(reachable, "QA Postgres 127.0.0.1:55432 not reachable");
    }

    @BeforeEach
    @AfterEach
    void cleanup() {
        jdbc.update("DELETE FROM membership_schema.group_invitation WHERE group_id = ?", GROUP_ID);
        jdbc.update("DELETE FROM membership_schema.membership WHERE membership_id = ?", ISSUER_ID);
    }

    private void seedIssuer() {
        jdbc.update("""
                INSERT INTO membership_schema.membership
                (membership_id, subject, email, first_name, last_name, status, version, created_at, updated_at)
                VALUES (?, 'qa-sub-1', 'issuer@example.test', 'QA', 'Issuer', 'ACTIVE', 0, now(), now())
                """, ISSUER_ID);
    }

    private void insertInvitation(String id, String status, Instant expiresAt) {
        jdbc.update("""
                INSERT INTO membership_schema.group_invitation
                (invitation_id, group_id, issuer_id, email, first_name, role_id, working_start, zone_id, status, version,
                 approval_id, approval_hash, generation, token_hash, expires_at)
                VALUES (?, ?, ?, ?, 'QA', 'qa-role', ?, 'Asia/Ho_Chi_Minh', ?, 1,
                 'app-1', '0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef', 'gen-1', 'tok-hash-1', ?)
                """,
                id, GROUP_ID, ISSUER_ID, id + "@example.test", LocalDate.now(), status, Timestamp.from(expiresAt));
    }

    @Test
    void expireTransitionsOnlyOverduePendingInvitationsWithoutNpe() {
        seedIssuer();
        Instant now = Instant.now();
        insertInvitation(ID_EXPIRED, "PENDING", now.minus(10, ChronoUnit.MINUTES));
        insertInvitation(ID_ACTIVE, "PENDING", now.plus(10, ChronoUnit.MINUTES));
        insertInvitation(ID_REVOKED, "REVOKED", now.minus(10, ChronoUnit.MINUTES));

        service.expire();
        service.expire();

        var expiredRow = jdbc.queryForMap(
                "SELECT status, version FROM membership_schema.group_invitation WHERE invitation_id = ?", ID_EXPIRED);
        var activeRow = jdbc.queryForMap(
                "SELECT status, version FROM membership_schema.group_invitation WHERE invitation_id = ?", ID_ACTIVE);
        var revokedRow = jdbc.queryForMap(
                "SELECT status, version FROM membership_schema.group_invitation WHERE invitation_id = ?", ID_REVOKED);

        assertEquals("EXPIRED", expiredRow.get("status"));
        assertEquals(2L, ((Number) expiredRow.get("version")).longValue());
        assertEquals("PENDING", activeRow.get("status"));
        assertEquals(1L, ((Number) activeRow.get("version")).longValue());
        assertEquals("REVOKED", revokedRow.get("status"));
        assertEquals(1L, ((Number) revokedRow.get("version")).longValue());
    }
}
