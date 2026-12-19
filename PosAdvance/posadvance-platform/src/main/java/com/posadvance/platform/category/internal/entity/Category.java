package com.posadvance.platform.category.internal.entity;

import java.time.LocalDateTime;

import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;


import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "categories", schema = "category_schema")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder

public class Category {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "category_id")
    private String categoryId;

    @Column(name = "code", nullable = false, length = 64)
    private String code;

    @Column(name = "activity_code", length = 50)
    private String activityCode;

    @Column(name = "name", nullable = false, length = 120)
    private String name;

    @Column(name = "description")
    private String description;

    @Column(name = "status", nullable = false, length = 16)
    private String status;

    @Builder.Default
    @Column(name = "sort_order", nullable = false)
    private Integer sortOrder = 0;

    // xac dinh category he thong
    @Column(name = "initial_category")
    private boolean initialCategory;

    // Commit 1 Category dot 1 (V5_137): nguon ownership duy nhat.
    // Category SYSTEM (initialCategory=true) luon NULL; Category rieng
    // (initialCategory=false) luon la merchantId cua Merchant so huu.
    // DB CHECK chk_categories_owner_by_initial enforce hai chieu.
    @Column(name = "owner_merchant_id")
    private String ownerMerchantId;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;
}
