package com.posadvance.platform.policy.internal.persistence.repository;

import com.posadvance.platform.policy.internal.persistence.entity.PolicyVersionParameterEntity;
import org.springframework.data.repository.Repository;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;

public interface PolicyVersionParameterRepository extends Repository<PolicyVersionParameterEntity, UUID> {
    PolicyVersionParameterEntity save(PolicyVersionParameterEntity p);

    <S extends PolicyVersionParameterEntity> List<S> saveAll(Iterable<S> rows);

    List<PolicyVersionParameterEntity> findByVersionIdOrderByParameterKeyAsc(UUID versionId);

    Optional<PolicyVersionParameterEntity> findByVersionIdAndParameterKey(UUID versionId, String parameterKey);

    @Query("select p from PolicyVersionParameterEntity p where p.versionId in :ids order by p.versionId, p.parameterKey")
    List<PolicyVersionParameterEntity> findByVersionIds(@Param("ids") Collection<UUID> ids);

    @Transactional
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = "delete from policy_schema.policy_version_parameter p using policy_schema.policy_version v " +
            "where p.version_id=v.version_id and p.version_id=:id and v.status='DRAFT'", nativeQuery = true)
    int deleteOnlyDraftParameters(@Param("id") UUID versionId);

    void delete(PolicyVersionParameterEntity entity);

    void deleteAll(Iterable<? extends PolicyVersionParameterEntity> entities);
}
