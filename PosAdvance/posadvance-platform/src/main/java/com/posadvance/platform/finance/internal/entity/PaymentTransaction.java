package com.posadvance.platform.finance.internal.entity;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.util.UUID;

@Entity
@Table(name = "payment_transactions", schema = "finance_schema")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PaymentTransaction {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "store_id", nullable = false)
    private String storeId;

    @Column(name = "order_id", nullable = false)
    private String orderId;

    /** Phân bổ checkout sở hữu khoản thu này; null với giao dịch lịch sử/luồng
     * cũ. Đây là bằng chứng replay thuộc đúng phân bổ, không suy từ phương
     * thức + số tiền. Unique một phần ở V5_162. */
    @Column(name = "allocation_id")
    private UUID allocationId;

    @Column(name = "payos_order_code", unique = true)
    private Long payosOrderCode;

    @Column(name = "amount", nullable = false)
    private BigDecimal amount;

    @Column(name = "payment_method")
    private String paymentMethod;

    @Column(name = "status", nullable = false)
    private String status;

    @Column(name = "created_at", nullable = false, updatable = false)
    @Builder.Default
    private Timestamp createdAt = new Timestamp(System.currentTimeMillis());

    public String getStoreId() {
        return this.storeId;
    }

    public void setStoreId(String storeId) {
        this.storeId = storeId;
    }

    // Compatibility getter/setter for legacy code using storeID
    public String getStoreID() {
        return this.storeId;
    }

    public void setStoreID(String storeID) {
        this.storeId = storeID;
    }
}
