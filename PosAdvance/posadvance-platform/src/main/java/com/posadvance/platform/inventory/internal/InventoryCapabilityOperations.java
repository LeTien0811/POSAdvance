package com.posadvance.platform.inventory.internal;

import com.posadvance.platform.group.api.CapabilityOperations;
import com.posadvance.platform.group.api.GroupCapabilityApi.Capability;
import com.posadvance.platform.inventory.internal.domain.InventoryAvailability;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;
import com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

/**
 * CapabilityOperations của INVENTORY (DEC-03/DEC-09, BUG-002).
 *
 * <p>Readiness chỉ đúng khi branch Group/Merchant/Store thật đang active và
 * dữ liệu tồn trong scope không âm/không drift. Deactivate bị chặn khi còn
 * payment reservation active hoặc phiếu chuyển DRAFT/IN_TRANSIT trong các
 * Merchant active của Group. Không tạo readiness giả khi thiếu branch.</p>
 */
@Component
@RequiredArgsConstructor
public class InventoryCapabilityOperations implements CapabilityOperations {

    private final OrganizationBranchApi branches;
    private final MerchantQueryApi merchants;
    private final EntityManager entityManager;

    @Value("${inventory.reservation.payment-ttl-minutes:30}")
    private long paymentTtlMinutes;

    // --- Hàm phụ trợ ---

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }

    private boolean hasNegativeOrDriftBalance(String merchantId, String storeId) {
        String jpql = "select count(b) from InventoryBalance b where b.merchantId=:merchant "
                + (storeId == null ? "" : "and b.storeId=:store ")
                + "and (b.onHandQty<0 or b.averageUnitCost<0)";
        var query = entityManager.createQuery(jpql, Long.class).setParameter("merchant", merchantId);
        if (storeId != null) query.setParameter("store", storeId);
        if (query.getSingleResult() > 0) return true;
        String lotJpql = "select count(b) from LotBalance b where b.merchantId=:merchant "
                + (storeId == null ? "" : "and b.storeId=:store ")
                + "and (b.onHandQty<0 or b.reservedQty<0 or b.reservedQty>b.onHandQty)";
        var lotQuery = entityManager.createQuery(lotJpql, Long.class).setParameter("merchant", merchantId);
        if (storeId != null) lotQuery.setParameter("store", storeId);
        return lotQuery.getSingleResult() > 0;
    }

    private boolean hasObligations(List<String> merchantIds) {
        if (merchantIds.isEmpty()) return false;
        Instant cutoff = InventoryAvailability.activeCreatedAfter(
                Instant.now(), Duration.ofMinutes(paymentTtlMinutes));
        Long holds = entityManager.createQuery(
                        "select count(h) from InventoryHoldHeader h where h.merchantId in :merchants "
                                + "and h.status='HELD' and h.createdAt>:cutoff", Long.class)
                .setParameter("merchants", merchantIds)
                .setParameter("cutoff", cutoff)
                .getSingleResult();
        if (holds > 0) return true;
        Long transfers = entityManager.createQuery(
                        "select count(t) from StockTransfer t where t.merchantId in :merchants "
                                + "and t.status in :statuses",
                        Long.class)
                .setParameter("merchants", merchantIds)
                .setParameter("statuses", List.of(
                        com.posadvance.platform.inventory.internal.stock.enums.StockTransferStatus.DRAFT,
                        com.posadvance.platform.inventory.internal.stock.enums.StockTransferStatus.IN_TRANSIT))
                .getSingleResult();
        return transfers > 0;
    }

    // --- Nghiệp vụ chính ---

    @Override
    public Capability capability() {
        return Capability.INVENTORY;
    }

    @Override
    public java.util.Set<ReadinessScope> readinessScopes() {
        return java.util.Set.of(ReadinessScope.GROUP, ReadinessScope.MERCHANT, ReadinessScope.STORE);
    }

    @Override
    public boolean readyUnderLock(String groupId, String merchantId, String storeId) {
        if (blank(groupId)) return false;
        if (blank(merchantId)) {
            if (!blank(storeId)) return false;
            List<String> merchantIds = branches.findActiveMerchantIdsInGroup(groupId);
            if (merchantIds.isEmpty()) return false;
            return merchantIds.stream().noneMatch(mId -> hasNegativeOrDriftBalance(mId, null));
        }
        boolean branchMatches = merchants.findGroupId(merchantId)
                .filter(groupId::equals).isPresent()
                && branches.findActiveMerchantBranch(merchantId)
                .filter(branch -> groupId.equals(branch.groupId())).isPresent();
        if (!branchMatches) return false;
        if (storeId != null && !merchants.isStoreActive(merchantId, storeId)) return false;
        return !hasNegativeOrDriftBalance(merchantId, storeId);
    }

    @Override
    public boolean canDeactivateUnderLock(String groupId) {
        if (blank(groupId)) return false;
        List<String> merchantIds = branches.findActiveMerchantIdsInGroup(groupId);
        return !hasObligations(merchantIds);
    }
}
