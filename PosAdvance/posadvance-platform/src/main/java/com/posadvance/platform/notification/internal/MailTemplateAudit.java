package com.posadvance.platform.notification.internal;
import jakarta.persistence.*;
import lombok.*;
import java.time.Instant;
@Entity @Table(name="mail_template_audit",schema="notification_schema") @Getter @Setter @NoArgsConstructor @org.hibernate.annotations.Immutable
class MailTemplateAudit {
    @Id private String auditId;
    @Column(nullable=false,updatable=false) private String merchantId;
    @Column(nullable=false,updatable=false) private String templateId;
    @Column(updatable=false) private String versionId;
    @Column(nullable=false,updatable=false) private String action;
    @Column(nullable=false,updatable=false) private String actorUserId;
    @Column(nullable=false,updatable=false) private String actorMembershipId;
    @Column(nullable=false,updatable=false) private Instant occurredAt;
}
