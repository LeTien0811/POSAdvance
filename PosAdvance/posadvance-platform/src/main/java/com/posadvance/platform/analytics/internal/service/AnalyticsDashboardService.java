package com.posadvance.platform.analytics.internal.service;

import com.posadvance.platform.analytics.internal.entity.DashboardView;
import com.posadvance.platform.analytics.internal.repository.DashboardCache;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.finance.api.FinanceApi;
import com.posadvance.platform.finance.api.dto.FinanceSummaryDto;
import com.posadvance.platform.finance.api.event.PaymentCompletedEvent;
import com.posadvance.platform.merchant.api.dto.StoreQueryDto;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.Clock;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;

@Slf4j
@Service
public class AnalyticsDashboardService {
    private static final int AGGREGATION_VERSION = 1;
    private static final int CACHE_POLICY_VERSION = 1;

    private final DashboardCache repository;
    private final MerchantQueryApi merchantApi;
    private final FinanceApi financeApi;
    private final MerchantQueryApi merchantQueryApi;
    private final Clock clock;
    private final Instant startedAt;

    private final ConcurrentHashMap<String, Lock> locks = new ConcurrentHashMap<>();

    @org.springframework.beans.factory.annotation.Autowired
    public AnalyticsDashboardService(DashboardCache cache, MerchantQueryApi merchants, FinanceApi finance, MerchantQueryApi stores) {
        this(cache,merchants,finance,stores,Clock.systemUTC());
    }
    public AnalyticsDashboardService(DashboardCache cache, MerchantQueryApi merchants, FinanceApi finance, MerchantQueryApi stores, Clock clock) {
        this.repository=cache;this.merchantApi=merchants;this.financeApi=finance;this.merchantQueryApi=stores;
        this.clock=clock;this.startedAt=clock.instant();
    }

    public DashboardView getDashboardSafe(String merchantId) {
        if (merchantId == null || merchantId.isBlank()) {
            return DashboardView.builder()
                    .merchantId("UNKNOWN")
                    .merchantName("N/A")
                    .availableBalance(BigDecimal.ZERO)
                    .totalTransactions(0L)
                    .lastUpdatedAt(Instant.now())
                    .build();
        }

        try {
            return repository.read(merchantId).filter(e -> trusted(merchantId,e)).map(DashboardCache.Entry::view)
                    .orElseGet(() -> fetchWithLock(merchantId));
        } catch (RuntimeException ex) {throw unavailable(ex);}
    }

    private boolean trusted(String merchantId, DashboardCache.Entry entry) {
        DashboardView view=entry.view();Instant now=clock.instant(),source=view.getSourceReadStartedAt(),updated=view.getLastUpdatedAt();
        return merchantId.equals(view.getMerchantId()) && entry.ttlSeconds()>0 && entry.ttlSeconds()<=DashboardCache.MAX_AGE_SECONDS
                && Integer.valueOf(AGGREGATION_VERSION).equals(view.getAggregationVersion())
                && Integer.valueOf(CACHE_POLICY_VERSION).equals(view.getCachePolicyVersion())
                && source!=null && updated!=null && !source.isBefore(startedAt)
                && !source.isAfter(now) && !updated.isAfter(now) && !updated.isBefore(source)
                && source.plusSeconds(DashboardCache.MAX_AGE_SECONDS).isAfter(now);
    }

    private DashboardView fetchWithLock(String merchantId) {
        log.info("Bắt đầu cơ chế Single-Flight Lock trên Redis cache miss cho merchant: {}", merchantId);
        Lock lock = locks.computeIfAbsent(merchantId, k -> new ReentrantLock());
        lock.lock();
        try {
            return rebuildLocked(merchantId, false);
        } finally {
            lock.unlock();
        }
    }

    public DashboardView rebuildFromSources(String merchantId) {
        Lock lock = locks.computeIfAbsent(merchantId, k -> new ReentrantLock());
        lock.lock();
        try {
            return rebuildLocked(merchantId, true);
        } catch (RuntimeException ex) {
            throw unavailable(ex);
        } finally {
            lock.unlock();
        }
    }

    private DashboardView rebuildLocked(String merchantId, boolean forced) {
        DashboardCache.Lease lease=repository.acquire(merchantId);
        try {
            if (!forced) {
                var hit=repository.read(merchantId).filter(e -> trusted(merchantId,e));
                if(hit.isPresent()) return hit.get().view();
            }
            return rebuildUnderLock(merchantId,lease);
        } finally {repository.release(lease);}
    }

