package com.posadvance.platform.price.internal.entity;

import jakarta.persistence.*;
import lombok.*;
import java.time.Instant;

@Entity
@Table(name = "cart_line_price_snapshots", schema = "catalog_schema", uniqueConstraints = {
    @UniqueConstraint(name = "uq_cart_line_price_snapshot", columnNames = {"merchant_id", "store_id", "cart_id", "line_id"})
})
@Getter @NoArgsConstructor(access = AccessLevel.PROTECTED)
@org.hibernate.annotations.Immutable
public class CartLinePriceSnapshot {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private String id;
    @Column(name="merchant_id", nullable=false, updatable=false, length=255) private String merchantId;
    @Column(name="store_id", nullable=false, updatable=false, length=255) private String storeId;
    @Column(name="cart_id", nullable=false, updatable=false, length=255) private String cartId;
    @Column(name="line_id", nullable=false, updatable=false, length=255) private String lineId;
    @Column(name="product_id", nullable=false, updatable=false, length=255) private String productId;
    @Column(name="unit_code", nullable=false, updatable=false, length=255) private String unitCode;
    @Column(name="issued_at", nullable=false, updatable=false) private Instant issuedAt;
    @Column(name="quote_json", nullable=false, updatable=false, columnDefinition="text") private String quoteJson;

    public CartLinePriceSnapshot(String merchantId, String storeId, String cartId, String lineId,
            String productId, String unitCode, Instant issuedAt, String quoteJson) {
        this.merchantId=merchantId; this.storeId=storeId; this.cartId=cartId; this.lineId=lineId;
        this.productId=productId; this.unitCode=unitCode; this.issuedAt=issuedAt; this.quoteJson=quoteJson;
    }
}
