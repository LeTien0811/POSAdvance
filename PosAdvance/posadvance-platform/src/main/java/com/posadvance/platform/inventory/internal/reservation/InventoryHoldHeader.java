package com.posadvance.platform.inventory.internal.reservation;
import jakarta.persistence.*;
import lombok.*;
import java.time.Instant;
import java.util.UUID;
@Entity @Table(name="inventory_holds",schema="catalog_schema") @Getter @Setter @NoArgsConstructor
class InventoryHoldHeader {
    @Id private UUID id;
    @Column(nullable=false,updatable=false) private String merchantId;
    @Column(nullable=false,updatable=false) private String storeId;
    @Column(nullable=false,updatable=false,length=16) private String referenceType;
    @Column(nullable=false,updatable=false) private UUID referenceId;
    @Column(nullable=false,updatable=false) private long referenceVersion;
    @Column(nullable=false,updatable=false,length=120) private String requestKey;
    @Column(nullable=false,updatable=false,length=64) private String payloadHash;
    @Column(nullable=false,length=16) private String status;
    @Column(nullable=false) private long version;
    @Version private Long rowVersion;
    @Column(length=120) private String terminalKey;
    private UUID orderId;
    private String completedBy;
    @Column(nullable=false,updatable=false) private String createdBy;
    @Column(nullable=false,updatable=false) private Instant createdAt;
    @Column(nullable=false) private Instant updatedAt;
    @Column(name="expires_at",nullable=false,updatable=false) private Instant expiresAt;
}
