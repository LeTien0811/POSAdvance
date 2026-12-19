package com.posadvance.platform.group.internal.service;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.group.api.CapabilityOperations;
import com.posadvance.platform.group.api.CapabilityOperations.ReadinessScope;
import com.posadvance.platform.group.api.GroupCapabilityApi;
import com.posadvance.platform.group.api.GroupQueryApi;
import com.posadvance.platform.group.api.GroupWriteApi;
import com.posadvance.platform.group.internal.repository.GroupCapabilityPersistence;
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
    private final CapabilityProviderRegistry registry;
    private final GroupCapabilityPersistence persistence;

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void configureForSetup(String groupId, String memberId, String merchantId, String storeId,
            Set<Capability> selection) {
        groupWriter.requireCreatedForSetup(groupId, memberId);
        lockScope(groupId, merchantId, storeId);
        if (selection == null || selection.isEmpty()) throw conflict("GROUP_CAPABILITY_SELECTION_REQUIRED");
        // Giữ thứ tự khóa provider hiện hữu khi setup.
        var first = java.util.List.of(Capability.FINANCE, Capability.SALES, Capability.INVENTORY);
        var ordered = java.util.stream.Stream.concat(first.stream().filter(selection::contains),
                selection.stream().filter(code -> !first.contains(code)).sorted()).toList();
        for (Capability capability : ordered) {
            var owner = registry.requireProvider(capability);
            persistence.select(groupId, capability, memberId, true);
            if (!ready(owner, groupId, merchantId, storeId)) {
                // QA-FIX-01: FINANCE Selected nhưng chưa Enabled khi chưa có MoneyAccount
                // (prerequisite nghiệp vụ, remediation CONFIGURE_PAYMENT_ACCOUNT).
                // Chỉ hoãn khi provider hỗ trợ scope; scope/provider/integrity vẫn fail-closed.
                var scope = storeId != null ? ReadinessScope.STORE
                        : merchantId != null ? ReadinessScope.MERCHANT : ReadinessScope.GROUP;
                if (capability == Capability.FINANCE && owner.readinessScopes().contains(scope)) {
                    continue;
                }
                throw conflict("GROUP_CAPABILITY_NOT_READY");
            }
            setEnabled(groupId, capability, memberId, true);
        }
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void requireOperational(String groupId, String merchantId, String storeId, Capability capability) {
        lockScope(groupId, merchantId, storeId);
        var owner = registry.requireProvider(capability);
        if (!selected(groupId, capability) || !enabled(groupId, capability)
                || !ready(owner, groupId, merchantId, storeId)) {
            throw conflict("GROUP_CAPABILITY_UNAVAILABLE");
        }
    }

    boolean enabled(String groupId, Capability capability) {
        return persistence.enabled(groupId, capability);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void deactivate(String groupId, Capability capability, String memberId) {
        if (!"ACTIVE".equals(groups.lockById(groupId).status())) throw conflict("GROUP_INACTIVE");
        var owner = registry.requireProvider(capability);
        if (!enabled(groupId, capability)) return;
        if (!owner.canDeactivateUnderLock(groupId)) throw conflict("GROUP_CAPABILITY_OBLIGATIONS_PENDING");
        setEnabled(groupId, capability, memberId, false);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void activate(String groupId, String merchantId, String storeId, Capability capability, String memberId) {
        lockScope(groupId, merchantId, storeId);
        var owner = registry.requireProvider(capability);
        if (!selected(groupId, capability) || !ready(owner, groupId, merchantId, storeId)) {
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
        return resolveState(groupId, merchantId, storeId, capability, selected, enabled,
                registry.activeProvider(capability));
    }

    java.util.List<CapabilityState> selectionStates(String groupId, String merchantId, String storeId,
            java.util.List<Capability> selection) {
        lockScope(groupId, merchantId, storeId);
        var active = Set.copyOf(registry.activeCodes());
        var selected = Set.copyOf(selection);
        var enabled = persistence.enabledCodes(groupId);
        return java.util.stream.Stream.concat(active.stream(), selected.stream()).distinct().sorted()
                .map(code -> resolveState(groupId, merchantId, storeId, code, selected.contains(code),
                        enabled.contains(code), active.contains(code) ? registry.providerForActiveCode(code) : null))
                .toList();
    }

    private CapabilityState resolveState(String groupId, String merchantId, String storeId, Capability capability,
            boolean selected, boolean enabled, CapabilityOperations owner) {
        boolean readiness = ready(owner, groupId, merchantId, storeId);
        boolean effective = effective(selected, enabled, readiness, true);
        return new CapabilityState(capability, selected, enabled, readiness, effective,
                buildReadinessReason(capability, selected, enabled, readiness, owner != null),
                buildRemediationAction(capability, readiness));
    }

    private boolean ready(CapabilityOperations owner, String groupId, String merchantId, String storeId) {
        var scope = storeId != null ? ReadinessScope.STORE
                : merchantId != null ? ReadinessScope.MERCHANT : ReadinessScope.GROUP;
        return owner != null && owner.readinessScopes().contains(scope)
                && owner.readyUnderLock(groupId, merchantId, storeId);
    }

    private static String buildReadinessReason(
            Capability capability, boolean selected, boolean enabled, boolean readiness, boolean hasProvider) {
        if (!hasProvider) {
            return "Chưa có thành phần kiểm tra sẵn sàng cho chức năng này.";
        }
        return switch (capability.name()) {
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
            default -> readiness ? "Đã sẵn sàng." : "Chưa sẵn sàng.";
        };
    }

    private static String buildRemediationAction(Capability capability, boolean readiness) {
        if (readiness) return null;
        return switch (capability.name()) {
            case "SALES" -> "OPEN_MERCHANT_STORES";
            case "INVENTORY" -> "OPEN_INVENTORY";
            case "FINANCE" -> "CONFIGURE_PAYMENT_ACCOUNT";
            default -> null;
        };
    }

    /** Effective chỉ khi Selected + Enabled + Readiness và Group ACTIVE (DEC-03). */
    static boolean effective(boolean selected, boolean enabled, boolean readiness, boolean groupActive) {
        return selected && enabled && readiness && groupActive;
    }

    @Override
    @Transactional(readOnly = true)
    public java.util.Set<Capability> selectedCapabilities(String groupId) {
        if (groupId == null || groupId.isBlank()) {
            return java.util.Set.of();
        }
        return java.util.Set.copyOf(persistence.selected(groupId));
    }

    boolean selected(String groupId, Capability capability) {
        return persistence.selected(groupId, capability);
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

    private void setEnabled(String groupId, Capability capability, String memberId, boolean enabled) {
        persistence.setEnabled(groupId, capability, memberId, enabled);
    }

    private BusinessException conflict(String code) {
        return new BusinessException(code, HttpStatus.CONFLICT);
    }
}
