package com.posadvance.platform.notification.internal;
import jakarta.persistence.*;
import lombok.*;
import java.time.Instant;
@Entity @Table(name="notification_delivery_audit",schema="notification_schema") @Getter @Setter @NoArgsConstructor @org.hibernate.annotations.Immutable
class NotificationDeliveryAudit {
    @Id private String auditId;@Column(nullable=false,updatable=false) private String deliveryId;
    @Column(nullable=false,updatable=false) private String action;@Column(nullable=false,updatable=false) private String actor;
    @Column(updatable=false) private String evidenceReference;@Column(nullable=false,updatable=false) private Instant occurredAt;
}
