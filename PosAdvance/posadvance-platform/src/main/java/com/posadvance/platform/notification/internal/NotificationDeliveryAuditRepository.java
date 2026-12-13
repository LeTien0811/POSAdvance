package com.posadvance.platform.notification.internal;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
interface NotificationDeliveryAuditRepository extends JpaRepository<NotificationDeliveryAudit,String> {List<NotificationDeliveryAudit> findByDeliveryIdOrderByOccurredAtAsc(String id);}
