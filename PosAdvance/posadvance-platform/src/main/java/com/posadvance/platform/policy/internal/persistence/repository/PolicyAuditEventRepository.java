package com.posadvance.platform.policy.internal.persistence.repository;

import com.posadvance.platform.policy.internal.persistence.entity.PolicyAuditEvent;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface PolicyAuditEventRepository extends org.springframework.data.repository.Repository<PolicyAuditEvent, UUID> {

    PolicyAuditEvent save(PolicyAuditEvent value);

    void flush();


    List<PolicyAuditEvent> findByPolicyIdOrderByOccurredAtDesc(UUID policyId);

    Page<PolicyAuditEvent> findByPolicyIdOrderByOccurredAtDesc(UUID policyId, Pageable pageable);

    List<PolicyAuditEvent> findByVersionIdOrderByOccurredAtDesc(UUID versionId);

    Page<PolicyAuditEvent> findByVersionIdOrderByOccurredAtDesc(UUID versionId, Pageable pageable);

    List<PolicyAuditEvent> findByAssignmentIdOrderByOccurredAtDesc(UUID assignmentId);

    Page<PolicyAuditEvent> findByPolicyIdAndEventTypeOrderByOccurredAtDesc(UUID policyId, String eventType,
            Pageable pageable);
}
