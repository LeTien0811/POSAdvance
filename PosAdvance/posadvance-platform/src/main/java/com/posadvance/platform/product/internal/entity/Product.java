package com.posadvance.platform.product.internal.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;

@Entity
// SKU/barcode duy nhất theo Merchant được kiểm tra ở tầng service qua quan hệ
// ownership (bảng products không có cột merchant_id); DB unique theo Merchant
// cần migration phối hợp schema ownership, xem báo cáo CORE-02-03.
@Table(name = "products", schema = "product_schema")
@Getter 
@Setter 
@NoArgsConstructor 
@AllArgsConstructor 
@Builder 
public class Product {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "product_id")
    private String productId;

    @Column(name = "name", nullable = false, length = 200)
    private String name;

    @Column(name = "description", columnDefinition = "TEXT")
    private String description;

    @Column(name = "sku", length = 64)
    private String sku;

    @Column(name = "barcode", length = 64)
    private String barcode;

    @Column(name = "unit_code", nullable = false, length = 24)
    private String unitCode;

    @Builder.Default
    @Column(name = "status", nullable = false, length = 16)
    private String status = "ACTIVE";

    /** Phân loại VAT người dùng chọn (DEC-07): RATE_0/5/8/10/KCT/KKKNT. */
    @Column(name = "vat_classification", length = 16)
    private String vatClassification;

    /** Bản chất sản phẩm (DEC-ORD-01): GOODS hoặc SERVICE; NULL cho dữ liệu lịch sử chưa phân loại. */
    @Column(name = "product_kind", length = 16)
    private String productKind;

    @Column(name = "initial_product")
    private String initialProduct;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;
}

