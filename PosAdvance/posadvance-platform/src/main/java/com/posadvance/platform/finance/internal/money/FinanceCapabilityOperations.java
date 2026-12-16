package com.posadvance.platform.finance.internal.money;

import com.posadvance.platform.group.api.CapabilityOperations;
import com.posadvance.platform.group.api.GroupCapabilityApi.Capability;
import com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi;
import org.springframework.stereotype.Component;

/**
 * CapabilityOperations FINANCE (DEC-03/BUG-002): Finance sở hữu readiness và
 * nghĩa vụ của mình. Ready khi Merchant có ít nhất một MoneyAccount ACTIVE;
 * không tắt capability khi còn obligation mở hoặc mục đối soát chưa xử lý.
 * Được gọi trong transaction giữ Group lock; chỉ đọc dữ liệu Finance.
 */
@Component
public class FinanceCapabilityOperations implements CapabilityOperations {
    private final MoneyAccountRepository accounts;
    private final ObligationRepository obligations;
    private final ReconcileItemRepository reconcileItems;
    private final OrganizationBranchApi branches;

    public FinanceCapabilityOperations(MoneyAccountRepository accounts, ObligationRepository obligations,
                                       ReconcileItemRepository reconcileItems, OrganizationBranchApi branches) {
        this.accounts = accounts;
        this.obligations = obligations;
        this.reconcileItems = reconcileItems;
        this.branches = branches;
    }

    @Override
    public Capability capability() { return Capability.FINANCE; }

    @Override
    public java.util.Set<ReadinessScope> readinessScopes() {
        return java.util.Set.of(ReadinessScope.GROUP, ReadinessScope.MERCHANT, ReadinessScope.STORE);
    }

    @Override
    public boolean readyUnderLock(String groupId, String merchantId, String storeId) {
        if (merchantId != null && !merchantId.isBlank()) {
            return accounts.existsByMerchantIdAndStatus(merchantId, "ACTIVE");
        }
        if (groupId == null || groupId.isBlank()) {
            return false;
        }
        // Ở cấp Hệ thống kinh doanh (Group Workspace): kiểm tra xem có Đơn vị kinh doanh nào
        // đang hoạt động đã sở hữu ít nhất một MoneyAccount ACTIVE thật hay chưa.
        return branches.findActiveMerchantIdsInGroup(groupId).stream()
                .anyMatch(mId -> accounts.existsByMerchantIdAndStatus(mId, "ACTIVE"));
    }

    @Override
    public boolean canDeactivateUnderLock(String groupId) {
        // Mọi Merchant đang hoạt động trong Group đều phải hết nghĩa vụ mở
        // và mục đối soát trước khi tắt FINANCE (DEC-03).
        return branches.findActiveMerchantIdsInGroup(groupId).stream()
                .noneMatch(this::hasOpenObligations);
    }

    /** Kiểm tra nghĩa vụ còn mở của một Merchant trước khi tắt FINANCE. */
    public boolean hasOpenObligations(String merchantId) {
        return obligations.existsByMerchantIdAndStatusIn(merchantId, java.util.List.of("OPEN", "PARTIALLY_SETTLED"))
                || reconcileItems.existsByMerchantIdAndStatus(merchantId, "OPEN");
    }
}
