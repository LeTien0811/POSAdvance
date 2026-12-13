package com.posadvance.platform.policy.internal.persistence.repository;

import com.posadvance.platform.policy.api.enums.PolicyOwnerScope;
import com.posadvance.platform.policy.internal.persistence.entity.PolicyDefinition;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Collection;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface PolicyDefinitionRepository extends JpaRepository<PolicyDefinition, UUID> {

    @Query("SELECT d FROM PolicyDefinition d WHERE d.ruleTypeCode IN :codes AND " +
            "((d.ownerScope = 'SYSTEM' AND d.ownerId IS NULL) OR (d.ownerScope = 'MERCHANT' AND d.ownerId = :merchant))")
    List<PolicyDefinition> findResolutionDefinitions(@Param("codes") Collection<String> codes,
                                                     @Param("merchant") UUID merchant);

    Optional<PolicyDefinition> findByPolicyCodeAndOwnerScope(String policyCode, PolicyOwnerScope ownerScope);

    PolicyDefinition save(PolicyDefinition save);

    Optional<PolicyDefinition> findByPolicyCodeAndOwnerScopeAndOwnerId(String policyCode, PolicyOwnerScope ownerScope,
            UUID ownerId);

    List<PolicyDefinition> findByOwnerScope(PolicyOwnerScope ownerScope);

    List<PolicyDefinition> findByOwnerScopeAndOwnerId(PolicyOwnerScope ownerScope, UUID ownerId);

    List<PolicyDefinition> findBySourcePolicyId(UUID sourcePolicyId);

    List<PolicyDefinition> findByPolicyCode(String policyCode);

    boolean existsByPolicyCodeAndOwnerScopeAndOwnerId(String policyCode, PolicyOwnerScope ownerScope, UUID ownerId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT d FROM PolicyDefinition d WHERE d.id = :id")
    Optional<PolicyDefinition> findByIdWithLock(@Param("id") UUID id);
}
