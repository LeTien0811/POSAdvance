package com.posadvance.platform.product.internal.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Bản chụp cấu hình Product đã chốt cho chứng từ/giỏ/đơn (DEC-07/08).
 * Bất biến sau khi tạo; historical đọc lại đúng bản chụp này.
 * Cần migration tạo bảng product_configuration_snapshot (schema ownership
 * phối hợp riêng, chưa chạy migration trong nhiệm vụ này).
 */
@Entity
@Table(name = "product_configuration_snapshot", schema = "product_schema")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class ProductConfigurationSnapshot {
    @Id
    @Column(name = "configuration_id", nullable = false)
    private UUID configurationId;

    @Column(name = "merchant_id", nullable = false)
    private String merchantId;

    @Column(name = "store_id", nullable = false)
    private String storeId;

    @Column(name = "product_id", nullable = false)
    private String productId;

    @Column(name = "tracking_mode", nullable = false, length = 24)
    private String trackingMode;

    @Column(name = "unit_code", nullable = false, length = 24)
    private String unitCode;

    @Column(name = "picking_policy", length = 16)
    private String pickingPolicy;

    @Column(name = "product_kind", length = 16)
    private String productKind;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;
}
