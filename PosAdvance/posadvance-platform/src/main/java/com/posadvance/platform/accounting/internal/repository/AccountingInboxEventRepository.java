package com.posadvance.platform.accounting.internal.repository;

import com.posadvance.platform.accounting.internal.entity.AccountingInboxEvent;
import com.posadvance.platform.accounting.internal.enums.InboxEventStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AccountingInboxEventRepository extends JpaRepository<AccountingInboxEvent, UUID> {

    Optional<AccountingInboxEvent> findByEventId(String eventId);

    boolean existsByEventId(String eventId);

    List<AccountingInboxEvent> findByMerchantIdAndStatus(String merchantId, InboxEventStatus status);

    List<AccountingInboxEvent> findByStatusAndLeaseUntilBefore(InboxEventStatus status, OffsetDateTime cutoff);

    long countByStatus(InboxEventStatus status);

    long countByMerchantIdAndStatus(String merchantId, InboxEventStatus status);
}
