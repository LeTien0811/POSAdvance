package com.posadvance.platform.policy.internal.persistence.repository;

import com.posadvance.platform.policy.api.enums.PolicyAssignmentStatus;
import com.posadvance.platform.policy.api.enums.PolicyTargetScope;
import com.posadvance.platform.policy.internal.persistence.entity.PolicyAssignment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Collection;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface PolicyAssignmentRepository extends JpaRepository<PolicyAssignment, UUID>, JpaSpecificationExecutor<PolicyAssignment> {

    @Query("SELECT a FROM PolicyAssignment a, PolicyDefinition d WHERE a.policyId = d.id " +
            "AND d.ruleTypeCode IN :codes AND a.merchantId = :merchant AND a.status = 'ENABLED' " +
            "AND a.revokedAt IS NULL AND (a.effectiveFrom IS NULL OR a.effectiveFrom <= :at) " +
            "AND (a.effectiveTo IS NULL OR a.effectiveTo > :at) " +
            "AND (a.targetScope = 'MERCHANT' OR (a.targetScope = 'STORE' AND a.targetStoreId = :store))")
    List<PolicyAssignment> findResolutionAssignments(@Param("merchant") UUID merchant, @Param("store") UUID store,
            @Param("at") Instant at, @Param("codes") Collection<String> codes);

    Optional<PolicyAssignment> findByIdAndMerchantId(UUID id, UUID merchantId);

    @Query("SELECT a.policyId FROM PolicyAssignment a WHERE a.id = :id AND a.merchantId = :merchantId")
    Optional<UUID> findPolicyIdForMerchant(@Param("id") UUID id, @Param("merchantId") UUID merchantId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT a FROM PolicyAssignment a WHERE a.id = :id AND a.merchantId = :merchantId")
    Optional<PolicyAssignment> findForUpdate(@Param("id") UUID id, @Param("merchantId") UUID merchantId);

    List<PolicyAssignment> findByPolicyIdAndMerchantIdAndRevokedAtIsNull(UUID policyId, UUID merchantId);

    List<PolicyAssignment> findByMerchantId(UUID merchantId);

    List<PolicyAssignment> findByMerchantIdAndStatus(UUID merchantId, PolicyAssignmentStatus status);

    List<PolicyAssignment> findByMerchantIdAndTargetStoreId(UUID merchantId, UUID targetStoreId);

    List<PolicyAssignment> findByMerchantIdAndTargetStoreIdAndStatus(UUID merchantId, UUID targetStoreId, PolicyAssignmentStatus status);

    List<PolicyAssignment> findByPolicyId(UUID policyId);

    List<PolicyAssignment> findByPolicyIdAndStatus(UUID policyId, PolicyAssignmentStatus status);

    List<PolicyAssignment> findByPinnedVersionId(UUID pinnedVersionId);

    @Query("SELECT a FROM PolicyAssignment a WHERE a.merchantId = :merchantId AND a.targetScope = 'MERCHANT' " +
           "AND a.status = 'ENABLED' AND a.revokedAt IS NULL " +
           "AND (a.effectiveFrom IS NULL OR a.effectiveFrom <= :at) " +
           "AND (a.effectiveTo IS NULL OR a.effectiveTo > :at)")
    List<PolicyAssignment> findActiveMerchantAssignments(@Param("merchantId") UUID merchantId, @Param("at") Instant at);

    @Query("SELECT a FROM PolicyAssignment a WHERE a.merchantId = :merchantId AND a.targetScope = 'STORE' " +
           "AND a.targetStoreId = :targetStoreId AND a.status = 'ENABLED' AND a.revokedAt IS NULL " +
           "AND (a.effectiveFrom IS NULL OR a.effectiveFrom <= :at) " +
           "AND (a.effectiveTo IS NULL OR a.effectiveTo > :at)")
    List<PolicyAssignment> findActiveStoreAssignments(@Param("merchantId") UUID merchantId,
                                                      @Param("targetStoreId") UUID targetStoreId,
                                                      @Param("at") Instant at);
}
