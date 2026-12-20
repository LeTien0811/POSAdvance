package com.posadvance.platform.product.internal.entity;

import java.time.LocalDateTime;

import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "merchant_product_assignment", schema = "product_schema", uniqueConstraints = {
        @UniqueConstraint(name = "uk_mpa_merchant_product", columnNames = { "merchant_id", "product_id" })
}, indexes = {
        @Index(name = "idx_mpa_merchant_id_product_id", columnList = "merchant_id, product_id"),
        @Index(name = "idx_mpa_product_id", columnList = "product_id")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class MerchantProductAssignment {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "merchant_product_assignment_id", nullable = false)
    private String merchantProductAssignmentId;

    @Column(name = "product_id", nullable = false)
    private String productId;

    @Column(name = "merchant_id", nullable = false)
    private String merchantId;

    @Builder.Default
    @Column(name = "track_inventory", nullable = false)
    private Boolean trackInventory = true;

    /** Explicit lot configuration; NULL keeps legacy track_inventory semantics. */
    @Column(name = "inventory_tracking_mode", length = 24)
    private String inventoryTrackingMode;

    @Column(name = "picking_policy", length = 16)
    private String pickingPolicy;

    @Column(name = "turnover_activity_code", length = 64)
    private String turnoverActivityCode;

    /** Mau SYSTEM da adopt (products.initial_product = true); null neu tu tao. */
    @Column(name = "source_product_id")
    private String sourceProductId;

    /** SKU duy nhat theo Merchant (partial unique khi du lieu sach). */
    @Column(name = "sku", length = 64)
    private String sku;

    @jakarta.persistence.Version
    @Builder.Default
    @Column(name = "version", nullable = false)
    private Long version = 0L;

    @Column(name = "created_by")
    private String createdBy;

    @Column(name = "updated_by")
    private String updatedBy;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;
}
