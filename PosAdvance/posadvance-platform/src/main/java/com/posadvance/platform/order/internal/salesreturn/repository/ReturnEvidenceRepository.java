package com.posadvance.platform.order.internal.salesreturn.repository;

import com.posadvance.platform.order.internal.salesreturn.entity.ReturnEvidence;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface ReturnEvidenceRepository extends JpaRepository<ReturnEvidence, UUID> {

    List<ReturnEvidence> findByReturnCaseId(UUID returnCaseId);
}
