package com.posadvance.platform.notification.internal;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.domain.Pageable;
import jakarta.persistence.LockModeType;
import java.util.*;
interface NotificationDeliveryRepository extends JpaRepository<NotificationDelivery,String> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select d from NotificationDelivery d where d.sourceKind = :kind and d.sourceId = :sourceId and d.sourceRevision = :revision order by d.deliveryId")
    List<NotificationDelivery> lockForSource(@org.springframework.data.repository.query.Param("kind") com.posadvance.platform.notification.api.NotificationApi.SourceKind kind,
            @org.springframework.data.repository.query.Param("sourceId") String sourceId,
            @org.springframework.data.repository.query.Param("revision") String revision);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select d from NotificationDelivery d where d.sourceKind = :kind and d.sourceId = :id order by d.deliveryId")
    List<NotificationDelivery> lockSourceDeliveries(
            @org.springframework.data.repository.query.Param("kind") com.posadvance.platform.notification.api.NotificationApi.SourceKind kind,
            @org.springframework.data.repository.query.Param("id") String id);
    Optional<NotificationDelivery> findFirstBySourceKindAndSourceIdOrderByCreatedAtDesc(
            com.posadvance.platform.notification.api.NotificationApi.SourceKind kind, String sourceId);
    Optional<NotificationDelivery> findByCommandKey(String key);
    @Lock(LockModeType.PESSIMISTIC_WRITE) @Query("select d from NotificationDelivery d where d.deliveryId=:id") Optional<NotificationDelivery> lock(String id);
    @Query("select d from NotificationDelivery d where ((d.status in ('READY','BLOCKED_CONFIGURATION') and d.nextAttempt<=:now) or (d.status='SENDING' and (d.leaseUntil is null or d.leaseUntil<=:now))) order by d.createdAt,d.deliveryId")
    List<NotificationDelivery> findDue(@org.springframework.data.repository.query.Param("now") java.time.Instant now,Pageable page);
    List<NotificationDelivery> findByStatusInOrderByCreatedAtAsc(Collection<String> states,Pageable page);
    @Query("select d from NotificationDelivery d where d.status='SENT' and d.errorCode='RECALL_PENDING' and d.nextAttempt<=:now order by d.createdAt,d.deliveryId")
    List<NotificationDelivery> findRecallDue(@org.springframework.data.repository.query.Param("now") java.time.Instant now,Pageable page);
}
