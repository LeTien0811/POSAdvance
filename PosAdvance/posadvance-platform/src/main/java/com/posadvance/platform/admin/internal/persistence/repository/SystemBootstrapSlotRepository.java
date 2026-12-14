package com.posadvance.platform.admin.internal.persistence.repository;

import com.posadvance.platform.admin.internal.persistence.entity.SystemBootstrapSlotEntity;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SystemBootstrapSlotRepository extends JpaRepository<SystemBootstrapSlotEntity, String> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM SystemBootstrapSlotEntity s WHERE s.slotCode = :slotCode")
    Optional<SystemBootstrapSlotEntity> lockBySlotCode(@Param("slotCode") String slotCode);

    boolean existsByClaimedSubject(String claimedSubject);
}
