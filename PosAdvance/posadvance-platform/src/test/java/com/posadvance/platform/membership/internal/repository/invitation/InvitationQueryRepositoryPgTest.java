package com.posadvance.platform.membership.internal.repository.invitation;

import com.posadvance.platform.common.context.MembershipDomain;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.membership.internal.dto.session.MerchantSessionResponse.PendingInvitation;
import java.sql.Connection;
import java.sql.DriverManager;
import java.util.List;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InvitationQueryRepositoryPgTest {
    private static final String EMAIL = "recipient@example.test";

    @ParameterizedTest
    @ValueSource(strings = {"fresh", "upgrade"})
    void resolvesOnlyActiveInvitationsForVerifiedRecipient(String scenario) throws Exception {
        String port = System.getenv("POSADVANCE_INVITATION_TEST_PG_PORT");
        Assumptions.assumeTrue(port != null && port.matches("[0-9]+"),
                "Cần PostgreSQL thử nghiệm riêng với hai database loc0502_fresh và loc0502_upgrade");
        String url = "jdbc:postgresql://127.0.0.1:" + port + "/loc0502_" + scenario;
        Flyway flyway = Flyway.configure().dataSource(url, "postgres", "")
                .defaultSchema("merchants_schema")
                .schemas("merchants_schema", "authorization_schema", "catalog_schema", "product_schema",
                        "order_schema", "finance_schema", "accounting_schema")
                .cleanDisabled(true).load();
        flyway.migrate();
        flyway.validate();

        try (Connection connection = DriverManager.getConnection(url, "postgres", "")) {
            connection.setAutoCommit(false);
            try {
                verifyInvitationContract(new JdbcTemplate(new SingleConnectionDataSource(connection, true)));
            } finally {
                connection.rollback();
            }
        }
    }

    private void verifyInvitationContract(JdbcTemplate jdbc) {
        var queries = new InvitationQueryRepository(jdbc);
        var recipients = new InvitationRecipientRepository(jdbc);
        insertMember(jdbc, "loc0502_member");
        insertMember(jdbc, "loc0502_other");
        assertTrue(queries.findPendingForVerifiedEmail(EMAIL, null).isEmpty());

        insertBusinessInvitation(jdbc, "loc0502_m", "MERCHANT", "loc0502_merchant", EMAIL, true);
        insertBusinessInvitation(jdbc, "loc0502_s", "STORE", "loc0502_store", EMAIL, true);
        insertBusinessInvitation(jdbc, "loc0502_expired", "STORE", "loc0502_store", EMAIL, false);
        insertBusinessInvitation(jdbc, "loc0502_private", "MERCHANT", "loc0502_merchant", "other@example.test", true);
        insertGroupInvitation(jdbc, "loc0502_g", "loc0502_group_a", EMAIL, true);
        insertGroupInvitation(jdbc, "loc0502_g2", "loc0502_group_b", EMAIL, true);
        insertGroupInvitation(jdbc, "loc0502_g_expired", "loc0502_group_c", EMAIL, false);
        insertGroupInvitation(jdbc, "loc0502_g_private", "loc0502_group_a", "other@example.test", true);

        var expected = List.of("GROUP:loc0502_group_a", "GROUP:loc0502_group_b",
                "MERCHANT:loc0502_merchant", "STORE:loc0502_store");
        assertEquals(expected, invitationTargets(queries, "  RECIPIENT@EXAMPLE.TEST  ", null));
        assertTrue(queries.findPendingForVerifiedEmail("unrelated@example.test", "loc0502_member").isEmpty());
        assertTrue(queries.findInvitation(MembershipDomain.GROUP, "loc0502_group_a", "loc0502_g").isPresent());
        assertTrue(queries.findInvitation(MembershipDomain.GROUP, "loc0502_group_b", "loc0502_g").isEmpty());
        assertTrue(queries.findInvitation(MembershipDomain.MERCHANT, "loc0502_store", "loc0502_m").isEmpty());

        recipients.reserve(MembershipDomain.MERCHANT, "loc0502_m", "loc0502_merchant", "loc0502_member");
        recipients.reserve(MembershipDomain.MERCHANT, "loc0502_m", "loc0502_merchant", "loc0502_member");
        recipients.assertRecipient(MembershipDomain.MERCHANT, "loc0502_m", "loc0502_merchant", "loc0502_member");
        assertThrows(BusinessException.class, () -> recipients.reserve(
                MembershipDomain.MERCHANT, "loc0502_m", "loc0502_merchant", "loc0502_other"));
        assertThrows(BusinessException.class, () -> recipients.assertRecipient(
                MembershipDomain.MERCHANT, "loc0502_m", "loc0502_store", "loc0502_member"));
        assertThrows(BusinessException.class, () -> recipients.reserve(
                MembershipDomain.STORE, "loc0502_expired", "loc0502_store", "loc0502_member"));
        assertEquals(expected, invitationTargets(queries, EMAIL, "loc0502_member"));
        var unreserved = List.of("GROUP:loc0502_group_a", "GROUP:loc0502_group_b", "STORE:loc0502_store");
        assertEquals(unreserved, invitationTargets(queries, EMAIL, "loc0502_other"));
        assertEquals(unreserved, invitationTargets(queries, EMAIL, null));
        recipients.clear(MembershipDomain.MERCHANT, "loc0502_m");
        assertEquals(expected, invitationTargets(queries, EMAIL, null));
    }

    private List<String> invitationTargets(InvitationQueryRepository queries, String email, String memberId) {
        return queries.findPendingForVerifiedEmail(email, memberId).stream()
                .map(this::invitationTarget).sorted().toList();
    }

    private String invitationTarget(PendingInvitation invitation) {
        return invitation.targetDomain() + ":" + invitation.targetId();
    }

    private void insertMember(JdbcTemplate jdbc, String id) {
        jdbc.update("""
                INSERT INTO membership_schema.membership
                    (membership_id, subject, email, first_name, last_name, status, version, created_at, updated_at)
                VALUES (?, ?, ?, 'Fixture', 'Invitation', 'ACTIVE', 0, now(), now())
                """, id, id, id + "@example.test");
    }

    private void insertBusinessInvitation(JdbcTemplate jdbc, String id, String domain, String target,
            String email, boolean active) {
        jdbc.update("""
                INSERT INTO membership_schema.invitation
                    (invitation_id, target_domain, target_id, invited_by_domain, membership_type, issuer_subject,
                     email, first_name, last_name, role_proposal, status, generation, expires_at, invited_by, version)
                VALUES (?, ?, ?, 'GROUP', 'STAFF', 'loc0502_member', ?, 'Fixture', 'Invitation', '{}',
                        'PENDING', 'generation', now() + (? * interval '1 day'), 'loc0502_member', 1)
                """, id, domain, target, email, active ? 1 : -1);
    }

    private void insertGroupInvitation(JdbcTemplate jdbc, String id, String groupId, String email, boolean active) {
        jdbc.update("""
                INSERT INTO membership_schema.group_invitation
                    (invitation_id, group_id, issuer_id, email, first_name, role_id, working_start, zone_id,
                     status, version, approval_id, approval_hash, generation, token_hash, expires_at)
                VALUES (?, ?, 'loc0502_member', ?, 'Fixture', 'loc0502_role', current_date, 'Asia/Ho_Chi_Minh',
                        'PENDING', 1, 'approval', 'hash', 'generation', 'token', now() + (? * interval '1 day'))
                """, id, groupId, email, active ? 1 : -1);
    }
}
