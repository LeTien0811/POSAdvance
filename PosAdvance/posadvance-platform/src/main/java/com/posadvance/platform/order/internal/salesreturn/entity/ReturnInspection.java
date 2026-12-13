package com.posadvance.platform.order.internal.salesreturn.entity;

import com.posadvance.platform.order.internal.salesreturn.enums.FaultAttribution;
import com.posadvance.platform.order.internal.salesreturn.enums.ItemCondition;
import jakarta.persistence.*;
import lombok.*;
import org.springframework.data.domain.Persistable;

import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "return_inspections", schema = "order_schema")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ReturnInspection implements Persistable<UUID> {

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

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "return_case_item_id", nullable = false)
    private ReturnCaseItem returnCaseItem;

    @Enumerated(EnumType.STRING)
    @Column(name = "condition", nullable = false, length = 32)
    private ItemCondition condition;

    @Enumerated(EnumType.STRING)
    @Column(name = "fault_type", nullable = false, length = 32)
    private FaultAttribution faultType;

    @Column(name = "inspector_membership_id", nullable = false)
    private String inspectorMembershipId;

    @Enumerated(EnumType.STRING)
    @Column(name = "suggested_disposition", length = 32)
    private com.posadvance.platform.order.internal.salesreturn.enums.ReturnDisposition suggestedDisposition;

    @Column(name = "notes", columnDefinition = "TEXT")
    private String notes;

    @Column(name = "customer_reported_at")
    private LocalDateTime customerReportedAt;


    @Column(name = "inspected_at", nullable = false)
    @Builder.Default
    private LocalDateTime inspectedAt = LocalDateTime.now();
}
