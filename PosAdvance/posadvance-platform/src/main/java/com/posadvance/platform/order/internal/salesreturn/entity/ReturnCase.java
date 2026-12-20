package com.posadvance.platform.order.internal.salesreturn.entity;

import com.posadvance.platform.order.internal.salesreturn.enums.RefundStatus;
import com.posadvance.platform.order.internal.salesreturn.enums.ReturnStatus;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;
import org.springframework.data.domain.Persistable;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "return_cases", schema = "order_schema")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ReturnCase implements Persistable<UUID> {

    @Id
    private UUID id;

    @Transient
    @Builder.Default
    private boolean isNewEntity = true;

    @Override
    public boolean isNew() {
        return isNewEntity;
    }

    @PrePersist
    void prePersist() {
        if (this.id == null) {
            this.id = UUID.randomUUID();
        }
    }

    @PostPersist
    @PostLoad
    void markNotNew() {
        this.isNewEntity = false;
    }

    @Column(name = "return_no", nullable = false, unique = true, length = 64)
    private String returnNo;

    @Column(name = "order_id", nullable = false)
    private UUID orderId;

    @Column(name = "merchant_id", nullable = false)
    private String merchantId;

    @Column(name = "store_id", nullable = false)
    private String storeId;

    @Enumerated(EnumType.STRING)
    @Column(name = "return_status", nullable = false, length = 32)
    @Builder.Default
    private ReturnStatus returnStatus = ReturnStatus.REQUESTED;

    @Enumerated(EnumType.STRING)
    @Column(name = "refund_status", nullable = false, length = 32)
    @Builder.Default
    private RefundStatus refundStatus = RefundStatus.NOT_REQUESTED;

    @Column(name = "refund_requested", nullable = false)
    @Builder.Default
    private boolean refundRequested = false;

    @Column(name = "requested_amount", nullable = false, precision = 19, scale = 4)
    @Builder.Default
    private BigDecimal requestedAmount = BigDecimal.ZERO;

    @Column(name = "approved_refund_amount", nullable = false, precision = 19, scale = 4)
    @Builder.Default
    private BigDecimal approvedRefundAmount = BigDecimal.ZERO;

    /** BCR-03 VAT điều chỉnh đã duyệt của case này; lũy kế mọi case cùng đơn
     *  không vượt VAT snapshot gốc (chặn điều chỉnh trùng khi trả nhiều lần). */
    @Column(name = "approved_vat_amount", nullable = false, precision = 19, scale = 4)
    @Builder.Default
    private BigDecimal approvedVatAmount = BigDecimal.ZERO;

    @jakarta.persistence.Column(name="approved_direct_turnover_vat_amount",precision=19,scale=4)
    private BigDecimal approvedDirectTurnoverVatAmount;

    /** BCR-03 phần hoàn đã quyết toán bằng giảm nợ khách (đơn DEBT); phần còn
     *  lại mới chi tiền mặt, tránh chi trùng. */
    @Column(name = "debt_adjusted_amount", nullable = false, precision = 19, scale = 4)
    @Builder.Default
    private BigDecimal debtAdjustedAmount = BigDecimal.ZERO;

    @Column(name = "actual_refunded_amount", nullable = false, precision = 19, scale = 4)
    @Builder.Default
    private BigDecimal actualRefundedAmount = BigDecimal.ZERO;

    @Column(name = "requested_by", nullable = false)
    private String requestedBy;

    /** Idempotency tao case theo ma yeu cau cua client (6A-5a). */
    @Column(name = "client_request_id", length = 128, updatable = false)
    private String clientRequestId;

    @Column(name = "request_payload_hash", length = 64, updatable = false)
    private String requestPayloadHash;

    @Column(name = "approval_notes", columnDefinition = "TEXT")
    private String approvalNotes;

    @Column(name = "rejected_at")
    private LocalDateTime rejectedAt;

    @Column(name = "approved_by")
    private String approvedBy;



    @Column(name = "disbursed_by")
    private String disbursedBy;

    @Column(name = "disbursed_at")
    private LocalDateTime disbursedAt;

    @Column(name = "refund_shift_id")
    private UUID refundShiftId;

    @Column(name = "disbursement_block_reason")
    private String disbursementBlockReason;

    @Column(name = "refund_transaction_id")
    private UUID refundTransactionId;

    /** Phương thức quyết toán hoàn: CASH hoặc MANUAL_BANK_TRANSFER. */
    @Column(name = "refund_method", length = 32)
    private String refundMethod;

    @Column(name = "refund_money_account_id")
    private UUID refundMoneyAccountId;

    /** Mã giao dịch ngân hàng bên ngoài (bằng chứng chuyển khoản thủ công). */
    @Column(name = "refund_external_reference", length = 128)
    private String refundExternalReference;

    @Column(name = "rejected_by")
    private String rejectedBy;

    @Column(name = "rejection_reason", columnDefinition = "TEXT")
    private String rejectionReason;

    @Column(name = "reason", columnDefinition = "TEXT")
    private String reason;

    @Column(name = "requested_at", nullable = false)
    @Builder.Default
    private LocalDateTime requestedAt = LocalDateTime.now();

    @Column(name = "approved_at")
    private LocalDateTime approvedAt;

    @Column(name = "completed_at")
    private LocalDateTime completedAt;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @Version
    @Column(name = "version")
    private Long version;

    @OneToMany(mappedBy = "returnCase", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    @Builder.Default
    private List<ReturnCaseItem> items = new ArrayList<>();
}
