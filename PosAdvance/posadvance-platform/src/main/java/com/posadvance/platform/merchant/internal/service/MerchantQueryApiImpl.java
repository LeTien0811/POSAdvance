package com.posadvance.platform.merchant.internal.service;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.PersistenceContext;

import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.group.api.GroupQueryApi;
import com.posadvance.platform.membership.api.dto.MemberAssignment;
import com.posadvance.platform.membership.api.membership.MemberQueryApi;
import com.posadvance.platform.membership.api.merchant.MerchantAssignmentQueryApi;
import com.posadvance.platform.membership.api.store.StoreAssignmentQueryApi;
import com.posadvance.platform.merchant.api.dto.MembershipQueryDto;
import com.posadvance.platform.merchant.api.dto.MerchantSearchRequest;
import com.posadvance.platform.merchant.api.dto.MerchantSummaryDto;
import com.posadvance.platform.merchant.api.dto.StoreQueryDto;
import com.posadvance.platform.merchant.api.dto.StoreReceiptPresentationDto;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;
import com.posadvance.platform.merchant.internal.entity.Merchant;
import com.posadvance.platform.merchant.internal.entity.MerchantStoreAssignment;
import com.posadvance.platform.merchant.internal.repository.MerchantGroupAssignmentRepository;
import com.posadvance.platform.merchant.internal.repository.MerchantRepository;
import com.posadvance.platform.merchant.internal.repository.MerchantStoreAssignmentRepository;
import com.posadvance.platform.merchant.internal.spec.MerchantSearchSpec;
import com.posadvance.platform.merchant.internal.utils.MerchantUtils;
import com.posadvance.platform.store.api.StoreQueryApi;
import com.posadvance.platform.store.api.dto.StoreStatus;
import com.posadvance.platform.store.api.dto.StoreSummaryDto;

import lombok.RequiredArgsConstructor;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Triển khai truy vấn Merchant và binding tổ chức do Merchant sở hữu.
 *
 * <p>
 * Dữ liệu Store đọc qua {@link StoreQueryApi}, dữ liệu Membership qua
 * public API của Membership module; không truy cập internal của module khác.
 * Hai API phân công của Membership được nạp lười qua {@link ObjectProvider}
 * vì implementation của chúng phụ thuộc ngược vào {@link MerchantQueryApi},
 * nạp trực tiếp sẽ tạo vòng lặp bean. Mọi kiểm tra phạm vi đều fail-closed:
 * thiếu binding ACTIVE, Merchant/Group/Store không ACTIVE hoặc actor ngoài
 * nhánh đều trả rỗng/false thay vì dữ liệu của tenant khác.
 */
@Service
public class MerchantQueryApiImpl implements MerchantQueryApi {

    private static final String ACTIVE = "ACTIVE";

    private final MerchantRepository merchantRepository;
    private final MerchantGroupAssignmentRepository groupAssignments;
    private final MerchantSearchSpec searchSpec;
    private final MerchantStoreAssignmentRepository storeBindings;
    private final StoreQueryApi stores;
    private final GroupQueryApi groups;
    private final CurrentActorContextProvider actors;
    private final MemberQueryApi members;
    private final ObjectProvider<MerchantAssignmentQueryApi> merchantAssignments;
    private final ObjectProvider<StoreAssignmentQueryApi> storeAssignments;

    public MerchantQueryApiImpl(
            MerchantRepository merchantRepository,
            MerchantGroupAssignmentRepository groupAssignments,
            MerchantSearchSpec searchSpec,
            MerchantStoreAssignmentRepository storeBindings,
            StoreQueryApi stores,
            GroupQueryApi groups,
            @org.springframework.context.annotation.Lazy CurrentActorContextProvider actors,
            MemberQueryApi members,
            ObjectProvider<MerchantAssignmentQueryApi> merchantAssignments,
            ObjectProvider<StoreAssignmentQueryApi> storeAssignments) {
        this.merchantRepository = merchantRepository;
        this.groupAssignments = groupAssignments;
        this.searchSpec = searchSpec;
        this.storeBindings = storeBindings;
        this.stores = stores;
        this.groups = groups;
        this.actors = actors;
        this.members = members;
        this.merchantAssignments = merchantAssignments;
        this.storeAssignments = storeAssignments;
    }

    @PersistenceContext
    private EntityManager entityManager;

    // ------------------------------------------------------------------
    // Hàm phụ trợ: kiểm tra phạm vi và ánh xạ DTO
    // ------------------------------------------------------------------

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    public static MerchantSummaryDto toSumary(Merchant merchant) {
        return MerchantUtils.mapMerchantSummaryDto(merchant);
    }

