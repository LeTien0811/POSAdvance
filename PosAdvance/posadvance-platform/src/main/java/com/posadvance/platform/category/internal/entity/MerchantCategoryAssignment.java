package com.posadvance.platform.category.internal.entity;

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
@Table(name = "merchant_categories_assignment", schema = "category_schema", uniqueConstraints = {
        @UniqueConstraint(name = "uk_mca_merchant_category", columnNames = { "merchant_id", "category_id" })
}, indexes = {
        @Index(name = "idx_mca_merchant_id_category_id", columnList = "merchant_id, category_id"),
        @Index(name = "idx_mca_merchant_created_by", columnList = "merchant_id, created_by_id"),

        @Index(name = "idx_mca_merchant_updated_by", columnList = "merchant_id, updated_by_id")
})
@Getter 
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class MerchantCategoryAssignment {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "merchant_categories_assignment_id")
    private String merchantCategoryAssignmentId;

    @Column(name = "merchant_id", nullable = true)
    private String merchantId;

    @Column(name = "category_id")
    private String categoryId;

    @Column(name = "created_by_id")
    private String createdById;

    @Column(name = "updated_by_id")
    private String updatedById;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;
}