    private BusinessException unavailable(RuntimeException ex) {
        log.warn("Dashboard reconciliation unavailable: {}",ex.getClass().getSimpleName());
        return new BusinessException("Dashboard tạm thời không thể đối soát; vui lòng thử lại",org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE);
    }

    private DashboardView rebuildUnderLock(String merchantId, DashboardCache.Lease lease) {
        if(merchantId==null || merchantId.isBlank()) throw new IllegalArgumentException("Merchant scope required");
        Instant sourceReadStartedAt=clock.instant();
        log.info("Redis cache rỗng hoặc cần tái dựng, truy vấn dữ liệu tài chính chuẩn cho merchant: {}", merchantId);

        // 1. Tên Merchant từ MerchantQueryApi
        String merchantName = "Đang cập nhật";
        try {
            if (merchantApi != null) {
                merchantName = merchantApi.getMerchantSummary(merchantId)
                        .map(m -> m.displayName() != null ? m.displayName() : "Merchant " + merchantId)
                        .orElse("Merchant " + merchantId);
            }
        } catch (Exception e) {
            log.warn("Không thể lấy merchantName từ MerchantQueryApi cho merchantId={}: {}", merchantId, e.getMessage());
        }

        // Historical successful receipts, not a cash/bank balance. Include closed
        // stores' history too; Finance's public summary contract is per store.
        BigDecimal availableBalance = BigDecimal.ZERO;
        long totalTransactions = 0L;
        var stores = merchantQueryApi.findStoresByMerchantId(merchantId);
        if (stores == null) {
            throw new IllegalStateException("Merchant store query returned no result");
        }
        var storeIds = new java.util.HashSet<String>();
        for (StoreQueryDto store : stores) {
            if (store == null || !merchantId.equals(store.merchantId())
                    || store.storeId() == null || store.storeId().isBlank()) {
                throw new IllegalStateException("Invalid merchant store scope");
            }
            if (!storeIds.add(store.storeId())) continue;
            FinanceSummaryDto summary = financeApi.getFinanceSummary(store.storeId());
            if (summary == null || summary.totalRevenue() == null) {
                throw new IllegalStateException("Finance store summary unavailable");
            }
            if(!store.storeId().equals(summary.storeOrMerchantId())) throw new IllegalStateException("Finance summary scope mismatch");
            availableBalance = availableBalance.add(summary.totalRevenue());
            totalTransactions = Math.addExact(totalTransactions, summary.transactionCount());
        }

        DashboardView view = DashboardView.builder()
                .merchantId(merchantId)
                .merchantName(merchantName)
                .availableBalance(availableBalance)
                .totalTransactions(totalTransactions)
                .aggregationVersion(AGGREGATION_VERSION)
                .lastUpdatedAt(clock.instant())
                .cachePolicyVersion(CACHE_POLICY_VERSION)
                .sourceReadStartedAt(sourceReadStartedAt)
                .build();

        log.info("Tái dựng hoàn tất, lưu DashboardView vào Redis cho merchant: {} (balance={}, txs={})",
                merchantId, availableBalance, totalTransactions);
        if(!trusted(merchantId,new DashboardCache.Entry(view,DashboardCache.MAX_AGE_SECONDS)))
            throw new IllegalStateException("Finance aggregation exceeded freshness deadline");
        return repository.publish(view,lease);
    }

    public void handlePaymentCompleted(PaymentCompletedEvent event) {
        if (event.storeId() == null || event.storeId().isBlank()) {
            throw new IllegalArgumentException("Payment event store is required");
        }
        StoreQueryDto store = merchantQueryApi.findStoreById(event.storeId())
                .orElseThrow(() -> new IllegalArgumentException("Payment event store not found"));
        if (store.merchantId() == null || store.merchantId().isBlank()
                || (event.merchantId() != null && !event.merchantId().isBlank()
                    && !store.merchantId().equals(event.merchantId()))) {
            throw new IllegalArgumentException("Payment event merchant does not own store");
        }
        // AFTER_COMMIT: rebuild committed totals rather than adding an event amount.
        // Repeated/out-of-order events cannot add the same receipt twice.
        rebuildFromSources(store.merchantId());
    }
}
