package com.posadvance.platform.inventory.internal.reservation;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.Immutable;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Bằng chứng bất biến của một lần commit/release từng phần.
 * Cần migration tạo bảng inventory_hold_transitions trước runtime; requestKey
 * duy nhất theo reservation bảo đảm exactly-once khi retry.
 */
@Entity
@Table(name = "inventory_hold_transitions", schema = "catalog_schema")
@Getter
@Setter
@NoArgsConstructor
@Immutable
class InventoryHoldTransition {
    @Id private UUID id;
    @Column(nullable = false, updatable = false) private UUID reservationId;
    @Column(nullable = false, updatable = false) private UUID sourceLineId;
    @Column(nullable = false, updatable = false, length = 16) private String transitionType;
    @Column(nullable = false, updatable = false, precision = 19, scale = 4) private BigDecimal quantity;
    @Column(nullable = false, updatable = false, length = 120) private String requestKey;
    @Column(nullable = false, updatable = false, length = 64) private String payloadHash;
    @Column(nullable = false, updatable = false) private Instant createdAt;
}
