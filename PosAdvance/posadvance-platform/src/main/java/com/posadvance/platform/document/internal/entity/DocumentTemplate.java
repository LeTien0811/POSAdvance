package com.posadvance.platform.document.internal.entity;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import java.time.Instant;
import lombok.Setter;
import com.posadvance.platform.document.internal.enums.OwnerScope;
import com.posadvance.platform.document.internal.enums.TemplateStatus;

@Entity
@Table(name = "document_template", schema = "document_schema")
@Getter
@Builder
@AllArgsConstructor(access = AccessLevel.PRIVATE)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class DocumentTemplate {
    @Id
    @Column(name = "template_id", nullable = false, updatable = false)
    private String templateId;

    @Column(name = "code", nullable = false, updatable = false)
    private String code;

    @Column(name = "name", nullable = false)
    @Setter
    private String name;

    @Column(name = "document_type", nullable = false, updatable = false)
    private String documentType;

    @Enumerated(EnumType.STRING)
    @Column(name = "owner_scope", nullable = false, updatable = false)
    private OwnerScope ownerScope;

    @Column(name = "owner_id", updatable = false)
    private String ownerId;

    @Column(name = "accounting_regime")
    @Setter
    private String accountingRegime;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    @Setter
    private TemplateStatus status;

    @Column(name = "created_by", updatable = false)
    private String createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at")
    @Setter
    private Instant updatedAt;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;
}
