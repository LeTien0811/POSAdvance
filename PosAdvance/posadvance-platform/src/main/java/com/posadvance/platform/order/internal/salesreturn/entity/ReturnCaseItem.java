package com.posadvance.platform.order.internal.salesreturn.entity;

import com.posadvance.platform.order.internal.salesreturn.enums.ReturnDisposition;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.springframework.data.domain.Persistable;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "return_case_items", schema = "order_schema")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ReturnCaseItem implements Persistable<UUID> {

    @Column(name = "configuration_id", updatable = false)
    private java.util.UUID configurationId;
    @Id
    private UUID id;

    @Transient
    @Builder.Default
    private boolean isNewEntity = true;

    @Override
    public boolean isNew() {
        return isNewEntity;
    }

    @PrePersist
    void prePersist() {
        if (this.id == null) {
            this.id = UUID.randomUUID();
        }
    }

    @PostPersist
    @PostLoad
    void markNotNew() {
        this.isNewEntity = false;
    }

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "return_case_id", nullable = false)
    private ReturnCase returnCase;

    @Column(name = "order_item_id", nullable = false)
    private UUID orderItemId;

    @Column(name = "merchant_product_id", nullable = false)
    private String merchantProductId;

    @Column(name = "lot_id")
    private String lotId;

    @Column(name = "requested_qty", nullable = false, precision = 19, scale = 4)
    private BigDecimal requestedQty;

    @Column(name = "received_qty", nullable = false, precision = 19, scale = 4)
    @Builder.Default
    private BigDecimal receivedQty = BigDecimal.ZERO;

    @Column(name = "unit_price", nullable = false, precision = 19, scale = 4)
    private BigDecimal unitPrice;

    @Column(name = "unit_cost", nullable = false, precision = 19, scale = 4)
    @Builder.Default
    private BigDecimal unitCost = BigDecimal.ZERO;

    @Column(name = "line_total", nullable = false, precision = 19, scale = 4)
    private BigDecimal lineTotal;

    @Enumerated(EnumType.STRING)
    @Column(name = "disposition", nullable = false, length = 32)
    @Builder.Default
    private ReturnDisposition disposition = ReturnDisposition.PENDING;

    @Column(name = "restock_policy_version", length = 255)
    private String restockPolicyVersion;

    @Column(name = "disposition_status", nullable = false, length = 32)
    @Builder.Default
    private String dispositionStatus = "PENDING";

    @Column(name = "disposition_confirmed_by")
    private String dispositionConfirmedBy;

    @Column(name = "disposition_confirmed_at")
    private LocalDateTime dispositionConfirmedAt;

    @Column(name = "disposition_notes", columnDefinition = "TEXT")
    private String dispositionNotes;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @OneToOne(mappedBy = "returnCaseItem", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    private ReturnInspection inspection;
}
