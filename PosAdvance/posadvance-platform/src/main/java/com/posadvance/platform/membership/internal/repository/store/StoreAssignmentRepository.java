package com.posadvance.platform.membership.internal.repository.store;

import com.posadvance.platform.common.exception.BusinessException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class StoreAssignmentRepository {
    private final JdbcTemplate jdbc;

    public record IdentityAssignment(String membershipId, String subject, String sourceDomain, String merchantAssignmentId,
            String workingStatus, long version) { }
    public record NativeWorkingAssignment(String assignmentId, String membershipId, String storeId) { }

    public List<NativeWorkingAssignment> findActiveNativeAssignments(String subject) {
        return jdbc.query("""
                SELECT assignment.assignment_id, member.membership_id, assignment.store_id
                FROM membership_schema.store_membership_assignment assignment
                JOIN membership_schema.membership member ON member.membership_id = assignment.membership_id
                WHERE member.subject = ? AND member.status = 'ACTIVE' AND assignment.source_domain = 'STORE'
                  AND assignment.merchant_assignment_id IS NULL AND assignment.membership_type = 'STORE_STAFF'
                  AND assignment.working_status = 'WORKING' AND assignment.first_activated_at IS NOT NULL
                  AND assignment.ended_at IS NULL
                  AND NOT EXISTS (SELECT 1 FROM membership_schema.member_working_context work
                      WHERE work.working_id = assignment.assignment_id AND work.member_id = member.membership_id)
                """, (row, index) -> new NativeWorkingAssignment(row.getString(1), row.getString(2), row.getString(3)), subject);
    }

    public Optional<IdentityAssignment> findIdentityAssignment(String assignmentId, String storeId) {
        List<IdentityAssignment> rows = jdbc.query("""
                SELECT member.membership_id, member.subject, assignment.source_domain, assignment.merchant_assignment_id,
                       assignment.working_status, assignment.version
                FROM membership_schema.store_membership_assignment assignment
                JOIN membership_schema.membership member ON member.membership_id = assignment.membership_id
                WHERE assignment.assignment_id = ? AND assignment.store_id = ?
                """, (row, index) -> new IdentityAssignment(row.getString(1), row.getString(2), row.getString(3),
                row.getString(4), row.getString(5), row.getLong(6)), assignmentId, storeId);
        return rows.size() == 1 ? Optional.of(rows.getFirst()) : Optional.empty();
    }

    public long countWorkingUnknownOrigin(String subject) {
        Long count = jdbc.queryForObject("""
                SELECT count(*) FROM membership_schema.store_membership_assignment assignment
                JOIN membership_schema.membership member ON member.membership_id = assignment.membership_id
                WHERE member.subject = ? AND assignment.working_status = 'WORKING'
                  AND (assignment.source_domain IS NULL OR assignment.source_domain NOT IN ('STORE', 'MERCHANT')
                       OR (assignment.source_domain = 'STORE' AND assignment.merchant_assignment_id IS NOT NULL)
                       OR (assignment.source_domain = 'STORE' AND EXISTS (
                           SELECT 1 FROM membership_schema.member_merchant_assignment parent
                           WHERE parent.member_id = member.membership_id AND parent.working_status = 'WORKING'))
                       OR (assignment.source_domain = 'MERCHANT' AND NOT EXISTS (
                           SELECT 1 FROM membership_schema.member_merchant_assignment parent
                           WHERE parent.member_merchant_assignment_id = assignment.merchant_assignment_id
                             AND parent.member_id = member.membership_id AND parent.working_status = 'WORKING'
                             AND parent.working_scope = 'STORE' AND parent.ended_at IS NULL)))
                """, Long.class, subject);
        return count == null ? 0 : count;
    }

    public long countActiveNativeBySubject(String subject) {
        Long count = jdbc.queryForObject("""
                SELECT count(*) FROM membership_schema.store_membership_assignment assignment
                JOIN membership_schema.membership member ON member.membership_id = assignment.membership_id
                WHERE member.subject = ? AND member.status = 'ACTIVE' AND assignment.source_domain = 'STORE'
                  AND assignment.merchant_assignment_id IS NULL AND assignment.membership_type = 'STORE_STAFF'
                  AND assignment.working_status = 'WORKING' AND assignment.first_activated_at IS NOT NULL
                  AND assignment.ended_at IS NULL
                  AND NOT EXISTS (SELECT 1 FROM membership_schema.member_working_context work
                      WHERE work.working_id = assignment.assignment_id AND work.member_id = member.membership_id)
                """, Long.class, subject);
        return count == null ? 0 : count;
    }

    public boolean isActiveNativeAssignment(String assignmentId, String storeId, String subject, long version) {
        Boolean found = jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM membership_schema.store_membership_assignment assignment
                    JOIN membership_schema.membership member ON member.membership_id = assignment.membership_id
                    WHERE assignment.assignment_id = ? AND assignment.store_id = ? AND member.subject = ?
                      AND member.status = 'ACTIVE' AND assignment.source_domain = 'STORE'
                      AND assignment.merchant_assignment_id IS NULL AND assignment.membership_type = 'STORE_STAFF'
                      AND assignment.working_status = 'WORKING' AND assignment.first_activated_at IS NOT NULL
                      AND assignment.ended_at IS NULL AND assignment.version = ?)
                """, Boolean.class, assignmentId, storeId, subject, version);
        return Boolean.TRUE.equals(found);
    }

    public boolean isAssignmentOfSubject(String assignmentId, String storeId, String subject) {
        Boolean found = jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM membership_schema.store_membership_assignment a
                    JOIN membership_schema.membership m ON m.membership_id = a.membership_id
                    WHERE a.assignment_id = ? AND a.store_id = ? AND m.subject = ?)
                """, Boolean.class, assignmentId, storeId, subject);
        return Boolean.TRUE.equals(found);
    }

    public List<String> findWorkingStoreIdsBySubject(String subject) {
        return jdbc.query("""
                SELECT DISTINCT assignment.store_id
                FROM membership_schema.store_membership_assignment assignment
                JOIN membership_schema.membership member ON member.membership_id = assignment.membership_id
                WHERE member.subject = ? AND member.status = 'ACTIVE'
                  AND assignment.working_status = 'WORKING'
                  AND assignment.first_activated_at IS NOT NULL
                  AND assignment.ended_at IS NULL
                ORDER BY assignment.store_id
                """, (row, index) -> row.getString(1), subject);
    }

    public Optional<String> findMembershipId(String assignmentId) {
        List<String> ids = jdbc.query("""
                SELECT membership_id FROM membership_schema.store_membership_assignment WHERE assignment_id = ?
                """, (row, index) -> row.getString(1), assignmentId);
        return ids.size() == 1 ? Optional.of(ids.getFirst()) : Optional.empty();
    }

    public Optional<Long> findVersion(String assignmentId) {
        List<Long> versions = jdbc.query("SELECT version FROM membership_schema.store_membership_assignment WHERE assignment_id = ?",
                (row, index) -> row.getLong(1), assignmentId);
        return versions.size() == 1 ? Optional.of(versions.getFirst()) : Optional.empty();
    }

    public String activate(String storeId, String merchantId, String membershipId, String actorId,
            String sourceDomain, String merchantAssignmentId) {
        if (!("STORE".equals(sourceDomain) && merchantAssignmentId == null)
                && !("MERCHANT".equals(sourceDomain) && merchantAssignmentId != null && !merchantAssignmentId.isBlank())) {
            throw new BusinessException("STORE_ASSIGNMENT_SOURCE_INVALID", HttpStatus.CONFLICT);
        }
        List<String> members = jdbc.query("""
                SELECT status FROM membership_schema.membership WHERE membership_id = ? FOR UPDATE
                """, (row, index) -> row.getString(1), membershipId);
        if (members.size() != 1 || !"ACTIVE".equals(members.getFirst())) {
            throw new BusinessException("MEMBER_NOT_ACTIVE", HttpStatus.CONFLICT);
        }
        Boolean workingStore = jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM membership_schema.store_membership_assignment
                    WHERE membership_id = ? AND working_status = 'WORKING')
                """, Boolean.class, membershipId);
        Boolean conflictingMerchant = jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM membership_schema.member_merchant_assignment
                    WHERE member_id = ? AND working_status = 'WORKING'
                      AND (working_scope IS NULL OR working_scope <> 'STORE' OR merchant_id <> ?))
                """, Boolean.class, membershipId, merchantId);
        Long workingMerchants = jdbc.queryForObject("""
                SELECT count(*) FROM membership_schema.member_merchant_assignment
                WHERE member_id = ? AND working_status = 'WORKING'
                """, Long.class, membershipId);
        Boolean workingGroup = jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM membership_schema.group_member_assignment
                    WHERE member_id = ? AND working_status = 'WORKING')
                """, Boolean.class, membershipId);
        boolean invalidParent = "STORE".equals(sourceDomain) && !Long.valueOf(0).equals(workingMerchants);
        if ("MERCHANT".equals(sourceDomain)) {
            Boolean validParent = jdbc.queryForObject("""
                    SELECT EXISTS (SELECT 1 FROM membership_schema.member_merchant_assignment
                        WHERE member_merchant_assignment_id = ? AND member_id = ? AND merchant_id = ?
                          AND working_scope = 'STORE' AND working_status = 'WORKING'
                          AND first_activated_at IS NOT NULL AND ended_at IS NULL)
                    """, Boolean.class, merchantAssignmentId, membershipId, merchantId);
            invalidParent = !Long.valueOf(1).equals(workingMerchants) || !Boolean.TRUE.equals(validParent);
        }
        if (Boolean.TRUE.equals(workingStore) || Boolean.TRUE.equals(conflictingMerchant)
                || Boolean.TRUE.equals(workingGroup)
                || workingMerchants == null || workingMerchants > 1 || invalidParent) {
            throw new BusinessException("MEMBER_ALREADY_WORKING", HttpStatus.CONFLICT);
        }
        String assignmentId = UUID.randomUUID().toString();
        int written = jdbc.update("""
                INSERT INTO membership_schema.store_membership_assignment
                    (assignment_id, membership_id, store_id, membership_type, working_status,
                     assigned_by, assigned_at, first_activated_at, version, source_domain, merchant_assignment_id)
                VALUES (?, ?, ?, 'STORE_STAFF', 'WORKING', ?, clock_timestamp(), clock_timestamp(), 1, ?, ?)
                """, assignmentId, membershipId, storeId, actorId, sourceDomain, merchantAssignmentId);
        if (written != 1) {
            throw new BusinessException("STORE_ASSIGNMENT_CREATE_FAILED", HttpStatus.CONFLICT);
        }
        return assignmentId;
    }

    public long terminate(String assignmentId, String storeId, long expectedVersion) {
        List<Long> versions = jdbc.query("""
                UPDATE membership_schema.store_membership_assignment
                SET working_status = 'TERMINATED', ended_at = clock_timestamp(), version = version + 1
                WHERE assignment_id = ? AND store_id = ? AND working_status = 'WORKING' AND version = ?
                RETURNING version
                """, (row, index) -> row.getLong(1), assignmentId, storeId, expectedVersion);
        if (versions.size() != 1) {
            throw new BusinessException("CANONICAL_STORE_TERMINATION_CONFLICT", HttpStatus.CONFLICT);
        }
        return versions.getFirst();
    }
}
