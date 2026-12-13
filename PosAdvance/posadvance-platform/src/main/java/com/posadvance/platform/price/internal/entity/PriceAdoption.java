package com.posadvance.platform.price.internal.entity;

import com.posadvance.platform.price.api.dto.request.PriceAdoptionContracts.Mode;
import com.posadvance.platform.price.api.dto.request.PriceAdoptionContracts.State;

import jakarta.persistence.*;
import lombok.*;
import java.time.Instant;

@Entity
@Table(name="price_adoptions", schema="catalog_schema", uniqueConstraints={
    @UniqueConstraint(name="uq_price_adoption_target", columnNames={"merchant_id","target_store_id","merchant_product_id"})
})
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class PriceAdoption {
    @Id @GeneratedValue(strategy=GenerationType.UUID)
    private String id;
    @Column(name="merchant_id", nullable=false, updatable=false) private String merchantId;
    @Column(name="source_store_id", nullable=false, updatable=false) private String sourceStoreId;
    @Column(name="target_store_id", nullable=false, updatable=false) private String targetStoreId;
    @Column(name="merchant_product_id", nullable=false, updatable=false) private String merchantProductId;
    @Column(nullable=false, updatable=false) private String sourcePriceId;
    @Column(nullable=false, updatable=false) private String localPriceId;
    @Column(nullable=false, updatable=false) private String grantId;
    @Enumerated(EnumType.STRING) @Column(nullable=false, length=32, updatable=false) private Mode mode;
    @Enumerated(EnumType.STRING) @Column(nullable=false, length=16) private State state;
    @Column(nullable=false) private Long lastSourceVersion;
    @Column(nullable=false) private Long lastLocalVersion;
    @Column(nullable=false, updatable=false) private String adoptedBy;
    @Column(nullable=false, updatable=false) private Instant adoptedAt;
    @Column(nullable=false) private String updatedBy;
    @Column(nullable=false) private Instant updatedAt;
    @Column(length=64) private String stopReason;
    @Version @Column(nullable=false) private Long version;
}
