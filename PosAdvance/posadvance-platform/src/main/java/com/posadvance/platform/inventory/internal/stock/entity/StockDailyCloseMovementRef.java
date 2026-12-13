package com.posadvance.platform.inventory.internal.stock.entity;

import com.fasterxml.jackson.annotation.JsonBackReference;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

@Entity
@Table(name = "stock_daily_close_movement_refs", schema = "catalog_schema", uniqueConstraints = {
        @UniqueConstraint(name = "uk_close_movement_ref", columnNames = { "movement_id" })
}, indexes = {
        @Index(name = "idx_close_movement_ref_close", columnList = "daily_close_id")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class StockDailyCloseMovementRef {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "ref_id")
    private String id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "daily_close_id", nullable = false)
    @JsonBackReference
    private StockDailyClose dailyClose;

    @Column(name = "movement_id", nullable = false)
    private String movementId;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;
}
