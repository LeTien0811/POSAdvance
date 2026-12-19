package com.posadvance.platform.order.internal.entity;

import com.posadvance.platform.order.internal.enums.PaymentMethod;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Phan bo thanh toan ket hop Dot 6 (V5_149, 6A-1b): toi da 2 phuong thuc
 * (sequence_no 1..2), tong allocation = tong don do 6A-4 cuong che trong
 * transaction. Don cu khong co dong allocation = mot phuong thuc theo
 * orders.payment_method lich su. Chi CASH/MANUAL_TRANSFER/DEBT (DB CHECK).
 */
@Entity
@Table(name = "order_payment_allocations", schema = "order_schema",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_order_payment_allocations_order_sequence",
                columnNames = {"order_id", "sequence_no"}),
        indexes = @Index(name = "idx_v5149_payment_allocation_order", columnList = "order_id"))
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class OrderPaymentAllocation {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id", nullable = false, updatable = false)
    private Order order;

    @Column(name = "merchant_id", nullable = false, updatable = false)
    private String merchantId;

    @Column(name = "store_id", nullable = false, updatable = false)
    private String storeId;

    @Enumerated(EnumType.STRING)
    @Column(name = "payment_method", nullable = false, length = 32, updatable = false)
    private PaymentMethod paymentMethod;

    @Column(name = "amount", nullable = false, precision = 19, scale = 4, updatable = false)
    private BigDecimal amount;

    @Column(name = "sequence_no", nullable = false, updatable = false)
    private Integer sequenceNo;

    @Column(name = "reference", length = 255)
    private String reference;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;
}
