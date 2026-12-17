package com.posadvance.platform.membership.internal.repository;

import com.posadvance.platform.membership.internal.entity.MemberMerchantAssignment;
import com.posadvance.platform.membership.internal.entity.MemberStoreAssignments;
import com.posadvance.platform.membership.internal.entity.Membership;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MemberContextRepository extends JpaRepository<Membership, String> {
    @Query("""
            select distinct member from Membership member, MemberMerchantAssignment assignment
            where assignment.memberId = member.membershipId and assignment.merchantId = :merchantId
              and assignment.workingStatus = 'WORKING' and member.status = 'ACTIVE'
            """)
    List<Membership> findWorkingMerchantMembers(@Param("merchantId") String merchantId);

    @Query("""
            select distinct member from Membership member, MemberStoreAssignments assignment
            where assignment.membershipId = member.membershipId and assignment.storeId = :storeId
              and assignment.workingStatus = 'WORKING' and member.status = 'ACTIVE'
            """)
    List<Membership> findWorkingStoreMembers(@Param("storeId") String storeId);
    Optional<Membership> findBySubject(String subject);
    Optional<Membership> findByEmailIgnoreCase(String email);

    @Query("""
            select count(a) > 0 from MemberMerchantAssignment a
            where a.memberId = :memberId and a.memberMerchantAssignmentId = :assignmentId
            """)
    boolean ownsMerchantAssignment(@Param("memberId") String memberId, @Param("assignmentId") String assignmentId);

    @Query("""
            select count(a) > 0 from MemberStoreAssignments a
            where a.membershipId = :memberId and a.assignmentId = :assignmentId
            """)
    boolean ownsStoreAssignment(@Param("memberId") String memberId, @Param("assignmentId") String assignmentId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select member from Membership member where member.membershipId = :id and member.subject = :subject")
    Optional<Membership> lockMember(@Param("id") String membershipId, @Param("subject") String subject);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select assignment from MemberMerchantAssignment assignment
            where assignment.memberMerchantAssignmentId = :id
              and assignment.memberId = :membershipId and assignment.merchantId = :merchantId
            """)
    Optional<MemberMerchantAssignment> lockMerchantAssignment(@Param("id") String assignmentId,
            @Param("membershipId") String membershipId, @Param("merchantId") String merchantId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select assignment from MemberStoreAssignments assignment
            where assignment.assignmentId = :id
              and assignment.membershipId = :membershipId and assignment.storeId = :storeId
            """)
    Optional<MemberStoreAssignments> lockStoreAssignment(@Param("id") String assignmentId,
            @Param("membershipId") String membershipId, @Param("storeId") String storeId);

    @Query(value = """
            select assignment from MemberMerchantAssignment assignment
            where assignment.memberId = :memberId
            order by assignment.createdAt desc, assignment.memberMerchantAssignmentId desc
            """, countQuery = """
            select count(assignment) from MemberMerchantAssignment assignment where assignment.memberId = :memberId
            """)
    Page<MemberMerchantAssignment> findMerchantWorkHistory(@Param("memberId") String memberId, Pageable pageable);

    @Query(value = """
            select assignment from MemberStoreAssignments assignment
            where assignment.membershipId = :memberId
            order by assignment.assignedAt desc, assignment.assignmentId desc
            """, countQuery = """
            select count(assignment) from MemberStoreAssignments assignment where assignment.membershipId = :memberId
            """)
    Page<MemberStoreAssignments> findStoreWorkHistory(@Param("memberId") String memberId, Pageable pageable);

    @Query("select assignment from MemberMerchantAssignment assignment where assignment.memberId = :membershipId")
    List<MemberMerchantAssignment> findMerchantAssignments(@Param("membershipId") String membershipId);

    @Query("select assignment from MemberStoreAssignments assignment where assignment.membershipId = :membershipId")
    List<MemberStoreAssignments> findStoreAssignments(@Param("membershipId") String membershipId);

    @Query("select count(a) from MemberMerchantAssignment a where a.memberId = :id and a.workingStatus = 'WORKING'")
    long countWorkingMerchantAssignments(@Param("id") String membershipId);

    @Query("""
            select count(a) from MemberMerchantAssignment a
            where a.memberId = :id and a.workingStatus = 'WORKING'
              and a.workingScope = 'STORE' and a.merchantId = :merchantId
            """)
    long countWorkingStoreScopeParents(@Param("id") String membershipId, @Param("merchantId") String merchantId);

    @Query("select count(a) from MemberStoreAssignments a where a.membershipId = :id and a.workingStatus = 'WORKING'")
    long countWorkingStoreAssignments(@Param("id") String membershipId);

    @Query("select count(a) from GroupMemberAssignment a where a.memberId = :id and a.workingStatus = 'WORKING'")
    long countWorkingGroupAssignments(@Param("id") String membershipId);

    @Query("select count(a) from MemberMerchantAssignment a where a.memberId = :id and a.workingStatus in ('PENDING', 'WORKING')")
    long countCurrentMerchantAssignments(@Param("id") String membershipId);

    @Query("select count(a) from MemberStoreAssignments a where a.membershipId = :id and a.workingStatus in ('PENDING', 'WORKING')")
    long countCurrentStoreAssignments(@Param("id") String membershipId);

    @Query("select count(a) from GroupMemberAssignment a where a.memberId = :id and a.workingStatus in ('PENDING', 'WORKING')")
    long countCurrentGroupAssignments(@Param("id") String membershipId);
    @Query(value = """
            select exists (
                select 1 from membership_schema.member_merchant_assignment a
                where a.member_id = :memberId and a.working_status in ('PENDING', 'WORKING')
                and not exists (select 1 from membership_schema.member_working_context w
                    where w.member_id = a.member_id
                      and ((w.working_scope = 'MERCHANT' and w.working_id = a.member_merchant_assignment_id)
                       or (w.working_scope = 'STORE' and w.legacy_merchant_assignment_id = a.member_merchant_assignment_id)))
                union all
                select 1 from membership_schema.store_membership_assignment a
                where a.membership_id = :memberId and a.working_status in ('PENDING', 'WORKING')
                and not exists (select 1 from membership_schema.member_working_context w
                    where w.member_id = a.membership_id and w.working_scope = 'STORE' and w.working_id = a.assignment_id)
                union all
                select 1 from membership_schema.group_member_assignment a
                where a.member_id = :memberId and a.working_status in ('PENDING', 'WORKING')
                union all
                select 1 from membership_schema.membership_roles_assignment a
                where a.membership_id = :memberId and a.status = 'ACTIVE' and a.revoked_at is null
                and not exists (select 1 from membership_schema.member_working_context w
                    where w.member_id = a.membership_id
                      and ((w.working_scope = a.work_assignment_domain and w.working_id = a.work_assignment_id)
                        or (w.working_scope = 'STORE' and a.work_assignment_domain = 'MERCHANT'
                            and w.legacy_merchant_assignment_id = a.work_assignment_id)))
            )
            """, nativeQuery = true)
    boolean hasUnreconciledLegacyWork(@Param("memberId") String memberId);
}
