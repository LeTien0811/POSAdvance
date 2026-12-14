package com.posadvance.platform.merchant.internal.service;

import com.posadvance.platform.authorization.api.AuthorizationApi;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;
import com.posadvance.platform.merchant.api.merchant.MerchantStoreAssignmentApi;
import com.posadvance.platform.merchant.internal.entity.MerchantStoreAssignment;
import com.posadvance.platform.common.security.SecurityUtils;
import com.posadvance.platform.common.security.RequirePermission;
import com.posadvance.platform.store.api.StoreQueryApi;
import com.posadvance.platform.membership.api.membership.MemberQueryApi;
import java.time.Instant;
import java.util.UUID;
import com.posadvance.platform.merchant.internal.repository.MerchantStoreAssignmentRepository;
import com.posadvance.platform.common.exception.BusinessException;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import java.util.Optional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class MerchantStoreAssignmentService implements MerchantStoreAssignmentApi {
    private final MerchantStoreAssignmentRepository bindings;
    private final MerchantQueryApi merchants;
    private final StoreQueryApi stores;
    private final MemberQueryApi members;
    private final org.springframework.beans.factory.ObjectProvider<com.posadvance.platform.membership.api.working.MemberWorkingBootstrapApi> bootstrap;
    private final org.springframework.beans.factory.ObjectProvider<com.posadvance.platform.common.context.CurrentActorContextProvider> actors;
    private final org.springframework.beans.factory.ObjectProvider<com.posadvance.platform.membership.api.MemberContextApi> contexts;
    private final org.springframework.beans.factory.ObjectProvider<AuthorizationApi> authorization;

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Binding createInitialAssignment(String merchantId, String storeId, String ownerAssignmentId) {
        Jwt jwt = SecurityUtils.requireAuthenticatedJwt();

        SecurityUtils.requireVerifiedEmail();
        String subject = jwt.getSubject();

        if (subject == null || subject.isBlank() || merchantId == null || storeId == null
                || storeId.isBlank() || ownerAssignmentId == null) {
            throw new BusinessException("STORE_BINDING_ACTOR_REQUIRED", HttpStatus.FORBIDDEN);
        }

        merchants.lockActiveMerchant(merchantId); // Dam bao merchant dang duoc kich hoat

        var owner = bootstrap.getObject().requireBootstrapOwner(merchantId, ownerAssignmentId);
        stores.requireCreatedForBinding(storeId, ownerAssignmentId);
        if (!stores.isActiveStoreCreatedBy(storeId, ownerAssignmentId)) {
            throw new BusinessException("STORE_BINDING_SCOPE_DENIED", HttpStatus.FORBIDDEN);
        }

        // Cửa hàng mới phải chưa từng được gắn với Merchant để ngăn việc gắn lại bằng
        // lệnh này.
        if (bindings.existsByStoreId(storeId)) {
            throw new BusinessException("MERCHANT_STORE_BINDING_CONFLICT", HttpStatus.CONFLICT);
        }

        var binding = new MerchantStoreAssignment();
        binding.setAssignmentId(UUID.randomUUID().toString());
        binding.setMerchantId(merchantId);
        binding.setStoreId(storeId);
        binding.setStatus("ACTIVE");
        binding.setAssignedBy(ownerAssignmentId);
        binding.setAssignedByDomain(owner.scope());
        binding.setAssignedAt(Instant.now());

        var saved = bindings.saveAndFlush(binding);

        return new Binding(saved.getAssignmentId(), saved.getMerchantId(), saved.getStoreId(), saved.getVersion());
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Binding createAssignment(String merchantId, String storeId, String membershipId) {
        Jwt jwt = SecurityUtils.requireAuthenticatedJwt();
        SecurityUtils.requireVerifiedEmail();
        if (merchantId == null || storeId == null || membershipId == null) {
            throw new BusinessException("STORE_BINDING_ACTOR_REQUIRED", HttpStatus.FORBIDDEN);
        }
        // Kiểm tra và khóa quyền STORE_MANAGEMENT ở cấp Merchant/Group (storeId = null)
        // vì binding cho Store mới chưa tồn tại.
        AuthorizationApi auth = authorization.getIfAvailable();
        var decision = auth == null ? null : auth.lockAndAuthorize("STORE_MANAGEMENT", null, jwt.getSubject());
        if (decision == null || !decision.isAllowed()
                || !merchantId.equals(decision.merchantId())
                || !membershipId.equals(decision.membershipId())) {
            throw new BusinessException("STORE_BINDING_SCOPE_DENIED", HttpStatus.FORBIDDEN);
        }
        merchants.lockActiveMerchant(merchantId);
        var member = members.lockAuthenticatedMember();
        if (!membershipId.equals(member.membershipId())) {
            throw new BusinessException("STORE_BINDING_SCOPE_DENIED", HttpStatus.FORBIDDEN);
        }
        var actor = contexts.getObject().lockCurrentContext(actors.getObject().current());
        if (!jwt.getSubject().equals(actor.subject()) || !membershipId.equals(actor.membershipId())
                || !merchantId.equals(actor.merchantId()) || actor.workingId() == null
                || !("MERCHANT".equals(actor.membershipScope()) || "GROUP".equals(actor.membershipScope()))
                || !stores.isActiveStoreCreatedBy(storeId, actor.workingId())) {
            throw new BusinessException("STORE_BINDING_SCOPE_DENIED", HttpStatus.FORBIDDEN);
        }
        stores.requireCreatedForBinding(storeId, actor.workingId());
        if (bindings.existsByStoreId(storeId)) {
            throw new BusinessException("MERCHANT_STORE_BINDING_CONFLICT", HttpStatus.CONFLICT);
        }
        var binding = new MerchantStoreAssignment();
        binding.setAssignmentId(UUID.randomUUID().toString());
        binding.setMerchantId(merchantId);
        binding.setStoreId(storeId);
        binding.setStatus("ACTIVE");
        binding.setAssignedBy(actor.workingId());
        binding.setAssignedByDomain(actor.membershipDomain().name());
        binding.setAssignedAt(Instant.now());
        var saved = bindings.saveAndFlush(binding);
        return new Binding(saved.getAssignmentId(), saved.getMerchantId(), saved.getStoreId(), saved.getVersion());
    }

    @jakarta.persistence.PersistenceContext
    private jakarta.persistence.EntityManager entityManager;

    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public Binding lockActiveBinding(String merchant, String store) {
        var rows = bindings.lockActive(store);
        if (rows.size() != 1)
            throw new BusinessException("MERCHANT_STORE_BINDING_CONFLICT", HttpStatus.CONFLICT);
        var a = rows.getFirst();
        entityManager.refresh(a, jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);
        if (!merchant.equals(a.getMerchantId()) || !"ACTIVE".equals(a.getStatus()) || a.getRevokedAt() != null)
            throw new BusinessException("BINDING_CHANGED", HttpStatus.CONFLICT);
        return new Binding(a.getAssignmentId(), a.getMerchantId(), a.getStoreId(), a.getVersion());
    }

    @Override
    public java.util.List<Binding> findActiveAssignmentsForMerchant(String merchantId) {
        if (merchantId == null || merchantId.isBlank()) {
            return java.util.List.of();
        }
        var rows = bindings.findByMerchantIdAndStatusOrderByStoreId(merchantId, "ACTIVE");
        var active = findActiveAssignmentsByStoreIds(rows.stream().map(MerchantStoreAssignment::getStoreId).toList());
        var result = new java.util.ArrayList<Binding>();
        for (var row : rows) {
            var binding = active.get(row.getStoreId());
            if (binding == null || !merchantId.equals(binding.merchantId())
                    || !row.getAssignmentId().equals(binding.assignmentId())) {
                throw new BusinessException("BINDING_CHANGED", HttpStatus.CONFLICT);
            }
            result.add(binding);
        }
        return java.util.List.copyOf(result);
    }

    @Override
    public java.util.List<Binding> findActiveAssignmentsForMerchants(java.util.Collection<String> merchantIds) {
        if (merchantIds == null || merchantIds.isEmpty())
            return java.util.List.of();
        var rows = bindings.findByMerchantIdInAndStatusOrderByStoreId(merchantIds, "ACTIVE");
        var verified = findActiveAssignmentsByStoreIds(rows.stream().map(MerchantStoreAssignment::getStoreId).toList());
        var result = new java.util.ArrayList<Binding>();
        for (var row : rows) {
            var binding = verified.get(row.getStoreId());
            if (binding == null || !row.getAssignmentId().equals(binding.assignmentId())) {
                throw new BusinessException("BINDING_CHANGED", HttpStatus.CONFLICT);
            }
            result.add(binding);
        }
        return java.util.List.copyOf(result);
    }

    @Override
    public java.util.Map<String, Binding> findActiveAssignmentsByStoreIds(java.util.Collection<String> storeIds) {
        if (storeIds.isEmpty())
            return java.util.Map.of();
        var result = new java.util.HashMap<String, Binding>();
        for (var row : bindings.findByStoreIdInAndStatus(storeIds, "ACTIVE")) {
            var binding = activeBinding(row);
            if (result.putIfAbsent(binding.storeId(), binding) != null) {
                throw new BusinessException("MERCHANT_STORE_BINDING_CONFLICT", HttpStatus.CONFLICT);
            }
        }
        return java.util.Map.copyOf(result);
    }

    @Override
    public Optional<Binding> findActiveAssignmentByStoreId(String storeId) {
        if (storeId == null || storeId.isBlank())
            return Optional.empty();
        var found = bindings.findByStoreIdAndStatus(storeId, "ACTIVE");
        if (found.size() > 1)
            throw new BusinessException("MERCHANT_STORE_BINDING_CONFLICT", HttpStatus.CONFLICT);
        return found.isEmpty() ? Optional.empty() : Optional.of(activeBinding(found.getFirst()));
    }

    private Binding activeBinding(MerchantStoreAssignment row) {
        if (row.getVersion() == null || row.getRevokedAt() != null) {
            throw new BusinessException("INVALID_MERCHANT_STORE_BINDING", HttpStatus.CONFLICT);
        }
        return new Binding(row.getAssignmentId(), row.getMerchantId(), row.getStoreId(), row.getVersion());
    }
}
