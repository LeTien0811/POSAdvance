package com.posadvance.platform.accounting.internal;

import com.posadvance.platform.group.api.CapabilityOperations;
import com.posadvance.platform.group.api.GroupCapabilityApi.Capability;
import com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * CapabilityOperations ACCOUNTING (WP-06, DEC-GRAD-01): Accounting sở hữu
 * readiness và nghĩa vụ của mình, độc lập với FINANCE.
 *
 * Ready khi Merchant có hệ thống tài khoản (accounting_schema.chart_of_accounts)
 * và hồ sơ người nộp thuế đã phê duyệt còn hiệu lực
 * (accounting_schema.taxpayer_profile_versions, approval_status='APPROVED').
 * Không tạo readiness giả: thiếu một trong hai thì chưa sẵn sàng.
 *
 * Không tắt capability khi còn kỳ kế toán đang mở có bút toán nháp chưa ghi sổ
 * (journal_entries.status='DRAFT'), tránh mất dấu vết chứng từ nguồn.
 * Được gọi trong transaction giữ Group lock; chỉ đọc dữ liệu Accounting.
 */
@Component
public class AccountingCapabilityOperations implements CapabilityOperations {
    private final JdbcTemplate jdbc;
    private final OrganizationBranchApi branches;

    public AccountingCapabilityOperations(JdbcTemplate jdbc, OrganizationBranchApi branches) {
        this.jdbc = jdbc;
        this.branches = branches;
    }

    @Override
    public Capability capability() {
        return Capability.ACCOUNTING;
    }

    @Override
    public java.util.Set<ReadinessScope> readinessScopes() {
        return java.util.Set.of(ReadinessScope.GROUP, ReadinessScope.MERCHANT);
    }

    @Override
    public boolean readyUnderLock(String groupId, String merchantId, String storeId) {
        if (merchantId != null && !merchantId.isBlank()) {
            return merchantReady(merchantId);
        }
        if (groupId == null || groupId.isBlank()) {
            return false;
        }
        // Cấp Group Workspace: sẵn sàng khi có Merchant đang hoạt động đã đủ
        // hệ thống tài khoản và hồ sơ thuế đã phê duyệt.
        return branches.findActiveMerchantIdsInGroup(groupId).stream().anyMatch(this::merchantReady);
    }

    /** Readiness thật của một Merchant: COA tồn tại + tax profile APPROVED còn hiệu lực. */
    private boolean merchantReady(String merchantId) {
        Boolean ready = jdbc.queryForObject("""
                SELECT EXISTS (
                    SELECT 1 FROM accounting_schema.chart_of_accounts WHERE merchant_id = ?
                ) AND EXISTS (
                    SELECT 1 FROM accounting_schema.taxpayer_profile_versions
                    WHERE merchant_id = ? AND approval_status = 'APPROVED'
                      AND effective_from <= CURRENT_TIMESTAMP
                      AND (effective_to IS NULL OR effective_to >= CURRENT_TIMESTAMP)
                )
                """, Boolean.class, merchantId, merchantId);
        return Boolean.TRUE.equals(ready);
    }

    @Override
    public boolean canDeactivateUnderLock(String groupId) {
        // Mọi Merchant đang hoạt động trong Group phải hết bút toán nháp
        // trước khi tắt ACCOUNTING.
        return branches.findActiveMerchantIdsInGroup(groupId).stream()
                .noneMatch(this::hasDraftJournals);
    }

    /** Bút toán nháp chưa ghi sổ là nghĩa vụ kế toán còn mở. */
    public boolean hasDraftJournals(String merchantId) {
        Boolean exists = jdbc.queryForObject("""
                SELECT EXISTS (
                    SELECT 1 FROM accounting_schema.journal_entries
                    WHERE merchant_id = ? AND status = 'DRAFT'
                )
                """, Boolean.class, merchantId);
        return Boolean.TRUE.equals(exists);
    }
}
