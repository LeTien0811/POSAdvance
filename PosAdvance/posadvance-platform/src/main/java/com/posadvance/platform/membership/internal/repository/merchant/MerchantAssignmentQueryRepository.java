package com.posadvance.platform.membership.internal.repository.merchant;

import com.posadvance.platform.common.context.MembershipDomain;
import com.posadvance.platform.membership.api.dto.MemberAssignment;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class MerchantAssignmentQueryRepository {
    private final JdbcTemplate jdbc;

    private List<MemberAssignment> query(String predicate, Object... args) {
        return jdbc.query("""
                SELECT a.member_merchant_assignment_id, a.member_id, m.subject, a.membership_type, a.working_scope,
                       a.working_status, a.first_activated_at, a.ended_at, a.version
                FROM membership_schema.member_merchant_assignment a
                JOIN membership_schema.membership m ON m.membership_id = a.member_id
                WHERE m.status = 'ACTIVE' AND a.working_status = 'WORKING'
                  AND a.first_activated_at IS NOT NULL AND a.ended_at IS NULL
                """ + predicate, (row, index) -> new MemberAssignment(MembershipDomain.MERCHANT,
                row.getString(1), row.getString(2), row.getString(3), row.getString(4), row.getString(5),
                row.getString(6), row.getTimestamp(7).toInstant(),
                row.getTimestamp(8) == null ? null : row.getTimestamp(8).toInstant(), row.getLong(9)), args);
    }

    public List<MemberAssignment> findWorkingForMerchant(String merchantId) {
        return query(" AND a.merchant_id = ? ORDER BY a.member_merchant_assignment_id", merchantId);
    }

    public Optional<MemberAssignment> findWorking(String membershipId, String merchantId, boolean lock) {

        String predicate = " AND a.member_id = ? AND a.merchant_id = ?";

        if (lock) {
            predicate += " FOR UPDATE OF a";
        }

        List<MemberAssignment> matches = query(predicate, membershipId, merchantId);

        if (matches.size() != 1) {
            return Optional.empty();
        }
        
        return Optional.of(matches.getFirst());
    }
}
