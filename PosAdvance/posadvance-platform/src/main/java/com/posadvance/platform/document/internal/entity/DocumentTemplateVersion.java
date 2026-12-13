package com.posadvance.platform.document.internal.entity;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import java.time.Instant;
import java.time.LocalDate;
import lombok.Setter;
import com.fasterxml.jackson.databind.JsonNode;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import com.posadvance.platform.document.internal.enums.TemplateApprovalStatus;

@Entity
@Table(name = "document_template_version", schema = "document_schema")
@Getter
@Builder
@AllArgsConstructor(access = AccessLevel.PRIVATE)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class DocumentTemplateVersion {
    @Id
    @Column(name = "version_id", nullable = false, updatable = false)
    private String versionId;

    @Column(name = "template_id", nullable = false, updatable = false)
    private String templateId;

    @Column(name = "version_number", nullable = false, updatable = false)
    private Integer versionNumber;

    @Column(name = "file_id", nullable = false, updatable = false)
    private String fileId;

    @Column(name = "sha256", nullable = false, updatable = false, length = 64)
    private String sha256;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "schema", nullable = false, columnDefinition = "jsonb")
    @Setter
    private JsonNode schema;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "mapping", nullable = false, columnDefinition = "jsonb")
    @Setter
    private JsonNode mapping;

    @Column(name = "legal_reference", updatable = false, columnDefinition = "text")
    private String legalReference;

    @Column(name = "effective_from", updatable = false)
    private LocalDate effectiveFrom;

    @Column(name = "effective_to", updatable = false)
    private LocalDate effectiveTo;

    @Enumerated(EnumType.STRING)
    @Column(name = "approval_status", nullable = false)
    @Setter
    private TemplateApprovalStatus approvalStatus;

    @Column(name = "approval_receipt_id", updatable = false)
    private String approvalReceiptId;

    @Column(name = "created_by", updatable = false)
    private String createdBy;

    @Column(name = "approved_by", updatable = false)
    private String approvedBy;

    @Column(name = "approved_at", updatable = false)
    private Instant approvedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;
}
