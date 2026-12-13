package com.posadvance.platform.document.internal.entity;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import java.time.Instant;
import com.posadvance.platform.document.internal.enums.RelationType;

@Entity
@Table(name = "document_relation", schema = "document_schema")
@Getter
@Builder
@AllArgsConstructor(access = AccessLevel.PRIVATE)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class DocumentRelation {
    @Id
    @Column(name = "relation_id", nullable = false, updatable = false)
    private String relationId;

    @Column(name = "document_id", nullable = false, updatable = false)
    private String documentId;

    @Column(name = "related_document_id", nullable = false, updatable = false)
    private String relatedDocumentId;

    @Enumerated(EnumType.STRING)
    @Column(name = "relation_type", nullable = false, updatable = false)
    private RelationType relationType;

    @Column(name = "source_operation_id", updatable = false)
    private String sourceOperationId;

    @Column(name = "created_by", updatable = false)
    private String createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;
}
