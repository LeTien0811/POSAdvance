package com.posadvance.platform.group.internal.service;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.group.api.CapabilityOperations;
import com.posadvance.platform.group.api.GroupCapabilityApi;
import com.posadvance.platform.group.api.GroupQueryApi;
import com.posadvance.platform.group.api.GroupWriteApi;
import com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class GroupCapabilityLifecycle implements GroupCapabilityApi {
    private final GroupWriteApi groupWriter;
    private final GroupQueryApi groups;
    private final OrganizationBranchApi branches;
    private final ObjectProvider<CapabilityOperations> operations;
    private final JdbcTemplate jdbc;

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void configureForSetup(String groupId, String memberId, String merchantId, String storeId,
            Set<Capability> selection) {
        groupWriter.requireCreatedForSetup(groupId, memberId);
        lockScope(groupId, merchantId, storeId);
        if (selection == null || selection.isEmpty()) throw conflict("GROUP_CAPABILITY_SELECTION_REQUIRED");
        for (Capability capability : Capability.values()) {
            if (!selection.contains(capability)) continue;
            jdbc.update("INSERT INTO group_schema.capability_selection (group_id, capability) VALUES (?, ?)",
                    groupId, capability.name());
            jdbc.update("""
                    INSERT INTO group_schema.capability_selection_audit
                        (audit_id, group_id, capability, selected, changed_by)
                    VALUES (?, ?, ?, true, ?)
                    """, UUID.randomUUID(), groupId, capability.name(), memberId);
            // DEC-03/BUG-002: mọi capability đã chọn phải có đúng một provider
            // sở hữu và readiness thật; thiếu provider không được bỏ qua lặng lẽ
            // vì setup sẽ báo thành công với chức năng không vận hành được.
            var owner = requireOwner(capability);
            if (!owner.readyUnderLock(groupId, merchantId, storeId)) {
                throw conflict("GROUP_CAPABILITY_NOT_READY");
            }
            setEnabled(groupId, capability, memberId, true);
        }
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void requireOperational(String groupId, String merchantId, String storeId, Capability capability) {
        lockScope(groupId, merchantId, storeId);
        var owner = requireOwner(capability);
        if (!selected(groupId, capability) || !enabled(groupId, capability)
                || !owner.readyUnderLock(groupId, merchantId, storeId)) {
            throw conflict("GROUP_CAPABILITY_UNAVAILABLE");
        }
    }

    boolean enabled(String groupId, Capability capability) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (
                    SELECT 1 FROM group_schema.capability_configuration
                    WHERE group_id = ? AND capability = ? AND enabled
                )
                """, Boolean.class, groupId, capability.name()));
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void deactivate(String groupId, Capability capability, String memberId) {
        if (!"ACTIVE".equals(groups.lockById(groupId).status())) throw conflict("GROUP_INACTIVE");
        if (!enabled(groupId, capability)) return;
        var owner = requireOwner(capability);
        if (!owner.canDeactivateUnderLock(groupId)) throw conflict("GROUP_CAPABILITY_OBLIGATIONS_PENDING");
        setEnabled(groupId, capability, memberId, false);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void activate(String groupId, String merchantId, String storeId, Capability capability, String memberId) {
        lockScope(groupId, merchantId, storeId);
        var owner = requireOwner(capability);
        if (!selected(groupId, capability) || !owner.readyUnderLock(groupId, merchantId, storeId)) {
            throw conflict("GROUP_CAPABILITY_NOT_READY");
        }
        if (!enabled(groupId, capability)) setEnabled(groupId, capability, memberId, true);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public CapabilityState state(String groupId, String merchantId, String storeId, Capability capability) {
        lockScope(groupId, merchantId, storeId);
        boolean selected = selected(groupId, capability);
        boolean enabled = enabled(groupId, capability);
        // Snapshot đọc: provider thiếu => readiness/effective false, không bịa readiness;
        // duplicate vẫn fail-closed trong owner(). Đường ghi dùng requireOwner().
        var owner = owner(capability);
        boolean readiness = owner != null && owner.readyUnderLock(groupId, merchantId, storeId);
        boolean effective = effective(selected, enabled, readiness, true);
        return new CapabilityState(capability, selected, enabled, readiness, effective,
                buildReadinessReason(capability, selected, enabled, readiness, owner != null),
                buildRemediationAction(capability, readiness));
    }

    private static String buildReadinessReason(
            Capability capability, boolean selected, boolean enabled, boolean readiness, boolean hasProvider) {
        if (!hasProvider) {
            return "Chưa có thành phần kiểm tra sẵn sàng cho chức năng này.";
        }
        return switch (capability) {
            case SALES -> readiness
                    ? (selected && enabled
                            ? "Đang hoạt động — Hệ thống bán hàng và điểm kinh doanh đã sẵn sàng."
                            : "Điểm kinh doanh đã sẵn sàng để kích hoạt chức năng Bán hàng.")
                    : "Chưa có điểm kinh doanh (Store) đang hoạt động trong hệ thống.";
            case INVENTORY -> readiness
                    ? (selected && enabled
                            ? "Đang hoạt động — Chi nhánh và dữ liệu tồn kho hợp lệ."
                            : "Chi nhánh và dữ liệu kho đã sẵn sàng để kích hoạt.")
                    : "Chưa đủ điều kiện sẵn sàng kho (cần kiểm tra chi nhánh hoạt động hoặc số dư tồn kho).";
            case FINANCE -> readiness
                    ? (selected && enabled
                            ? "Đang hoạt động — Đã liên kết tài khoản tiền/quỹ đang hoạt động."
                            : "Đã có tài khoản tiền đang hoạt động, sẵn sàng kích hoạt Thu chi.")
                    : "Chưa có tài khoản tiền hoặc tài khoản ngân hàng đang hoạt động (MoneyAccount). Hãy thiết lập trong Đơn vị kinh doanh trước khi bật Thu chi.";
        };
    }

    private static String buildRemediationAction(Capability capability, boolean readiness) {
        if (readiness) return null;
        return switch (capability) {
            case SALES -> "OPEN_MERCHANT_STORES";
            case INVENTORY -> "OPEN_INVENTORY";
            case FINANCE -> "CONFIGURE_PAYMENT_ACCOUNT";
        };
    }

    /** Effective chỉ khi Selected + Enabled + Readiness và Group ACTIVE (DEC-03). */
    static boolean effective(boolean selected, boolean enabled, boolean readiness, boolean groupActive) {
        return selected && enabled && readiness && groupActive;
    }

    boolean selected(String groupId, Capability capability) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM group_schema.capability_selection WHERE group_id = ? AND capability = ?)
                """, Boolean.class, groupId, capability.name()));
    }

    /** Provider thiếu là lỗi cấu hình rõ ràng, không bypass; duplicate cũng fail-closed. */
    private CapabilityOperations requireOwner(Capability capability) {
        var owner = owner(capability);
        if (owner == null) throw conflict("GROUP_CAPABILITY_PROVIDER_MISSING");
        return owner;
    }

    private void lockScope(String groupId, String merchantId, String storeId) {
        if (groupId == null || !"ACTIVE".equals(groups.lockById(groupId).status())) throw conflict("GROUP_INACTIVE");
        if (merchantId == null) {
            if (storeId != null) throw conflict("GROUP_CAPABILITY_SCOPE_INVALID");
            return;
        }
        var branch = storeId == null ? branches.findActiveMerchantBranch(merchantId) : branches.findActiveStoreBranch(storeId);
        if (branch.filter(row -> Objects.equals(groupId, row.groupId())
                && Objects.equals(merchantId, row.merchantId())).isEmpty()) throw conflict("GROUP_CAPABILITY_SCOPE_INVALID");
    }

    private CapabilityOperations owner(Capability capability) {
        var matches = operations.stream().filter(item -> item.capability() == capability).limit(2).toList();
        if (matches.size() > 1) throw conflict("GROUP_CAPABILITY_OWNER_AMBIGUOUS");
        return matches.isEmpty() ? null : matches.getFirst();
    }

    private void setEnabled(String groupId, Capability capability, String memberId, boolean enabled) {
        jdbc.update("""
                INSERT INTO group_schema.capability_configuration (group_id, capability, enabled)
                VALUES (?, ?, ?)
                ON CONFLICT (group_id, capability) DO UPDATE SET enabled = EXCLUDED.enabled
                """, groupId, capability.name(), enabled);
        jdbc.update("""
                INSERT INTO group_schema.capability_configuration_audit
                    (audit_id, group_id, capability, enabled, changed_by)
                VALUES (?, ?, ?, ?, ?)
                """, UUID.randomUUID(), groupId, capability.name(), enabled, memberId);
    }

    private BusinessException conflict(String code) {
        return new BusinessException(code, HttpStatus.CONFLICT);
    }
}
