package com.posadvance.platform.loyalty.internal;

import com.posadvance.platform.authorization.api.AuthorizationApi;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.loyalty.api.LoyaltyApi;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Ledger điểm: mọi chuyển trạng thái là bút toán mới, retry idempotent theo
 * unique source+type.
 */
@Service
public class LoyaltyService implements LoyaltyApi {
    private final LoyaltyLedgerRepository repo;
    private final CurrentActorContextProvider actors;
    private final AuthorizationApi authorization;

    public LoyaltyService(LoyaltyLedgerRepository repo, CurrentActorContextProvider actors,
            AuthorizationApi authorization) {
        this.repo = repo;
        this.actors = actors;
        this.authorization = authorization;
    }

    /**
     * Mọi command/query đều kiểm actor hiện tại thuộc đúng Merchant và có
     * permission loyalty tương ứng qua AuthorizationApi (WorkingContext +
     * nhánh tổ chức), không tin merchantId caller truyền vào. Luồng nền
     * không có actor đã xác minh bị từ chối fail-closed; job hết hạn điểm
     * cần actor hệ thống theo contract riêng, không bypass tại đây.
     */
    private void requireLoyaltyAccess(String merchantId, String action) {
        var actor = actors.current();
        if (actor == null || merchantId == null || !merchantId.equals(actor.merchantId()))
            throw new BusinessException("LOYALTY_TENANT_DENIED", HttpStatus.FORBIDDEN);
        var decision = authorization.author(action, "MERCHANT", merchantId, actor.storeId(), actor.subject());
        if (decision == null || !decision.isAllowed() || !merchantId.equals(decision.merchantId()))
            throw new BusinessException("LOYALTY_PERMISSION_DENIED", HttpStatus.FORBIDDEN);
    }

    @Override
    @Transactional
    public void earnPending(String merchantId, UUID customerId, String sourceKey, long points,
            BigDecimal fairValuePerPoint, Instant expiresAt) {
        requireLoyaltyAccess(merchantId, "LOYALTY_OPERATION");
        if (points <= 0)
            throw new BusinessException("LOYALTY_POINTS_MUST_BE_POSITIVE", HttpStatus.BAD_REQUEST);
        if (repo.existsByMerchantIdAndSourceKeyAndEntryType(merchantId, sourceKey, "EARN_PENDING"))
            return;
        repo.save(new LoyaltyLedgerEntry(merchantId, customerId, sourceKey, "EARN_PENDING", points,
                fairValuePerPoint, expiresAt, null));
    }

    private LoyaltyLedgerEntry pendingOf(String merchantId, String sourceKey) {
        return repo.findByMerchantIdAndSourceKey(merchantId, sourceKey).stream()
                .filter(e -> e.getEntryType().equals("EARN_PENDING")).findFirst()
                .orElseThrow(() -> new BusinessException("LOYALTY_SOURCE_NOT_FOUND", HttpStatus.NOT_FOUND));
    }

    @Override
    @Transactional
    public void release(String merchantId, String sourceKey) {
        requireLoyaltyAccess(merchantId, "LOYALTY_OPERATION");
        if (repo.existsByMerchantIdAndSourceKeyAndEntryType(merchantId, sourceKey, "RELEASE"))
            return;
        if (repo.existsByMerchantIdAndSourceKeyAndEntryType(merchantId, sourceKey, "REVERSE"))
            throw new BusinessException("LOYALTY_ALREADY_REVERSED", HttpStatus.CONFLICT);
        var p = pendingOf(merchantId, sourceKey);
        repo.save(new LoyaltyLedgerEntry(merchantId, p.getCustomerId(), sourceKey, "RELEASE", p.getPoints(),
                p.getFairValuePerPoint(), p.getExpiresAt(), null));
    }

    @Override
    @Transactional
    public void reverse(String merchantId, String sourceKey, String reason) {
        requireLoyaltyAccess(merchantId, "LOYALTY_OPERATION");
        if (repo.existsByMerchantIdAndSourceKeyAndEntryType(merchantId, sourceKey, "REVERSE"))
            return;
        var p = pendingOf(merchantId, sourceKey);
        repo.save(new LoyaltyLedgerEntry(merchantId, p.getCustomerId(), sourceKey, "REVERSE", p.getPoints(),
                p.getFairValuePerPoint(), null, reason));
    }

    @Override
    @Transactional
    public long expireDue(String merchantId, UUID customerId, Instant now) {
        requireLoyaltyAccess(merchantId, "LOYALTY_OPERATION");
        long expired = 0;
        for (var e : repo.findByMerchantIdAndCustomerId(merchantId, customerId)) {
            if (e.getEntryType().equals("RELEASE") && e.getExpiresAt() != null && e.getExpiresAt().isBefore(now)) {
                // sourceKey của EXPIRE suy từ entry release để idempotent theo lô
                String key = "expire:" + e.getCustomerId() + ":" + e.getExpiresAt();
                if (!repo.existsByMerchantIdAndSourceKeyAndEntryType(merchantId, key, "EXPIRE")) {
                    repo.save(new LoyaltyLedgerEntry(merchantId, customerId, key, "EXPIRE", e.getPoints(),
                            e.getFairValuePerPoint(), null, "EXPIRED"));
                    expired += e.getPoints();
                }
            }
        }
        return expired;
    }

    @Override
    @Transactional(readOnly = true)
    public Balance balance(String merchantId, UUID customerId) {
        requireLoyaltyAccess(merchantId, "LOYALTY_DIRECTORY");
        // Gom theo nguồn: reverse hủy toàn bộ lô dù đang pending hay đã release.
        var bySource = new java.util.HashMap<String, java.util.List<LoyaltyLedgerEntry>>();
        long expiredOrRedeemed = 0;
        for (var e : repo.findByMerchantIdAndCustomerId(merchantId, customerId)) {
            if (e.getEntryType().equals("EXPIRE") || e.getEntryType().equals("REDEEM"))
                expiredOrRedeemed += e.getPoints();
            else
                bySource.computeIfAbsent(e.getSourceKeyForBalance(), k -> new java.util.ArrayList<>()).add(e);
        }
        long pending = 0, available = 0;
        BigDecimal fair = BigDecimal.ZERO;
        for (var entries : bySource.values()) {
            boolean reversed = entries.stream().anyMatch(e -> e.getEntryType().equals("REVERSE"));
            if (reversed)
                continue;
            var earn = entries.stream().filter(e -> e.getEntryType().equals("EARN_PENDING")).findFirst();
            if (earn.isEmpty())
                continue;
            boolean released = entries.stream().anyMatch(e -> e.getEntryType().equals("RELEASE"));
            if (released) {
                available += earn.get().getPoints();
                if (earn.get().getFairValuePerPoint() != null)
                    fair = fair.add(earn.get().getFairValuePerPoint()
                            .multiply(BigDecimal.valueOf(earn.get().getPoints())));
            } else
                pending += earn.get().getPoints();
        }
        available = Math.max(available - expiredOrRedeemed, 0);
        return new Balance(pending, available, fair);
    }
}
