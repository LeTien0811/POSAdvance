package com.posadvance.platform.workflow.internal.persistence;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.domain.Pageable;
import jakarta.persistence.LockModeType;
import java.util.*;
public interface WorkflowDispatchRepository extends JpaRepository<WorkflowDispatch,String> {
    @Lock(LockModeType.PESSIMISTIC_WRITE) @Query("select d from WorkflowDispatch d where d.deliveryId=:id") Optional<WorkflowDispatch> lockById(String id);
    List<WorkflowDispatch> findByStatusInOrderByCreatedAtAsc(Collection<String> states,Pageable page);
    Optional<WorkflowDispatch> findByRequestIdAndKind(String requestId,String kind);
}
