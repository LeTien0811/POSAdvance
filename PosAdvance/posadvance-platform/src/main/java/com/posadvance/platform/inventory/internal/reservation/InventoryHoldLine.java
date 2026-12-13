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
}
