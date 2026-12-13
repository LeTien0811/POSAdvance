package com.posadvance.platform.accounting.internal.repository;

import com.posadvance.platform.accounting.internal.entity.AccountingQuarantineEvent;
import com.posadvance.platform.accounting.internal.enums.RedriveStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface AccountingQuarantineEventRepository extends JpaRepository<AccountingQuarantineEvent, UUID> {

    Optional<AccountingQuarantineEvent> findByQuarantineKey(String quarantineKey);

    boolean existsByQuarantineKey(String quarantineKey);

    List<AccountingQuarantineEvent> findByRedriveStatus(RedriveStatus redriveStatus);

    long countByRedriveStatus(RedriveStatus redriveStatus);
}

