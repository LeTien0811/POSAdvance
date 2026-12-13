package com.posadvance.platform.store.internal.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;


import java.time.LocalDateTime;
import java.io.Serializable;

@Entity
@IdClass(StoreBusinessActivities.StoreBusinessActivitiesId.class)
@Table(name = "store_business_activities", schema = "merchants_schema", uniqueConstraints = {
        @UniqueConstraint(columnNames = { "store_id", "activities_id" })
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
public class StoreBusinessActivities {

    @NoArgsConstructor
    @AllArgsConstructor
    @EqualsAndHashCode
    public static class StoreBusinessActivitiesId implements Serializable {
        private String storeId;
        private String activitiesId;
    }

    @Id
    @Column(name = "store_id", nullable = false)
    @EqualsAndHashCode.Include
    private String storeId;

    @Id
    @EqualsAndHashCode.Include
    @Column(name = "activities_id", nullable = false)
    private String activitiesId;

    @Column(name = "is_primary", nullable = false)
    private Boolean isPrimary;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;
}
