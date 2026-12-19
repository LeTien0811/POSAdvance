package com.posadvance.platform.product.internal.entity;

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
 * Don vi tinh rieng cua mot Chuoi Kinh Doanh (bang
 * product_schema.merchant_units, V5_142, Dot 3A Huong A).
 * merchant_id la tham chieu mem, khong FK xuyen module. Ma cam tien
 * to SYS_ va cam trung ma SYSTEM (service chot o Commit 2a) de khoa
 * code khong mo ho trong cung Merchant. Khong hard-delete:
 * ACTIVE/INACTIVE.
 */
@Entity
@Table(name = "merchant_units", schema = "product_schema")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class MerchantUnit {

    @Id
    @Column(name = "id")
    private String id;

    @Column(name = "merchant_id", nullable = false)
    private String merchantId;

    @Column(name = "code", nullable = false, length = 32)
    private String code;

    @Column(name = "display_name", nullable = false, length = 120)
    private String displayName;

    @Column(name = "symbol", nullable = false, length = 24)
    private String symbol;

    @Column(name = "description", columnDefinition = "text")
    private String description;

    @Column(name = "unit_group", nullable = false, length = 32)
    private String unitGroup;

    @Column(name = "allow_fractional", nullable = false)
    private boolean allowFractional;

    @Column(name = "decimal_precision", nullable = false)
    private int decimalPrecision;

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
