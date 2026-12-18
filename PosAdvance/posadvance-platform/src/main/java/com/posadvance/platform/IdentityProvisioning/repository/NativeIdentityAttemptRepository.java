package com.posadvance.platform.IdentityProvisioning.repository;

import org.springframework.data.jpa.repository.*;

import com.posadvance.platform.IdentityProvisioning.entity.NativeIdentityAttempt;

import org.springframework.data.domain.Pageable;
import jakarta.persistence.LockModeType;
import java.util.*;

public interface NativeIdentityAttemptRepository extends JpaRepository<NativeIdentityAttempt, String> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from NativeIdentityAttempt a where a.operationId=:id")
    Optional<NativeIdentityAttempt> lock(String id);

    List<NativeIdentityAttempt> findByPhaseInOrderByUpdatedAtAsc(Collection<String> phases, Pageable page);
}