    /** Merchant tồn tại, đang ACTIVE và Group cha (nếu có) đang ACTIVE (DEC-02). */
    private boolean isActiveMerchantBranch(String merchantId) {
        if (!hasText(merchantId)) {
            return false;
        }
        boolean merchantActive = merchantRepository.findByMerchantId(merchantId)
                .filter(merchant -> ACTIVE.equals(merchant.getStatus()))
                .isPresent();
        if (!merchantActive) {
            return false;
        }
        Optional<String> groupId = findGroupId(merchantId);
        return groupId.isEmpty()
                || groups.findById(groupId.get())
                        .filter(group -> ACTIVE.equals(group.status()))
                        .isPresent();
    }

    /**
     * Binding ACTIVE duy nhất giữa Merchant và Store. Nhiều binding ACTIVE
     * cho cùng một Store là dữ liệu mâu thuẫn nên coi như không hợp lệ,
     * không chọn tùy ý một Merchant sở hữu.
     */
    private Optional<MerchantStoreAssignment> activeBinding(String merchantId, String storeId) {
        if (!hasText(merchantId) || !hasText(storeId)) {
            return Optional.empty();
        }
        List<MerchantStoreAssignment> bindings = storeBindings.findByStoreIdAndStatus(storeId, ACTIVE);
        if (bindings.size() != 1 || !merchantId.equals(bindings.get(0).getMerchantId())) {
            return Optional.empty();
        }
        return Optional.of(bindings.get(0));
    }

    /** Merchant sở hữu Store qua binding ACTIVE duy nhất, nếu có. */
    private Optional<String> owningMerchantId(String storeId) {
        if (!hasText(storeId)) {
            return Optional.empty();
        }
        List<MerchantStoreAssignment> bindings = storeBindings.findByStoreIdAndStatus(storeId, ACTIVE);
        return bindings.size() == 1 ? Optional.of(bindings.get(0).getMerchantId()) : Optional.empty();
    }

    /**
     * Tập Merchant thuộc nhánh actor đã xác minh: Merchant của actor và, với
     * actor scope GROUP, các Merchant ACTIVE trong Group. Không xác định
     * được actor thì trả tập rỗng để caller fail-closed.
     */
    private Set<String> actorBranchMerchantIds() {
        CurrentActorContext actor;
        try {
            actor = actors.current();
        } catch (RuntimeException ex) {
            return Set.of();
        }
        if (actor == null) {
            return Set.of();
        }
        Set<String> merchantIds = new LinkedHashSet<>();
        if (hasText(actor.merchantId())) {
            merchantIds.add(actor.merchantId());
        }
        if ("GROUP".equals(actor.membershipScope()) && hasText(actor.groupId())) {
            merchantIds.addAll(groupAssignments.findActiveMerchantIds(actor.groupId()));
        }
        return merchantIds;
    }

    /** Ánh xạ Store của Store module sang DTO contract kèm Merchant sở hữu. */
    private StoreQueryDto toStoreQueryDto(String merchantId, StoreSummaryDto store) {
        return new StoreQueryDto(
                store.storeId(),
                merchantId,
                store.storeName(),
                store.status() == null ? null : store.status().name());
    }

    /**
     * Ánh xạ Membership: loại/subject lấy từ phân công Merchant đang làm
     * việc, trạng thái/phiên bản lấy từ hồ sơ Membership của Membership
     * module. Thiếu một trong hai nguồn thì không đủ căn cứ, trả rỗng.
     */
    private Optional<MembershipQueryDto> toMembershipQueryDto(String merchantId, MemberAssignment assignment) {
        return members.findById(assignment.memberId())
                .map(member -> new MembershipQueryDto(
                        assignment.memberId(),
                        merchantId,
                        assignment.subject(),
                        assignment.membershipType(),
                        member.status(),
                        member.version()));
    }

    /** Lọc ID đầu vào: bỏ null/rỗng và trùng lặp, giữ thứ tự caller truyền. */
    private static Set<String> normalizedIds(Collection<String> ids) {
        Set<String> normalized = new LinkedHashSet<>();
        if (ids != null) {
            ids.stream().filter(MerchantQueryApiImpl::hasText).forEach(normalized::add);
        }
        return normalized;
    }

    // ------------------------------------------------------------------
    // Truy vấn Merchant hiện có
    // ------------------------------------------------------------------

    @Override
    @Transactional(readOnly = true)
    public Optional<MerchantSummaryDto> findById(String merchantId) {
        return merchantRepository.findByMerchantId(merchantId).map(MerchantQueryApiImpl::toSumary);
    }

    @Override
    @Transactional(readOnly = true)
    public Map<String, MerchantSummaryDto> findByIds(Collection<String> merchantIds) {
        if (merchantIds == null || merchantIds.isEmpty()) return Map.of();
        Map<String, MerchantSummaryDto> result = new java.util.HashMap<>();
        merchantRepository.findAllById(merchantIds).forEach(m -> result.put(m.getMerchantId(), toSumary(m)));
        return result;
    }

