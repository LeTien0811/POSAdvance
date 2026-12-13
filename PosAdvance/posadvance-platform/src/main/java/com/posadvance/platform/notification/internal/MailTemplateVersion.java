package com.posadvance.platform.notification.internal;
import jakarta.persistence.*;
import lombok.*;
import java.time.Instant;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import com.posadvance.platform.notification.api.MailContracts.Editor;
@Entity @Table(name="mail_template_versions",schema="notification_schema") @Getter @Setter @NoArgsConstructor
class MailTemplateVersion {
    @Id private String versionId;
    @Column(nullable=false,updatable=false) private String templateId;
    @Column(nullable=false,updatable=false) private long sequence;
    @JdbcTypeCode(SqlTypes.JSON) @Column(nullable=false,updatable=false,columnDefinition="jsonb") private Editor config;
    @Column(nullable=false) private String status;
    @Column(nullable=false,updatable=false) private String createdBy;
    @Column(nullable=false,updatable=false) private Instant createdAt;
}
