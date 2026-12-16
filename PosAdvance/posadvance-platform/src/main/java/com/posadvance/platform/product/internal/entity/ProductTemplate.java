package com.posadvance.platform.product.internal.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Immutable;

/**
 * Mẫu sản phẩm tham chiếu SYSTEM (seed V4_0, bảng product_schema.product_templates
 * sau V5_7). Chỉ đọc: Merchant adopt bằng cách sao chép thành Product riêng,
 * không sửa bản ghi mẫu. Status khả dụng là PUBLISHED theo dữ liệu seed.
 */
@Entity(name = "ProductTemplate")
@Table(name = "product_templates", schema = "product_schema")
@Immutable
@Getter
@NoArgsConstructor(access = lombok.AccessLevel.PROTECTED)
public class ProductTemplate {
    @Id
    @Column(name = "template_id", nullable = false, updatable = false, length = 255)
    private String templateId;

    @Column(name = "category_id", nullable = false, length = 255)
    private String categoryId;

    // Ngành nghề kinh doanh (Business Activity) mẫu hướng tới; null = dùng chung mọi ngành.
    @Column(name = "business_activity_code", length = 64)
    private String businessActivityCode;

    @Column(name = "default_tax_profile_code", length = 50)
    private String defaultTaxProfileCode;

    @Column(name = "image_url")
    private String imageUrl;

    @Column(name = "name", nullable = false, length = 200)
    private String name;

    @Column(name = "status", nullable = false, length = 16)
    private String status;

    @Column(name = "template_code", nullable = false, length = 64)
    private String templateCode;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;
}
