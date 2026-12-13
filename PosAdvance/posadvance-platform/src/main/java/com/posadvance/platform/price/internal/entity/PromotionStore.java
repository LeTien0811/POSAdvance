package com.posadvance.platform.price.internal.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

@Entity
@Table(name = "promotion_stores", schema = "catalog_schema", uniqueConstraints = {
        @UniqueConstraint(columnNames = { "promotion_id", "store_id" })
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
// Danh sách Store áp dụng Promotion (với scope STORE) - Step 2 V2
public class PromotionStore {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    @Column(name = "promotion_id", nullable = false)
    private String promotionId;

    @Column(name = "merchant_id", nullable = false)
    private String merchantId;

    @Column(name = "store_id", nullable = false)
    private String storeId;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;
}
