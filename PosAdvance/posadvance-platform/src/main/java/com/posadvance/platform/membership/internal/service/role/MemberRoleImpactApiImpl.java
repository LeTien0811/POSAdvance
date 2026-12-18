package com.posadvance.platform.membership.internal.service.role;

import com.posadvance.platform.membership.api.memberRole.MemberRoleImpactApi;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
class MemberRoleImpactApiImpl implements MemberRoleImpactApi {
    private final org.springframework.jdbc.core.JdbcTemplate jdbc;

    @Override
    @Transactional(readOnly = true)
    public Dependencies countRetirementDependencies(String roleId) {
        return jdbc.queryForObject("""
                SELECT
                  (SELECT count(*) FROM membership_schema.member_working_context
                   WHERE role_id = ? AND working_status IN ('PENDING', 'WORKING')),
                  ((SELECT count(*) FROM membership_schema.invitation
                    WHERE jsonb_exists(role_proposal, ?) AND
                       (status = 'DRAFT' OR (status = 'PENDING' AND expires_at > current_timestamp)))
                   + (SELECT count(*) FROM membership_schema.invitation_draft
                      WHERE status = 'DRAFT' AND jsonb_exists(payload -> 'roleIds', ?))
                   + (SELECT count(*) FROM membership_schema.group_invitation
                      WHERE role_id = ? AND (status = 'DRAFT' OR (status = 'PENDING' AND expires_at > current_timestamp)))),
                  (SELECT count(*) FROM membership_schema.member_working_renewal
                   WHERE role_id = ? AND status IN ('DRAFT', 'PENDING_SIGNATURE', 'PENDING_APPROVAL', 'APPROVED')),
                  (SELECT count(*) FROM membership_schema.membership_roles_assignment
                   WHERE role_id = ? AND status = 'ACTIVE' AND revoked_at IS NULL
                   AND NOT EXISTS (SELECT 1 FROM membership_schema.member_working_context working
                     WHERE working.member_id = membership_roles_assignment.membership_id
                       AND ((working.working_id = membership_roles_assignment.work_assignment_id
                         AND working.working_scope = membership_roles_assignment.work_assignment_domain)
                         OR (working.legacy_merchant_assignment_id = membership_roles_assignment.work_assignment_id
                           AND working.working_scope = 'STORE'
                           AND membership_roles_assignment.work_assignment_domain = 'MERCHANT'))))
                """, (row, index) -> new Dependencies(row.getLong(1), row.getLong(2), row.getLong(3), row.getLong(4)),
                roleId, roleId, roleId, roleId, roleId, roleId);
    }

    @Override
    @Transactional(readOnly = true)
    public List<WorkingRoleUse> currentWorkingRoleUses(String roleId) {
        return jdbc.query("""
                SELECT work.working_id, member.subject
                FROM membership_schema.member_working_context work
                JOIN membership_schema.membership member ON member.membership_id = work.member_id
                WHERE work.role_id = ? AND work.working_status IN ('PENDING', 'WORKING')
                ORDER BY work.working_id
                """, (row, index) -> new WorkingRoleUse(row.getString(1), row.getString(2)), roleId);
    }


    @Override
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public long replaceWorkingAssignments(String fromRoleId, String toRoleId, String actor) {
        // Liên kết role nghiệp vụ: ai đã có role đích trong cùng work
        // assignment thì thu hồi role nguồn, còn lại chuyển sang role đích.
        jdbc.update("""
                UPDATE membership_schema.membership_roles_assignment source
                SET status = 'REVOKED', revoked_at = clock_timestamp(), revoked_by = ?
                WHERE source.role_id = ? AND source.status = 'ACTIVE' AND source.revoked_at IS NULL
                  AND source.work_assignment_domain <> 'SYSTEM'
                  AND EXISTS (SELECT 1 FROM membership_schema.membership_roles_assignment target
                    WHERE target.membership_id = source.membership_id
                      AND target.work_assignment_id = source.work_assignment_id
                      AND target.work_assignment_domain = source.work_assignment_domain
                      AND target.role_id = ? AND target.status = 'ACTIVE'
                      AND target.revoked_at IS NULL)
                """, actor, fromRoleId, toRoleId);
        jdbc.update("""
                UPDATE membership_schema.membership_roles_assignment
                SET role_id = ?, assigned_by = ?
                WHERE role_id = ? AND status = 'ACTIVE' AND revoked_at IS NULL
                  AND work_assignment_domain <> 'SYSTEM'
                """, toRoleId, actor, fromRoleId);
        return jdbc.update("""
                UPDATE membership_schema.member_working_context
                SET role_id = ?
                WHERE role_id = ? AND working_status IN ('PENDING', 'WORKING')
                """, toRoleId, fromRoleId);
    }
}
