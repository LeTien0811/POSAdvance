package com.posadvance.platform.store.internal.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;

@Entity()
@Table(name = "store", schema = "store_schema")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
public class Store {

        @Id
        @Column(name = "store_id", nullable = false)
        @EqualsAndHashCode.Include
        private String storeId;

        @Column(name = "store_code", nullable = false)
        private String storeCode;

        @Column(name = "store_type", nullable = false)
        private String storeType;

        @Column(name = "store_name", nullable = false)
        private String storeName;

        @Column(name = "store_address")
        private String storeAddress;

        @Column(name = "time_zone_id", length = 64)
        private String timeZoneId;

        @Column(name = "status", nullable = false, length = 20)
        private String status;

        @Column(name = "store_phone")
        private String storePhone;

        @Column(name = "store_version", nullable = false)
        private Long storeVersion;

        @Column(name = "created_by", nullable = false)
        private String createdBy;

        @CreationTimestamp
        @Column(name = "created_at", nullable = false, updatable = false)
        private LocalDateTime createdAt;

        @UpdateTimestamp
        @Column(name = "updated_at")
        private LocalDateTime updatedAt;

        @Version
        @Column(name = "version")
        private Integer version;
}
