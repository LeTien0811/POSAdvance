package com.posadvance.platform.inventory.internal.reservation;
import jakarta.persistence.*;
import lombok.*;
import java.math.BigDecimal;
import java.util.UUID;
@Entity @Table(name="inventory_hold_lines",schema="catalog_schema") @Getter @Setter @NoArgsConstructor @org.hibernate.annotations.Immutable
class InventoryHoldLine {
    @Column(updatable=false) private UUID configurationId;
    @Id private UUID id;
    @Column(nullable=false,updatable=false) private UUID reservationId;
    @Column(nullable=false,updatable=false) private UUID sourceLineId;
    @Column(nullable=false,updatable=false) private String productId;
    @Column(nullable=false,updatable=false,precision=19,scale=4) private BigDecimal quantity;

    // Snapshot don vi Dot 6 (V5_149, 6A-1b): quantity la so co so, base_quantity = quantity.
    @Column(name="unit_code",length=32,updatable=false) private String unitCode;
    @Column(name="transaction_quantity",precision=19,scale=4,updatable=false) private BigDecimal transactionQuantity;
    @Column(name="conversion_rate",precision=19,scale=6,updatable=false) private BigDecimal conversionRate;
    @Column(name="base_unit_code",length=32,updatable=false) private String baseUnitCode;
    @Column(name="base_quantity",precision=19,scale=4,updatable=false) private BigDecimal baseQuantity;
}
