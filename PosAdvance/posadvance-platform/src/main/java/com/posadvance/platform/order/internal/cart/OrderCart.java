package com.posadvance.platform.order.internal.cart;
import jakarta.persistence.*;
import lombok.*;
import java.time.Instant;
import java.util.UUID;
@Entity @Table(name="carts",schema="order_schema") @Getter @Setter @NoArgsConstructor
class OrderCart {
    @Id private UUID id;
    @Column(nullable=false,updatable=false) private String merchantId;
    @Column(nullable=false,updatable=false) private String storeId;
    @Column(nullable=false,updatable=false) private String membershipId;
    @Column(nullable=false,updatable=false,length=32) private String membershipDomain;
    @Column(nullable=false,updatable=false) private String creatorId;
    @Column(nullable=false,updatable=false,length=120) private String requestKey;
    @Column(updatable=false) private String initialCustomerId;
    private String customerId;
    @Column(nullable=false,length=32) private String status;
    @Column(nullable=false) private long version;
    @Version private Long rowVersion;
    @Column(nullable=false,updatable=false) private Instant createdAt;
    @Column(nullable=false) private Instant updatedAt;
    private Instant expiresAt;
    private UUID preparationId;
    // Freeze Dot 6 (V5_151, 6A-4a): giu ton + claim theo frozenOrderId.
    @Column(name="reservation_id") private UUID reservationId;
    @Column(name="frozen_order_id") private UUID frozenOrderId;
    @Column(name="frozen_expires_at") private Instant frozenExpiresAt;
    private UUID orderId;
    private Long terminalFromVersion;
}
