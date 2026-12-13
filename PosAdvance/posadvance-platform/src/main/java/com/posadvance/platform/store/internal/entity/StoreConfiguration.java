package com.posadvance.platform.store.internal.entity;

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
import jakarta.persistence.Version;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "store_configuration", schema = "store_schema", uniqueConstraints = @jakarta.persistence.UniqueConstraint(name = "uk_store_configuration_store", columnNames = "store_id"), indexes = {
        @Index(name = "idx_stores_configuration", columnList = "store_id, updated_by")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
public class StoreConfiguration {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "configuration_id", nullable = false)
    @EqualsAndHashCode.Include
    private String configurationId;

    @Column(name = "store_id", nullable = false)
    private String storeId;

    @Column(name = "inventory_tracking_mode", nullable = false)
    private String inventoryTrackingMode;

    @Column(name = "receipt_header")
    private String receiptHeader;

    @Column(name = "receipt_footer")
    private String receiptFooter;

    @Column(name = "updated_by", nullable = false)
    private String updatedBy;

    @Column(name = "updated_by_domain", nullable = false)
    private String updatedByDomain;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @Version 
    @Column(name = "version")
    private Integer version;
}
