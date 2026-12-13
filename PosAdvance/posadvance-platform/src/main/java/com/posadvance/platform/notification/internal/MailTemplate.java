package com.posadvance.platform.notification.internal;
import jakarta.persistence.*;
import lombok.*;
import com.posadvance.platform.notification.api.MailContracts.TemplateKey;
@Entity @Table(name="mail_templates",schema="notification_schema") @Getter @Setter @NoArgsConstructor
class MailTemplate {
    @Id private String templateId;
    @Column(nullable=false,updatable=false) private String merchantId;
    @Column(updatable=false) private String storeId;
    @Enumerated(EnumType.STRING) @Column(nullable=false,updatable=false) private TemplateKey templateKey;
    @Column(nullable=false,updatable=false) private String locale;
    @Column(nullable=false,updatable=false) private String cloneKey;
    @Column(nullable=false,updatable=false) private String cloneSourceVersionId;
    private String activeVersionId;
    @Column(nullable=false) private long nextSequence;
    @Column(nullable=false) private boolean retired;
    @Version private Long version;
}
