package com.posadvance.platform.merchant.internal.repository;

import com.posadvance.platform.merchant.internal.entity.MerchantOutboxEvent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface MerchantOutboxEventsRepository extends JpaRepository<MerchantOutboxEvent, String> {
    java.util.Optional<MerchantOutboxEvent> findByEventId(String eventId);
    @org.springframework.data.jpa.repository.Query(value="SELECT * FROM merchants_schema.merchant_outbox_events WHERE status = :status AND event_type <> 'STAFF_INVITATION_EMAIL_REQUESTED' ORDER BY created_at ASC LIMIT 100", nativeQuery=true)
    List<MerchantOutboxEvent> findTop100ByStatusOrderByCreatedAtAsc(String status);
}
