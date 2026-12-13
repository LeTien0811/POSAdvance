package com.posadvance.platform.order.internal.cart;
import jakarta.persistence.*;
import lombok.*;
import java.time.Instant;
import java.util.UUID;
@Entity @Table(name="cart_preparations",schema="order_schema") @Getter @Setter @NoArgsConstructor
@org.hibernate.annotations.Immutable
class OrderCartPreparation {
    @Id private UUID id;
    @Column(nullable=false,updatable=false) private UUID cartId;
    @Column(nullable=false,updatable=false) private long cartVersion;
    @Column(nullable=false,updatable=false,columnDefinition="text") private String evidenceJson;
    @Column(nullable=false,updatable=false) private Instant createdAt;
}
