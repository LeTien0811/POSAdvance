package com.posadvance.platform.store.internal.service;

import com.posadvance.platform.authorization.api.AuthorizationApi;
import com.posadvance.platform.authorization.api.workspace.WorkspaceAccessApi;
import com.posadvance.platform.authorization.api.workspace.WorkspaceContextHeaders;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.context.MembershipDomain;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.security.SecurityUtils;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;
import com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi;
import com.posadvance.platform.merchant.api.merchant.MerchantStoreAssignmentApi;
import com.posadvance.platform.merchant.api.merchant.MerchantStoreAssignmentApi.Binding;
import com.posadvance.platform.store.api.StoreWriteApi;
import com.posadvance.platform.store.api.dto.*;
import com.posadvance.platform.store.internal.entity.Store;
import com.posadvance.platform.store.internal.entity.StoreConfiguration;
import com.posadvance.platform.store.internal.entity.StoreRepository;
import com.posadvance.platform.store.internal.repository.StoreConfigurationRepository;
import com.posadvance.platform.store.internal.utils.StoreUtils;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Map;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class StoreWriteApiImpl implements StoreWriteApi {
    private final MerchantQueryApi merchants;
    private final MerchantStoreAssignmentApi bindings;
    private final WorkspaceAccessApi access;
    private final StoreRepository stores;
    private final StoreConfigurationRepository configurations;
    private final StoreAuditApi audit;
    private final EntityManager entityManager;
    private final org.springframework.beans.factory.ObjectProvider<com.posadvance.platform.membership.api.working.MemberWorkingBootstrapApi> bootstrap;

    private final CurrentActorContextProvider actors;
    private final AuthorizationApi authorization;
    private final OrganizationBranchApi branches;

    private BusinessException denied() {
        return new BusinessException("STORE_ACCESS_DENIED", HttpStatus.FORBIDDEN);
    }

    private String required(String value, String code) {
        if (value == null || value.isBlank()) {
            throw new BusinessException(code, HttpStatus.BAD_REQUEST);
        }
        String result = value.trim();
        if (result.length() > 255) {
            throw new BusinessException(code, HttpStatus.BAD_REQUEST);
        }
        return result;
    }

    private String validatedTimeZone(String value) {
        if (value == null || value.isBlank())
            return null;
        try {
            return ZoneId.of(value.trim()).getId();
        } catch (java.time.DateTimeException ex) {
            throw new BusinessException("Múi giờ Store không hợp lệ", HttpStatus.BAD_REQUEST);
        }
    }

    private String validatedPhone(String value) {
        String phone = required(value, "STORE_PHONE_REQUIRED");
        if (!phone.matches("\\d{10}")) {
            throw new BusinessException("STORE_PHONE_INVALID", HttpStatus.BAD_REQUEST);
        }
        return phone;
    }

    private StoreSummaryDto summary(Store store, StoreConfiguration config) {
        return StoreUtils.mapToResponse(store.getStoreId(), store.getStoreName(), store.getStoreAddress(),
                store.getStorePhone(), store.getStoreType(), store.getStatus(), config.getReceiptHeader(),
                config.getReceiptFooter(), store.getTimeZoneId(), config.getInventoryTrackingMode(),
                store.getStoreVersion(), null, null, store.getCreatedAt(), store.getUpdatedAt());
    }

    private Map<String, Object> auditState(Store store, Binding binding) {
        return Map.of("status", store.getStatus(), "storeVersion", store.getStoreVersion(),
                "bindingId", binding.assignmentId(), "bindingVersion", binding.version());
    }

    private void appendAudit(Store store, Binding binding, String memberId, MembershipDomain domain,
            String action, Map<String, Object> before) {
        var entry = new StoreAuditApi.Entry();
        entry.setStoreId(store.getStoreId());
        entry.setMerchantIdAtAction(binding.merchantId());
        entry.setActorDomain(domain.name());
        entry.setActorMembershipId(memberId);
        entry.setAction(action);
        entry.setResourceType("STORE");
        entry.setResourceId(store.getStoreId());
        entry.setBeforeData(before);
        entry.setAfterData(auditState(store, binding));
        entry.setOccurredAt(Instant.now());
        audit.append(entry);
    }

    private void requireDistinctProfile(String merchantId, String excludedStoreId, String name, String address) {
        List<String> ids = new ArrayList<>();
        for (Binding binding : bindings.findActiveAssignmentsForMerchant(merchantId)) {
            if (!binding.storeId().equals(excludedStoreId))
                ids.add(binding.storeId());
        }
        if (!ids.isEmpty() && stores.existsByStoreIdInAndStoreNameAndStoreAddress(ids, name, address)) {
            throw new BusinessException("Cửa hàng có tên và địa chỉ này đã tồn tại", HttpStatus.CONFLICT);
        }
    }

    private static final SecureRandom CODE_RANDOM = new SecureRandom();
    private static final char[] CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789".toCharArray();

    private String generateUniqueInitialStoreCode() {
        for (int attempt = 0; attempt < 16; attempt++) {
            StringBuilder sb = new StringBuilder("ST-");
            for (int i = 0; i < 8; i++) {
                sb.append(CODE_ALPHABET[CODE_RANDOM.nextInt(CODE_ALPHABET.length)]);
            }
            String candidate = sb.toString();
            if (!stores.existsByStoreCodeIgnoreCase(candidate)) {
                return candidate;
            }
        }
        return "ST-" + UUID.randomUUID().toString().replace("-", "").substring(0, 10).toUpperCase(java.util.Locale.ROOT);
    }

    private StoreSummaryDto create(StoreCreateRequest request, String merchantId, String creatorAssignmentId,
            String actorMemberId, MembershipDomain actorDomain, boolean initial) {
        if (request == null)
            throw new BusinessException("STORE_REQUIRED", HttpStatus.BAD_REQUEST);
        String code = (initial && (request.getStoreCode() == null || request.getStoreCode().isBlank()))
                ? generateUniqueInitialStoreCode()
                : required(request.getStoreCode(), "STORE_CODE_REQUIRED");
        String name = required(request.getStoreName(), "STORE_NAME_REQUIRED");
        String address = initial && (request.getStoreAddress() == null || request.getStoreAddress().isBlank())
                ? null : required(request.getStoreAddress(), "STORE_ADDRESS_REQUIRED");
        String phone = initial && (request.getStorePhone() == null || request.getStorePhone().isBlank())
                ? null : validatedPhone(request.getStorePhone());
        String type = (initial && (request.getStoreType() == null || request.getStoreType().isBlank()))
                ? "PHYSICAL_STORE"
                : required(request.getStoreType(), "STORE_TYPE_REQUIRED");
        requireDistinctProfile(merchantId, null, name, address);
        var mode = request.getInventoryTrackingMode();
        if (mode == null)
            mode = InventoryTrackingMode.TRACKED;
        Store store = stores.saveAndFlush(Store.builder().storeId(UUID.randomUUID().toString())
                .storeCode(code).storeName(name).storeAddress(address).storePhone(phone).storeType(type)
                .timeZoneId(validatedTimeZone(request.getTimeZoneId())).status(StoreStatus.ACTIVE.name())
                .storeVersion(1L).createdBy(creatorAssignmentId).build());
        StoreConfiguration config = configurations.saveAndFlush(StoreConfiguration.builder().storeId(store.getStoreId())
                .inventoryTrackingMode(mode.name()).receiptHeader(request.getReceiptHeader())
                .receiptFooter(request.getReceiptFooter()).updatedBy(actorMemberId)
                .updatedByDomain(actorDomain.name()).build());
        StoreCreationEvidence.record(store.getStoreId(), creatorAssignmentId);
        Binding binding;
        if (initial) {
            binding = bindings.createInitialAssignment(merchantId, store.getStoreId(), creatorAssignmentId);
        } else {
            binding = bindings.createAssignment(merchantId, store.getStoreId(), actorMemberId);
        }
        appendAudit(store, binding, actorMemberId, actorDomain, "CREATE_STORE", null);
        return summary(store, config);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public StoreSummaryDto createInitialStore(StoreCreateRequest request, String merchantId, String ownerAssignmentId) {
        if (merchantId == null || ownerAssignmentId == null)
            throw denied();
        // Bootstrap chưa có CurrentActorContext; API binding xác minh owner theo JWT và
        // khóa phân công.
        merchants.lockActiveMerchant(merchantId);
        var owner = bootstrap.getObject().requireBootstrapOwner(merchantId, ownerAssignmentId);
        return create(request, merchantId, ownerAssignmentId, owner.memberId(),
                MembershipDomain.valueOf(owner.scope()), true);
    }

    @Override
    @Transactional
    public StoreSummaryDto createStore(StoreCreateRequest request, String merchantId, String memberId) {
        CurrentActorContext actor = access.lockWrite("STORE_MANAGEMENT", merchantId, memberId, null);
        if (actor.workingId() == null || actor.membershipDomain() == null)
            throw denied();
        merchants.lockActiveMerchant(merchantId);
        return create(request, merchantId, actor.workingId(), memberId, actor.membershipDomain(), false);
    }

    /**
     * DEC-04/05: CLOSED là trạng thái terminal ở V1 — không mở lại Store đã đóng,
     * kể cả khi Merchant/Group được khôi phục; khóa độc lập không tự xóa lẫn nhau.
     * Chuyển cùng trạng thái được xử lý idempotent trước khi gọi helper này.
     */
    static void requireTransitionAllowed(String currentStatus, StoreStatus next) {
        if (StoreStatus.CLOSED.name().equals(currentStatus) && next != StoreStatus.CLOSED) {
            throw new BusinessException("STORE_CLOSED_TERMINAL", HttpStatus.CONFLICT);
        }
    }

    private Store lockStore(String storeId) {
        Store store = stores.lockById(storeId)
                .orElseThrow(() -> new BusinessException("STORE_NOT_FOUND", HttpStatus.NOT_FOUND));
        entityManager.refresh(store, LockModeType.PESSIMISTIC_WRITE);
        return store;
    }

    private StoreConfiguration lockConfiguration(String storeId) {
        StoreConfiguration config = configurations.lockLatestByStoreId(storeId)
                .orElseThrow(() -> new BusinessException("STORE_HAVENT_CONFIG", HttpStatus.CONFLICT));
        entityManager.refresh(config, LockModeType.PESSIMISTIC_WRITE);
        return config;
    }

    @Override
    @Transactional
    public StoreSummaryDto updateProfile(String storeId, StoreUpdateRequest request, String merchantId,
            String memberId) {
        CurrentActorContext actor = access.lockWrite("STORE_MANAGEMENT", merchantId, memberId, storeId);
        if (request == null)
            throw new BusinessException("STORE_REQUIRED", HttpStatus.BAD_REQUEST);
        merchants.lockActiveMerchant(merchantId);
        Binding binding = bindings.lockActiveBinding(merchantId, storeId);
        Store store = lockStore(storeId);
        if (!StoreStatus.ACTIVE.name().equals(store.getStatus())) {
            throw new BusinessException("STORE_INACTIVE", HttpStatus.CONFLICT);
        }
        StoreConfiguration config = lockConfiguration(storeId);
        Map<String, Object> before = auditState(store, binding);
        String timezone = validatedTimeZone(request.getTimeZoneId());
        if (timezone != null && store.getTimeZoneId() != null && !store.getTimeZoneId().equals(timezone)) {
            throw new BusinessException("Đổi múi giờ Store cần quy trình cutover", HttpStatus.CONFLICT);
        }
        String name = required(request.getStoreName(), "STORE_NAME_REQUIRED");
        String address = required(request.getStoreAddress(), "STORE_ADDRESS_REQUIRED");
        requireDistinctProfile(merchantId, storeId, name, address);
        store.setStoreName(name);
        store.setStoreAddress(address);
        store.setStorePhone(validatedPhone(request.getStorePhone()));
        store.setStoreType(required(request.getStoreType(), "STORE_TYPE_REQUIRED"));
        if (timezone != null)
            store.setTimeZoneId(timezone);
        store.setStoreVersion(Math.incrementExact(store.getStoreVersion()));
        config.setReceiptHeader(request.getReceiptHeader());
        config.setReceiptFooter(request.getReceiptFooter());
        if (request.getInventoryTrackingMode() != null)
            config.setInventoryTrackingMode(request.getInventoryTrackingMode().name());
        config.setUpdatedBy(memberId);
        config.setUpdatedByDomain(actor.membershipDomain().name());
        stores.flush();
        configurations.flush();
        appendAudit(store, binding, memberId, actor.membershipDomain(), "UPDATE_STORE", before);
        return summary(store, config);
    }

    @Override
    @Transactional
    public StoreSummaryDto updateStatus(String storeId, StoreStatus status, String merchantId, String memberId) {
        CurrentActorContext actor = access.lockWrite("STORE_LIFECYCLE_MANAGEMENT", merchantId, memberId, storeId);
        if (status == null)
            throw new BusinessException("STORE_STATUS_REQUIRED", HttpStatus.BAD_REQUEST);
        return applyStatus(storeId, status, merchantId, actor);
    }

    @Override
    @Transactional
    public StoreSummaryDto reactivateStore(String storeId, String contextType, String contextId) {
        CurrentActorContext actor = actors.current();
        if (actor == null || actor.membershipDomain() == null || actor.membershipId() == null
                || actor.storeId() != null || actor.merchantId() == null || actor.subject() == null
                || !("GROUP".equals(actor.membershipScope()) || "MERCHANT".equals(actor.membershipScope())
                || "BUSINESS".equals(actor.membershipScope()))
                || !actor.subject().equals(SecurityUtils.requireAuthenticatedJwt().getSubject())) {
            throw denied();
        }
        var context = WorkspaceContextHeaders.resolve(actor, contextType, contextId, branches);
        if (!context.headerPresent() || !"MERCHANT".equals(context.contextType())
                || !actor.merchantId().equals(context.merchantId()) || context.storeId() != null) {
            throw denied();
        }
        // Deliberately avoid the operational Store fence (the target is inactive).
        // The standard locked permission still requires the live actor/role/link and
        // locks the active Merchant and its Group. applyStatus locks the exact active
        // assignment and Store in the same transaction; no other operation bypasses it.
        var decision = authorization.lockAndAuthorize("STORE_LIFECYCLE_MANAGEMENT", null, actor.subject());
        if (decision == null || !decision.isAllowed() || !actor.merchantId().equals(decision.merchantId())
                || !actor.membershipId().equals(decision.membershipId())) {
            throw denied();
        }
        if (bindings.findActiveAssignmentByStoreId(storeId)
                .filter(binding -> actor.merchantId().equals(binding.merchantId())).isEmpty()) {
            throw denied();
        }
        return applyStatus(storeId, StoreStatus.ACTIVE, actor.merchantId(), actor);
    }

    private StoreSummaryDto applyStatus(String storeId, StoreStatus status, String merchantId, CurrentActorContext actor) {
        merchants.lockActiveMerchant(merchantId);
        Binding binding = bindings.lockActiveBinding(merchantId, storeId);
        Store store = lockStore(storeId);
        StoreConfiguration config = lockConfiguration(storeId);
        if (status.name().equals(store.getStatus()))
            return summary(store, config);
        requireTransitionAllowed(store.getStatus(), status);
        Map<String, Object> before = auditState(store, binding);
        store.setStatus(status.name());
        store.setStoreVersion(Math.incrementExact(store.getStoreVersion()));
        stores.flush();
        appendAudit(store, binding, actor.membershipId(), actor.membershipDomain(), "UPDATE_STORE_STATUS", before);
        return summary(store, config);
    }
}
