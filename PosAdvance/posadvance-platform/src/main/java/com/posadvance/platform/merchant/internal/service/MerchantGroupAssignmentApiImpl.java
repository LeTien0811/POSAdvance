package com.posadvance.platform.merchant.internal.service;

import com.posadvance.platform.authorization.api.AuthorizationApi;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.security.SecurityUtils;
import com.posadvance.platform.group.api.GroupQueryApi;
import com.posadvance.platform.group.api.GroupWriteApi;
import com.posadvance.platform.merchant.api.dto.CreateMerchantRequest;
import com.posadvance.platform.merchant.api.dto.MerchantSummaryDto;
import com.posadvance.platform.merchant.api.merchant.MerchantGroupAssignmentApi;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;
import com.posadvance.platform.merchant.internal.entity.MerchantGroupAssignment;
import com.posadvance.platform.merchant.internal.repository.MerchantGroupAssignmentRepository;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class MerchantGroupAssignmentApiImpl implements MerchantGroupAssignmentApi {
    private final MerchantGroupAssignmentRepository assignments;
    private final MerchantQueryApi merchants;
    private final com.posadvance.platform.merchant.api.merchant.MerchantWriteApi merchantWriter;
    private final GroupQueryApi groups;
    private final GroupWriteApi groupWriter;
    private final CurrentActorContextProvider actors;
    private final AuthorizationApi authorization;

    @Override
    @Transactional
    public MerchantSummaryDto createChildMerchant(String groupId,
            CreateMerchantRequest request) {
        var actor = actors.current();
        if (actor == null || !"GROUP".equals(actor.membershipScope()) || !Objects.equals(groupId, actor.groupId())) {
            throw new BusinessException("GROUP_MERCHANT_CREATION_DENIED", HttpStatus.FORBIDDEN);
        }
        var decision = authorization.lockAndAuthorize("MERCHANT_MANAGEMENT", actor.storeId(), actor.subject());
        if (decision == null || !decision.isAllowed() || !Objects.equals(actor.membershipId(), decision.membershipId())
                || !Objects.equals(actor.merchantId(), decision.merchantId())
                || !"ACTIVE".equals(groups.lockById(groupId).status())) {
            throw new BusinessException("GROUP_MERCHANT_CREATION_DENIED", HttpStatus.FORBIDDEN);
        }
        // The Merchant is new in this transaction, so it has no existing binding or
        // concurrent writer.
        var created = merchantWriter.createMerchant(request);
        merchantWriter.requireCreatedForBootstrap(created.merchantId(), actor.subject());
        assignments.saveAndFlush(MerchantGroupAssignment.builder().merchantId(created.merchantId())
                .groupId(groupId).status("ACTIVE").approvedByMembershipId(actor.membershipId()).build());
        return created;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void linkForSetup(String merchantId, String groupId, String memberId) {
        var jwt = SecurityUtils.requireAuthenticatedJwt();
        groupWriter.requireCreatedForSetup(groupId, memberId);
        merchantWriter.requireCreatedForBootstrap(merchantId, jwt.getSubject());
        if (assignments.existsByMerchantIdAndStatus(merchantId, "ACTIVE")) {
            throw new BusinessException("MERCHANT_ALREADY_IN_GROUP", HttpStatus.CONFLICT);
        }
        assignments.saveAndFlush(MerchantGroupAssignment.builder().merchantId(merchantId).groupId(groupId)
                .status("ACTIVE").approvedByMembershipId(memberId).build());
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void linkForOwnerUpgrade(String merchantId, String groupId) {
        CurrentActorContext actor = actors.current();
        if (actor == null || !actor.assignmentOwner() || !Objects.equals(merchantId, actor.merchantId())
                || groupId == null || groupId.isBlank()) {
            throw new BusinessException("GROUP_UPGRADE_DENIED", HttpStatus.FORBIDDEN);
        }
        merchants.lockActiveMerchant(merchantId);
        groupWriter.requireCreatedForOwnerUpgrade(groupId, merchantId, actor.subject());
        var group = groups.lockById(groupId);
        if (!"ACTIVE".equals(group.status())) {
            throw new BusinessException("GROUP_INACTIVE", HttpStatus.CONFLICT);
        }
        var decision = authorization.lockAndAuthorize("MERCHANT_MANAGEMENT", actor.storeId(), actor.subject());
        if (decision == null || !decision.isAllowed() || !Objects.equals(actor.membershipId(), decision.membershipId())
                || !Objects.equals(merchantId, decision.merchantId())) {
            throw new BusinessException("GROUP_UPGRADE_DENIED", HttpStatus.FORBIDDEN);
        }
        if (assignments.existsByMerchantIdAndStatus(merchantId, "ACTIVE")) {
            throw new BusinessException("MERCHANT_ALREADY_IN_GROUP", HttpStatus.CONFLICT);
        }
        assignments
                .saveAndFlush(MerchantGroupAssignment.builder().merchantId(merchantId).groupId(groupId).status("ACTIVE")
                        .approvedByMembershipId(actor.membershipId()).build());
    }
}
