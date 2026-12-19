package com.posadvance.platform.order.internal.cart;
import jakarta.persistence.*;
import lombok.*;
import java.math.BigDecimal;
import java.util.UUID;
@Entity @Table(name="cart_lines",schema="order_schema") @Getter @Setter @NoArgsConstructor
class OrderCartLine {
    @Column(name="configuration_id",updatable=false) private java.util.UUID configurationId;
    @Id private UUID id;
    @Column(nullable=false,updatable=false) private UUID cartId;
    @Column(nullable=false,updatable=false,length=120) private String requestKey;
    @Column(nullable=false,updatable=false) private String productId;
    @Column(nullable=false,updatable=false,precision=19,scale=4) private BigDecimal initialQuantity;
    @Column(nullable=false,precision=19,scale=4) private BigDecimal quantity;
    @Column(nullable=false,length=32) private String status;
    @Version private Long version;
    @Column(nullable=false) private long quantityRevision;
    private String snapshotId;
    private String evaluationId;
    @Column(nullable=false) private long evaluationRevision;

    // Snapshot don vi Dot 6 (V5_149, 6A-1b): all-or-none, NULL = dong lich su.
    @Column(name = "unit_code", length = 32) private String unitCode;
    @Column(name = "conversion_rate", precision = 19, scale = 6) private BigDecimal conversionRate;
    @Column(name = "base_unit_code", length = 32) private String baseUnitCode;
    @Column(name = "base_quantity", precision = 19, scale = 4) private BigDecimal baseQuantity;
}
