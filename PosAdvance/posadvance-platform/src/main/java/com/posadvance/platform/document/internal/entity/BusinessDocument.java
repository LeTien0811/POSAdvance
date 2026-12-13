package com.posadvance.platform.document.internal.entity;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import java.time.Instant;
import java.time.LocalDate;
import com.fasterxml.jackson.databind.JsonNode;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import com.posadvance.platform.document.internal.enums.DocumentStatus;

@Entity
@Table(name = "business_document", schema = "document_schema")
@Getter
@Builder
@AllArgsConstructor(access = AccessLevel.PRIVATE)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class BusinessDocument {
    @Id
    @Column(name = "document_id", nullable = false, updatable = false)
    private String documentId;

    @Column(name = "merchant_id", nullable = false, updatable = false)
    private String merchantId;

    @Column(name = "store_id", updatable = false)
    private String storeId;

    @Column(name = "source_module", nullable = false, updatable = false)
    private String sourceModule;

    @Column(name = "source_type", nullable = false, updatable = false)
    private String sourceType;

    @Column(name = "source_id", nullable = false, updatable = false)
    private String sourceId;

    @Column(name = "source_revision", nullable = false)
    private String sourceRevision;

    @Column(name = "source_operation_id", updatable = false)
    private String sourceOperationId;

    @Column(name = "document_type", nullable = false, updatable = false)
    private String documentType;

    @Column(name = "purpose", nullable = false, updatable = false)
    private String purpose;

    @Column(name = "template_version_id", nullable = false)
    private String templateVersionId;

    @Column(name = "document_number")
    private String documentNumber;

    @Column(name = "numbering_scope_key")
    private String numberingScopeKey;

    @Column(name = "document_date", nullable = false, updatable = false)
    private LocalDate documentDate;

    @Column(name = "accounting_date", updatable = false)
    private LocalDate accountingDate;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "data_snapshot", nullable = false, columnDefinition = "jsonb")
    private JsonNode dataSnapshot;

    @Column(name = "snapshot_hash", nullable = false, length = 64)
    private String snapshotHash;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private DocumentStatus status;

    @Column(name = "created_by", updatable = false)
    private String createdBy;

    @Column(name = "approved_by")
    private String approvedBy;

    @Column(name = "approval_receipt_id")
    private String approvalReceiptId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "confirmed_at")
    private Instant confirmedAt;

    @Column(name = "issued_at")
    private Instant issuedAt;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;
}
