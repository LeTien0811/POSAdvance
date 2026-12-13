package com.posadvance.platform.membership.internal.repository;

import com.posadvance.platform.membership.internal.entity.NativeIdentityState;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface NativeIdentityStateRepository extends JpaRepository<NativeIdentityState, String> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select state from NativeIdentityState state where state.keycloakUserId = :subject")
    Optional<NativeIdentityState> lock(@Param("subject") String subject);

    @Query("""
            select state from NativeIdentityState state where state.revision > 0
              and ((state.phase = 'IDLE' and (state.synchronizedRevision < state.revision or state.updatedAt < :staleBefore))
                   or (state.phase = 'CLAIMED' and state.leaseUntil < :now))
            order by state.updatedAt, state.keycloakUserId
            """)
    List<NativeIdentityState> due(@Param("staleBefore") Instant staleBefore, @Param("now") Instant now, Pageable page);
}
