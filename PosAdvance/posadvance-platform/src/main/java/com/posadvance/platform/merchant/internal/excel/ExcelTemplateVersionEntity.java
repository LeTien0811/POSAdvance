package com.posadvance.platform.merchant.internal.excel;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import java.time.Instant;
import java.util.List;

/** Ánh xạ bằng chứng Excel bất biến vào schema V5.19. */
@Entity
@Table(name = "excel_template_versions", schema = "merchants_schema")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class ExcelTemplateVersionEntity {
    @Id
    @Column(name = "id")
    private java.util.UUID id;

    @Column(name = "family_id", nullable = false)
    private java.util.UUID familyId;

    @Column(nullable = false)
    private int revision;

    @Column(name = "merchant_id", nullable = false, updatable = false)
    private String merchantId;

    @Column(nullable = false, length = 32)
    private String kind;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "store_ids", nullable = false, columnDefinition = "jsonb")
    private List<String> storeIds;

    @Column(name = "valid_from", nullable = false)
    private Instant validFrom;

    @Column(name = "valid_to")
    private Instant validTo;

    @Column(nullable = false)
    private String filename;

    @Column(nullable = false, length = 64)
    private String checksum;

    @Column(name = "created_by", nullable = false)
    private String createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @JdbcTypeCode(SqlTypes.VARBINARY)
    @Column(name = "content", nullable = false, updatable = false, columnDefinition = "bytea")
    private byte[] bytes;
}
