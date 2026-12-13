package com.posadvance.platform.membership.internal.repository.role;

import com.posadvance.platform.membership.internal.entity.MembershipRolesAssignment;
import jakarta.persistence.LockModeType;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Caller phải xác thực Membership và phạm vi làm việc trước khi sử dụng kết quả. */
public interface MemberRoleRepository extends JpaRepository<MembershipRolesAssignment, String> {
    List<MembershipRolesAssignment> findByMemberIdAndWorkAssignmentIdAndWorkAssignmentDomainOrderByAssignedAtDesc(
            String memberId, String assignmentId, String workAssignmentDomain);
    boolean existsByMemberIdAndStatusAndRevokedAtIsNull(String memberId, String status);
    @Query("""
            select link from MembershipRolesAssignment link
            where link.roleId = :roleId and link.status = 'ACTIVE' and link.revokedAt is null
            order by link.memberId, link.membershipRoleId
            """)
    List<MembershipRolesAssignment> findActiveByRole(@Param("roleId") String roleId);
    @Query("""
            select link from MembershipRolesAssignment link
            where link.memberId = :membershipId
              and link.workAssignmentId = :assignmentId
              and link.workAssignmentDomain = :domain
              and link.status = 'ACTIVE' and link.revokedAt is null
            """)
    List<MembershipRolesAssignment> findActiveForWorkAssignment(@Param("membershipId") String membershipId,
            @Param("assignmentId") String assignmentId, @Param("domain") String domain);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select link from MembershipRolesAssignment link
            where link.memberId = :membershipId
              and link.workAssignmentId = :assignmentId
              and link.workAssignmentDomain = :domain
            order by link.assignmentRevision asc, link.membershipRoleId asc
            """)
    List<MembershipRolesAssignment> lockForWorkAssignment(@Param("membershipId") String membershipId,
            @Param("assignmentId") String assignmentId, @Param("domain") String domain);

}
