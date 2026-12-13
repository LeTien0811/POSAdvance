package com.posadvance.platform.policy.internal.persistence.repository;

import com.posadvance.platform.policy.api.enums.PolicyLifecycleStatus;
import com.posadvance.platform.policy.internal.persistence.entity.PolicyVersion;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Collection;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface PolicyVersionRepository extends JpaRepository<PolicyVersion, UUID> {

    List<PolicyVersion> findByPolicyIdInAndStatus(Collection<UUID> policyIds, PolicyLifecycleStatus status);

    List<PolicyVersion> findByPolicyIdOrderByVersionNoAsc(UUID policyId);

    List<PolicyVersion> findByPolicyIdOrderByVersionNoDesc(UUID policyId);

    Optional<PolicyVersion> findByPolicyIdAndVersionNo(UUID policyId, int versionNo);

    Optional<PolicyVersion> findTopByPolicyIdOrderByVersionNoDesc(UUID policyId);

    List<PolicyVersion> findByPolicyIdAndStatus(UUID policyId, PolicyLifecycleStatus status);

    List<PolicyVersion> findByBasedOnSourceVersionId(UUID basedOnSourceVersionId);

    @Query("SELECT v FROM PolicyVersion v WHERE v.policyId = :policyId AND v.status = 'PUBLISHED' " +
           "AND (v.effectiveFrom IS NULL OR v.effectiveFrom <= :at) " +
           "AND (v.effectiveTo IS NULL OR v.effectiveTo > :at) " +
           "ORDER BY v.versionNo DESC")
    List<PolicyVersion> findPublishedCandidates(@Param("policyId") UUID policyId, @Param("at") Instant at);
}
