package com.posadvance.platform.analytics.internal.repository;

import com.posadvance.platform.analytics.internal.entity.DashboardView;
import java.util.Optional;

/** Cache-only SPI. Lease ownership is checked atomically with publishing, not just before it. */
public interface DashboardCache {
    long MAX_AGE_SECONDS = 60;
    record Entry(DashboardView view, long ttlSeconds) {}
    record Lease(String merchantId, String token) {}
    Optional<Entry> read(String merchantId);
    Lease acquire(String merchantId);
    DashboardView publish(DashboardView view, Lease lease);
    void release(Lease lease);
}
