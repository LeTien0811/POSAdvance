package com.posadvance.platform.order.internal.cart;
import jakarta.persistence.*;
import lombok.*;
import java.time.Instant;
import java.util.UUID;
@Entity @Table(name="cart_events",schema="order_schema") @Getter @Setter @NoArgsConstructor
@org.hibernate.annotations.Immutable
class OrderCartEvent {
    @Id private UUID id;
    @Column(nullable=false,updatable=false) private UUID cartId;
    @Column(nullable=false,updatable=false) private long cartVersion;
    @Column(nullable=false,updatable=false,length=40) private String action;
    @Column(nullable=false,updatable=false) private String actorId;
    @Column(nullable=false,updatable=false) private String membershipId;
    @Column(nullable=false,updatable=false,length=32) private String membershipDomain;
    @Column(nullable=false,updatable=false) private Instant occurredAt;
}
