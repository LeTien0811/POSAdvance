package com.posadvance.platform.inventory.internal.reservation;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;

/**
 * Job dọn reservation hết hạn (Đợt 6, 6A-2): mỗi phút quét hold HELD đã
 * quá {@code expiresAt} và chuyển sang EXPIRED, nhả phần lô còn lại đúng
 * một lần qua {@link InventoryHoldService#expireDue}. Availability không
 * phụ thuộc job này (đã lọc {@code expiresAt} khi đọc); job chỉ chốt trạng
 * thái và trừ cột {@code reserved_qty} thật trên lô.
 *
 * <p>Mỗi hold xử lý trong transaction riêng của service: một hold lỗi
 * (dữ liệu lệch) không chặn các hold còn lại, chỉ ghi log để đối soát.
 * Claim khuyến mãi của giỏ frozen được release ở 6A-4 theo nguồn giỏ
 * ({@code FROZEN_EXPIRED:{cartId}}), job này không tự suy nguồn claim.</p>
 */
@Component
@RequiredArgsConstructor
@Slf4j
@ConditionalOnProperty(name = "inventory.reservation.expiry-job.enabled",
        havingValue = "true", matchIfMissing = true)
class InventoryHoldExpiryJob {

    private static final int BATCH_SIZE = 100;
    private static final int MAX_BATCHES_PER_RUN = 10;

    private final InventoryHoldHeaderRepository holds;
    private final InventoryHoldService service;

    @Scheduled(fixedDelayString = "${inventory.reservation.expiry-job.delay-ms:60000}",
            initialDelayString = "${inventory.reservation.expiry-job.initial-delay-ms:30000}")
    void expireDueHolds() {
        int expired = 0;
        for (int batch = 0; batch < MAX_BATCHES_PER_RUN; batch++) {
            var dueIds = holds.findDueIds(Instant.now(), PageRequest.of(0, BATCH_SIZE));
            if (dueIds.isEmpty()) {
                break;
            }
            for (var id : dueIds) {
                try {
                    if (service.expireDue(id, Instant.now())) {
                        expired++;
                    }
                } catch (RuntimeException ex) {
                    // Khong ghi du lieu nhay cam; hold loi se duoc quet lai lan sau.
                    log.warn("Reservation expiry failed for hold {}: {}", id, ex.getMessage());
                }
            }
            if (dueIds.size() < BATCH_SIZE) {
                break;
            }
        }
        if (expired > 0) {
            log.info("Expired {} inventory reservation(s)", expired);
        }
    }
}
