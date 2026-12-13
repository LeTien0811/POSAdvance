package com.posadvance.platform.membership.internal.repository.group;

import com.posadvance.platform.membership.internal.entity.GroupMemberAssignment;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface GroupMemberAssignmentRepository extends JpaRepository<GroupMemberAssignment, String> {
    List<GroupMemberAssignment> findByMemberIdAndWorkingStatus(String memberId, String workingStatus);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from GroupMemberAssignment a where a.assignmentId = :id and a.memberId = :memberId")
    Optional<GroupMemberAssignment> lockForMember(@Param("id") String assignmentId, @Param("memberId") String memberId);
}
