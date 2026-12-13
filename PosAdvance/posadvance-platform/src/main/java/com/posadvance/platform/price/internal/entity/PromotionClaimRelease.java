package com.posadvance.platform.price.internal.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Dòng ledger bất biến của một lần hoàn ngân sách promotion theo return
 * (DEC-08, trả hàng một phần). Unique (promotion_claim_id, return_id) bảo
 * đảm một return chỉ release tối đa một lần trên mỗi claim; returnedBasis/
 * totalBasis lưu tỷ lệ tích lũy đã dùng để phát hiện retry mâu thuẫn dữ kiện.
 * Không sửa/xóa dòng đã ghi — điều chỉnh phải qua return/claim mới.
 */
@Entity
@Table(name = "promotion_claim_releases", schema = "catalog_schema",
        uniqueConstraints = @UniqueConstraint(name = "uk_promotion_claim_release_return",
                columnNames = {"promotion_claim_id", "return_id"}))
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class PromotionClaimRelease {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "promotion_claim_release_id")
    private String id;

    @Column(name = "promotion_claim_id", nullable = false, updatable = false)
    private String promotionClaimId;

    @Column(name = "merchant_id", nullable = false, updatable = false)
    private String merchantId;

    /** Khóa return của caller, vd RETURN_ITEM:{returnCaseItemId}. */
    @Column(name = "return_id", nullable = false, updatable = false)
    private String returnId;

    @Column(name = "released_amount", nullable = false, precision = 19, scale = 2, updatable = false)
    private BigDecimal releasedAmount;

    @Column(name = "returned_basis", nullable = false, precision = 19, scale = 4, updatable = false)
    private BigDecimal returnedBasis;

    @Column(name = "total_basis", nullable = false, precision = 19, scale = 4, updatable = false)
    private BigDecimal totalBasis;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;
}
