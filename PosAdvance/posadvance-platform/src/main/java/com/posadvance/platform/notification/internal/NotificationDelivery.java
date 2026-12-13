package com.posadvance.platform.notification.internal;
import com.posadvance.platform.notification.api.NotificationApi.*;
import com.posadvance.platform.notification.api.MailContracts.*;
import jakarta.persistence.*;
import lombok.*;
import java.time.Instant;
@Entity @Table(name="notification_delivery",schema="notification_schema") @Getter @Setter @NoArgsConstructor
class NotificationDelivery {
    @Id private String deliveryId;
    @Column(nullable=false,unique=true,updatable=false) private String commandKey;
    @Enumerated(EnumType.STRING) @Column(nullable=false,updatable=false) private SourceKind sourceKind;
    @Column(nullable=false,updatable=false) private String sourceId;
    @Column(nullable=false,updatable=false) private String sourceRevision;
    @Enumerated(EnumType.STRING) @Column(nullable=false,updatable=false) private RecipientKind recipientKind;
    @Column(nullable=false,updatable=false) private String recipientId;
    @Enumerated(EnumType.STRING) @Column(nullable=false,updatable=false) private TemplateKey templateKey;
    @Column(updatable=false) private String merchantId;
    @Column(updatable=false) private String groupId;
    @Column(updatable=false) private String storeId;
    @Column(nullable=false,updatable=false) private String templateVersionId;
    @Column(nullable=false,updatable=false) private String layout;
    @Column(nullable=false,updatable=false) private long layoutVersion;
    private String status;private String leaseToken;private Instant leaseUntil;private Instant nextAttempt;private String errorCode;
    private int attempts;private Instant createdAt;private Instant sentAt;
    private Instant withdrawnAt;
    @Version private Long version;
}
