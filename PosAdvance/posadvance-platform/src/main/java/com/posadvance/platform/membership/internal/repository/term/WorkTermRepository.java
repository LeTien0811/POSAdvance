package com.posadvance.platform.membership.internal.repository.term;

import com.posadvance.platform.membership.internal.entity.WorkTerm;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/** Writer phải khóa phân công trước khi xác định revision và thêm kỳ hạn. */
public interface WorkTermRepository extends JpaRepository<WorkTerm, String> {
    List<WorkTerm> findByAssignmentDomainAndAssignmentIdOrderByRevisionDesc(String domain, String assignmentId);
    Optional<WorkTerm> findFirstByAssignmentDomainAndAssignmentIdOrderByRevisionDesc(String domain, String assignmentId);
}
