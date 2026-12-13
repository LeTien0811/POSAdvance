package com.posadvance.platform.price.internal.entity;
import jakarta.persistence.*;
import lombok.*;
import java.time.Instant;
import java.math.BigDecimal;
@Entity @Table(name="cart_line_price_evaluations",schema="catalog_schema",uniqueConstraints=@UniqueConstraint(name="uq_cart_price_evaluation_revision",columnNames={"snapshot_id","quantity_revision"}))
@Getter @NoArgsConstructor(access=AccessLevel.PROTECTED) @org.hibernate.annotations.Immutable
public class CartLinePriceEvaluation {
    @Id @GeneratedValue(strategy=GenerationType.UUID) private String id;
    @Column(nullable=false,updatable=false) private String snapshotId;
    @Column(nullable=false,updatable=false) private long quantityRevision;
    @Column(nullable=false,updatable=false,precision=19,scale=4) private BigDecimal quantity;
    @Column(nullable=false,updatable=false,columnDefinition="text") private String quoteJson;
    @Column(nullable=false,updatable=false) private Instant evaluatedAt;
    public CartLinePriceEvaluation(String snapshot,long revision,BigDecimal quantity,String json,Instant at){this.snapshotId=snapshot;this.quantityRevision=revision;this.quantity=quantity;this.quoteJson=json;this.evaluatedAt=at;}
}
