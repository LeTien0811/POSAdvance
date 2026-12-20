package com.posadvance.platform.order.internal.cart;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

/**
 * Job don gio FROZEN het han (Dot 6, 6A-4a): moi phut quet gio qua
 * frozen_expires_at va release claim khuyen mai + hold ton dung mot
 * lan qua CartService.expireDueFrozen (moi gio mot transaction).
 * Availability khong phu thuoc job nay (hold da loc expiresAt khi
 * doc); job chi chot trang thai gio/claim.
 */
@Component
@RequiredArgsConstructor
@Slf4j
@ConditionalOnProperty(name = "order.cart.frozen-expiry-job.enabled",
        havingValue = "true", matchIfMissing = true)
class FrozenCartExpiryJob {

    private static final int BATCH_SIZE = 100;
    private static final int MAX_BATCHES_PER_RUN = 10;

    private final OrderCartRepository carts;
    private final CartService service;

    @Scheduled(fixedDelayString = "${order.cart.frozen-expiry-job.delay-ms:60000}",
            initialDelayString = "${order.cart.frozen-expiry-job.initial-delay-ms:30000}")
    void expireDueFrozenCarts() {
        int expired = 0;
        for (int batch = 0; batch < MAX_BATCHES_PER_RUN; batch++) {
            var dueIds = dueIds();
            if (dueIds.isEmpty()) {
                break;
            }
            for (var id : dueIds) {
                try {
                    if (service.expireDueFrozen(id)) {
                        expired++;
                    }
                } catch (RuntimeException ex) {
                    log.warn("Frozen cart expiry failed for cart {}: {}", id, ex.getMessage());
                }
            }
            if (dueIds.size() < BATCH_SIZE) {
                break;
            }
        }
        if (expired > 0) {
            log.info("Expired {} frozen cart(s)", expired);
        }
    }

    @Transactional(readOnly = true)
    java.util.List<java.util.UUID> dueIds() {
        return carts.findDueFrozenIds(Instant.now(), PageRequest.of(0, BATCH_SIZE));
    }
}
