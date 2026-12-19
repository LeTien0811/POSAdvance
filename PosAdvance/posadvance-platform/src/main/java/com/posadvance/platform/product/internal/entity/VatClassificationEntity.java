package com.posadvance.platform.product.internal.entity;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Phan loai thue GTGT dong (bang product_schema.vat_classifications,
 * V5_142, Dot 3A). code la khoa tham chieu xuyen module (Dot 3B dung
 * vat_classification_code); legacy_enum_code anh xa enum cu
 * RATE_0/5/8/10/KCT/KKKNT. code/tax_treatment/rate_percent bat bien
 * sau tao (service Commit 2b); doi chinh sach thue thi tao ma moi.
 * EXEMPT/NOT_DECLARED bat buoc rate_percent null (CHECK o DB).
 */
@Entity
@Table(name = "vat_classifications", schema = "product_schema")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class VatClassificationEntity {

    @Id
    @Column(name = "id")
    private String id;

    @Column(name = "code", nullable = false, length = 32)
    private String code;

    @Column(name = "legacy_enum_code", length = 16)
    private String legacyEnumCode;

    @Column(name = "name", nullable = false, length = 120)
    private String name;

    @Column(name = "description", columnDefinition = "text")
    private String description;

    @Column(name = "tax_treatment", nullable = false, length = 16)
    private String taxTreatment;

    @Column(name = "rate_percent", precision = 5, scale = 2)
    private BigDecimal ratePercent;

    @Column(name = "einvoice_tax_code", length = 32)
    private String einvoiceTaxCode;

    @Column(name = "effective_from")
    private LocalDate effectiveFrom;

    @Column(name = "effective_to")
    private LocalDate effectiveTo;

    @Column(name = "status", nullable = false, length = 16)
    private String status;

    @Column(name = "version", nullable = false)
    private long version;

    @Column(name = "created_by")
    private String createdBy;

    @Column(name = "updated_by")
    private String updatedBy;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;
}