    @Override
    @Transactional(readOnly = true)
    public Map<String, String> findGroupIdsByMerchantIds(Collection<String> merchantIds) {
        if (merchantIds == null || merchantIds.isEmpty()) return Map.of();
        Map<String, String> result = new java.util.HashMap<>();
        groupAssignments.findByMerchantIdInAndStatus(merchantIds, ACTIVE)
                .forEach(a -> result.put(a.getMerchantId(), a.getGroupId()));
        return result;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<String> findMerchantTimeZone(String merchantId) {
        return merchantRepository.findByMerchantId(merchantId).map(Merchant::getTimeZoneId);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<String> findGroupId(String merchantId) {
        if (merchantId == null || merchantId.isBlank())
            return Optional.empty();
        String activeGroup = null;
        for (var assignment : groupAssignments.findByMerchantIdOrderByApprovedAtDesc(merchantId)) {
            if (assignment.getStatus() == null || (!ACTIVE.equals(assignment.getStatus())
                    && !"INACTIVE".equals(assignment.getStatus()))) {
                throw new BusinessException("MERCHANT_GROUP_STATE_INVALID", HttpStatus.CONFLICT);
            }
            if (ACTIVE.equals(assignment.getStatus())) {
                if (activeGroup != null)
                    throw new BusinessException("MERCHANT_GROUP_CONFLICT", HttpStatus.CONFLICT);
                activeGroup = assignment.getGroupId();
            }
        }
        return Optional.ofNullable(activeGroup);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<MerchantSummaryDto> findByTaxCode(String taxCode) {
        return merchantRepository.findByTaxCode(taxCode).map(MerchantQueryApiImpl::toSumary);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void lockActiveMerchant(String merchantId) {
        var merchant = merchantRepository.lockForAuthorization(merchantId).orElseThrow(
                () -> new BusinessException("MERCHANT_SCOPE_DENIED", HttpStatus.FORBIDDEN));

        entityManager.refresh(merchant, LockModeType.PESSIMISTIC_WRITE);
        if (!ACTIVE.equals(merchant.getStatus())) {
            throw new BusinessException("MERCHANT_INACTIVE", HttpStatus.FORBIDDEN);
        }
    }

    @Override
    public Page<MerchantSummaryDto> search(MerchantSearchRequest request, Pageable pageable) {
        return merchantRepository.findBy(searchSpec.search(request),
                query -> query.as(MerchantSummaryDto.class).page(pageable));
    }

    // ------------------------------------------------------------------
    // Truy vấn Store/Membership theo contract caller đang dùng
    // ------------------------------------------------------------------

    @Override
    @Transactional(readOnly = true)
    public Optional<MerchantSummaryDto> getMerchantSummary(String merchantId) {
        return hasText(merchantId) ? findById(merchantId) : Optional.empty();
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isStoreActive(String merchantId, String storeId) {
        if (activeBinding(merchantId, storeId).isEmpty() || !isActiveMerchantBranch(merchantId)) {
            return false;
        }
        return stores.findStatus(storeId) == StoreStatus.ACTIVE;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<StoreQueryDto> findStoreById(String storeId) {
        Optional<String> merchantId = owningMerchantId(storeId);
        if (merchantId.isEmpty() || !actorBranchMerchantIds().contains(merchantId.get())) {
            return Optional.empty();
        }
        return stores.findStoreById(storeId).map(store -> toStoreQueryDto(merchantId.get(), store));
    }

    @Override
    @Transactional(readOnly = true)
    public Map<String, StoreQueryDto> findStoresByIds(Collection<String> storeIds) {
        Set<String> requestedIds = normalizedIds(storeIds);
        Set<String> branchMerchantIds = actorBranchMerchantIds();
        if (requestedIds.isEmpty() || branchMerchantIds.isEmpty()) {
            return Map.of();
        }
        Map<String, String> ownerByStoreId = new LinkedHashMap<>();
        for (MerchantStoreAssignment binding : storeBindings.findByStoreIdInAndStatus(requestedIds, ACTIVE)) {
            if (branchMerchantIds.contains(binding.getMerchantId())) {
                // Binding ACTIVE thứ hai cho cùng Store là mâu thuẫn: loại Store khỏi kết quả.
                ownerByStoreId.merge(binding.getStoreId(), binding.getMerchantId(),
                        (existing, duplicate) -> null);
            }
        }
        ownerByStoreId.values().removeIf(owner -> owner == null);
        if (ownerByStoreId.isEmpty()) {
            return Map.of();
        }
        Map<String, StoreQueryDto> result = new LinkedHashMap<>();
        stores.findStoresByIds(ownerByStoreId.keySet())
                .forEach((storeId, store) -> result.put(storeId, toStoreQueryDto(ownerByStoreId.get(storeId), store)));
        return result;
    }

    @Override
    @Transactional(readOnly = true)
    public List<StoreQueryDto> findStoresByMerchantId(String merchantId) {
        if (!hasText(merchantId)) {
            return List.of();
        }
        List<String> storeIds = storeBindings
                .findByMerchantIdAndStatusOrderByStoreId(merchantId, ACTIVE).stream()
                .map(MerchantStoreAssignment::getStoreId)
                .toList();
        if (storeIds.isEmpty()) {
            return List.of();
        }
        Map<String, StoreSummaryDto> summaries = stores.findStoresByIds(storeIds);
        return storeIds.stream()
                .filter(summaries::containsKey)
                .map(storeId -> toStoreQueryDto(merchantId, summaries.get(storeId)))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<String> findStoreTimeZone(String merchantId, String storeId) {
        if (activeBinding(merchantId, storeId).isEmpty()
                || merchantRepository.findByMerchantId(merchantId)
                        .filter(merchant -> ACTIVE.equals(merchant.getStatus())).isEmpty()) {
            return Optional.empty();
        }
        return stores.findStoreTimeZone(storeId).filter(MerchantQueryApiImpl::hasText);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<MembershipQueryDto> findCurrentMembership(
            String keycloakUserId, String membershipId, String merchantId) {
        if (!hasText(keycloakUserId) || !hasText(membershipId) || !hasText(merchantId)) {
            return Optional.empty();
        }
        return merchantAssignments.getObject()
                .findWorkingMerchantAssignment(membershipId, merchantId)
                .filter(assignment -> keycloakUserId.equals(assignment.subject()))
                .flatMap(assignment -> toMembershipQueryDto(merchantId, assignment));
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isStoreAssignedAndActive(String membershipId, String storeId) {
        Optional<String> merchantIdOpt = owningMerchantId(storeId);
        if (merchantIdOpt.isEmpty()) {
            return false;
        }

        String merchantId = merchantIdOpt.get();
        if (!isActiveMerchantBranch(merchantId) || stores.findStatus(storeId) != StoreStatus.ACTIVE) {
            return false;
        }

        if (!hasText(membershipId)) {
            return false;
        }

        boolean membershipActive = members.findById(membershipId)
                .filter(member -> ACTIVE.equals(member.status()))
                .isPresent();
        if (!membershipActive) {
            return false;
        }

        boolean merchantAssignment = merchantAssignments.getObject()
                .findWorkingMerchantAssignment(membershipId, merchantId)
                .isPresent();
        if (merchantAssignment) {
            return true;
        }

        try {
            CurrentActorContext actor = actors.current();
            if (actor == null || !membershipId.equals(actor.membershipId())) {
                return false;
            }
            if ("GROUP".equals(actor.membershipScope()) && actorBranchMerchantIds().contains(merchantId)) {
                return true;
            }
            return storeAssignments.getObject().findCurrentWorkingStoreIds().contains(storeId);
        } catch (RuntimeException ex) {
            return false;
        }
    }

    @Override
    @Transactional(readOnly = true)
    public Map<String, MembershipQueryDto> findMembershipsByIds(Collection<String> membershipIds) {
        Set<String> requestedIds = normalizedIds(membershipIds);
        Set<String> branchMerchantIds = actorBranchMerchantIds();
        if (requestedIds.isEmpty() || branchMerchantIds.isEmpty()) {
            return Map.of();
        }
        Map<String, MembershipQueryDto> result = new LinkedHashMap<>();
        MerchantAssignmentQueryApi assignments = merchantAssignments.getObject();
        for (String merchantId : branchMerchantIds) {
            for (MemberAssignment assignment : assignments.findWorkingAssignmentsForMerchant(merchantId)) {
                if (requestedIds.contains(assignment.memberId()) && !result.containsKey(assignment.memberId())) {
                    toMembershipQueryDto(merchantId, assignment)
                            .ifPresent(dto -> result.put(dto.membershipId(), dto));
                }
            }
        }
        return result;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<StoreReceiptPresentationDto> findStoreReceiptPresentation(String storeId) {
        Optional<String> merchantId = owningMerchantId(storeId);
        if (merchantId.isEmpty() || !actorBranchMerchantIds().contains(merchantId.get())) {
            return Optional.empty();
        }
        return stores.findStoreById(storeId).map(store -> new StoreReceiptPresentationDto(
                merchantId.get(),
                store.storeId(),
                store.storeName(),
                store.receiptHeader(),
                store.receiptFooter()));
    }
}
