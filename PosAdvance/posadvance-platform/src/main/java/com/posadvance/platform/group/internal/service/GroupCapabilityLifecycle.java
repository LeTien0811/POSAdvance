package com.posadvance.platform.group.internal.service;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.group.api.CapabilityOperations;
import com.posadvance.platform.group.api.GroupCapabilityApi;
import com.posadvance.platform.group.api.GroupQueryApi;
import com.posadvance.platform.group.api.GroupWriteApi;
import com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi;
import java.util.Objects;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class GroupCapabilityLifecycle implements GroupCapabilityApi {
    private final GroupWriteApi groupWriter;
    private final GroupQueryApi groups;
    private final OrganizationBranchApi branches;
    private final CapabilityProviderRegistry providers;
    private final GroupCapabilityPersistence persistence;

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void configureForSetup(String groupId, String memberId, String merchantId, String storeId,
            Set<Capability> selection) {
        groupWriter.requireCreatedForSetup(groupId, memberId);
        lockScope(groupId, merchantId, storeId);
        if (selection == null || selection.isEmpty()) throw conflict("GROUP_CAPABILITY_SELECTION_REQUIRED");
        for (Capability capability : selection.stream().sorted(java.util.Comparator.comparing(Capability::code)).toList()) {
            requireActiveDefinition(capability);
            persistence.insertSelection(groupId, capability, memberId);
            // DEC-03/BUG-002: mọi capability đã chọn phải có đúng một provider
            // sở hữu và readiness thật; thiếu provider không được bỏ qua lặng lẽ
            // vì setup sẽ báo thành công với chức năng không vận hành được.
            var owner = providers.requireOwner(capability);
            if (!owner.readyUnderLock(groupId, merchantId, storeId)) {
                throw conflict("GROUP_CAPABILITY_NOT_READY");
            }
            persistence.setEnabled(groupId, capability, memberId, true);
        }
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void requireOperational(String groupId, String merchantId, String storeId, Capability capability) {
        lockScope(groupId, merchantId, storeId);
        requireActiveDefinition(capability);
        var owner = providers.requireOwner(capability);
        if (!selected(groupId, capability) || !enabled(groupId, capability)
                || !owner.readyUnderLock(groupId, merchantId, storeId)) {
            throw conflict("GROUP_CAPABILITY_UNAVAILABLE");
        }
    }

    boolean enabled(String groupId, Capability capability) {
        return persistence.isEnabled(groupId, capability);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void deactivate(String groupId, Capability capability, String memberId) {
        if (!"ACTIVE".equals(groups.lockById(groupId).status())) throw conflict("GROUP_INACTIVE");
        if (!enabled(groupId, capability)) return;
        var owner = providers.requireOwner(capability);
        if (!owner.canDeactivateUnderLock(groupId)) throw conflict("GROUP_CAPABILITY_OBLIGATIONS_PENDING");
        persistence.setEnabled(groupId, capability, memberId, false);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void activate(String groupId, String merchantId, String storeId, Capability capability, String memberId) {
        lockScope(groupId, merchantId, storeId);
        requireActiveDefinition(capability);
        var owner = providers.requireOwner(capability);
        if (!selected(groupId, capability) || !owner.readyUnderLock(groupId, merchantId, storeId)) {
            throw conflict("GROUP_CAPABILITY_NOT_READY");
        }
        if (!enabled(groupId, capability)) persistence.setEnabled(groupId, capability, memberId, true);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public CapabilityState state(String groupId, String merchantId, String storeId, Capability capability) {
        lockScope(groupId, merchantId, storeId);
        boolean selected = selected(groupId, capability);
        boolean enabled = enabled(groupId, capability);
        // Snapshot đọc: provider thiếu => readiness/effective false, không bịa readiness;
        // duplicate vẫn fail-closed trong owner(). Đường ghi dùng requireOwner().
        var owner = providers.owner(capability);
        boolean definitionActive = persistence.definitionActive(capability);
        boolean readiness = definitionActive && owner != null && owner.readyUnderLock(groupId, merchantId, storeId);
        boolean effective = effective(selected, enabled, readiness, true);
        return new CapabilityState(capability, selected, enabled, readiness, effective,
                buildReadinessReason(capability, selected, enabled, readiness, owner != null, definitionActive),
                buildRemediationAction(capability, readiness));
    }

    private static String buildReadinessReason(
            Capability capability, boolean selected, boolean enabled, boolean readiness, boolean hasProvider,
            boolean definitionActive) {
        if (!definitionActive) {
            return "Chức năng này chưa được kích hoạt trong danh mục hệ thống.";
        }
        if (!hasProvider) {
            return "Chưa có thành phần kiểm tra sẵn sàng cho chức năng này.";
        }
        return switch (capability.code()) {
            case "SALES" -> readiness
                    ? (selected && enabled
                            ? "Đang hoạt động — Hệ thống bán hàng và điểm kinh doanh đã sẵn sàng."
                            : "Điểm kinh doanh đã sẵn sàng để kích hoạt chức năng Bán hàng.")
                    : "Chưa có điểm kinh doanh (Store) đang hoạt động trong hệ thống.";
            case "INVENTORY" -> readiness
                    ? (selected && enabled
                            ? "Đang hoạt động — Chi nhánh và dữ liệu tồn kho hợp lệ."
                            : "Chi nhánh và dữ liệu kho đã sẵn sàng để kích hoạt.")
                    : "Chưa đủ điều kiện sẵn sàng kho (cần kiểm tra chi nhánh hoạt động hoặc số dư tồn kho).";
            case "FINANCE" -> readiness
                    ? (selected && enabled
                            ? "Đang hoạt động — Đã liên kết tài khoản tiền/quỹ đang hoạt động."
                            : "Đã có tài khoản tiền đang hoạt động, sẵn sàng kích hoạt Thu chi.")
                    : "Chưa có tài khoản tiền hoặc tài khoản ngân hàng đang hoạt động (MoneyAccount). Hãy thiết lập trong Đơn vị kinh doanh trước khi bật Thu chi.";
            default -> readiness ? "Đang hoạt động." : "Chức năng chưa sẵn sàng để kích hoạt.";
        };
    }

    private static String buildRemediationAction(Capability capability, boolean readiness) {
        if (readiness) return null;
        return switch (capability.code()) {
            case "SALES" -> "OPEN_MERCHANT_STORES";
            case "INVENTORY" -> "OPEN_INVENTORY";
            case "FINANCE" -> "CONFIGURE_PAYMENT_ACCOUNT";
        };
    }

    /** Effective chỉ khi Selected + Enabled + Readiness và Group ACTIVE (DEC-03). */
    static boolean effective(boolean selected, boolean enabled, boolean readiness, boolean groupActive) {
        return selected && enabled && readiness && groupActive;
    }

    boolean selected(String groupId, Capability capability) {
        return persistence.isSelected(groupId, capability);
    }

    /** Capability ngoài catalogue hoặc đã inactive không được vận hành/kích hoạt. */
    private void requireActiveDefinition(Capability capability) {
        if (!persistence.definitionActive(capability)) throw conflict("GROUP_CAPABILITY_INACTIVE");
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

    private BusinessException conflict(String code) {
        return new BusinessException(code, HttpStatus.CONFLICT);
    }
}
