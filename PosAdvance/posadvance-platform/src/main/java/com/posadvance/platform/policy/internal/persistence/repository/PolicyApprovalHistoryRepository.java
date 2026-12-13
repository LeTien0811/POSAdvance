package com.posadvance.platform.policy.internal.persistence.repository;

import com.posadvance.platform.policy.internal.persistence.entity.PolicyApprovalHistory;

import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface PolicyApprovalHistoryRepository extends org.springframework.data.repository.Repository<PolicyApprovalHistory, UUID> {

    PolicyApprovalHistory save(PolicyApprovalHistory value);

    org.springframework.data.domain.Page<PolicyApprovalHistory> findByVersionId(UUID versionId, org.springframework.data.domain.Pageable pageable);


    List<PolicyApprovalHistory> findByVersionIdOrderByDecidedAtAsc(UUID versionId);

    List<PolicyApprovalHistory> findByVersionIdOrderByDecidedAtDesc(UUID versionId);

    List<PolicyApprovalHistory> findByActorIdOrderByDecidedAtDesc(UUID actorId);
}
