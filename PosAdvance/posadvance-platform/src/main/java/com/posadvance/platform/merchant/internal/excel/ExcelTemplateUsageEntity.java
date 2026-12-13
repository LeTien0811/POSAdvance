package com.posadvance.platform.merchant.internal.excel;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import java.time.Instant;

/** Ánh xạ bằng chứng Excel bất biến vào schema V5.19. */
@Entity
@Table(name = "excel_template_usage", schema = "merchants_schema")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class ExcelTemplateUsageEntity {
    @Id
    @Column(name = "id")
    private java.util.UUID id;

    @Column(name = "version_id", nullable = false)
    private java.util.UUID versionId;

    @Column(name = "merchant_id", nullable = false, updatable = false)
    private String merchantId;

    @Column(name = "store_id", nullable = false)
    private String storeId;

    @Column(name = "business_ref", nullable = false)
    private String businessRef;

    @Column(name = "data_hash", nullable = false)
    private String dataHash;

    @Column(name = "actor_id", nullable = false)
    private String actorId;

    @Column(name = "used_at", nullable = false)
    private Instant at;

    @Column(nullable = false, length = 64)
    private String checksum;

    @JdbcTypeCode(SqlTypes.VARBINARY)
    @Column(name = "content", nullable = false, updatable = false, columnDefinition = "bytea")
    private byte[] bytes;
}
