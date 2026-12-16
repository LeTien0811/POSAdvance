package com.posadvance.platform.group.internal.service;

import com.posadvance.platform.authorization.api.AuthorizationApi;
import com.posadvance.platform.authorization.api.role.BusinessRoleQueryApi;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.security.SecurityUtils;
import com.posadvance.platform.group.api.GroupSummary;
import com.posadvance.platform.group.api.GroupWriteApi;
import com.posadvance.platform.group.internal.entity.Group;
import com.posadvance.platform.group.internal.repository.GroupRepository;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;
import com.posadvance.platform.membership.api.working.MemberWorkingQueryApi;
import java.time.DateTimeException;
import java.time.ZoneId;
import java.util.Objects;
import java.util.HashMap;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
@RequiredArgsConstructor
public class GroupWriteApiImpl implements GroupWriteApi {
    private static final Object CREATED_GROUPS = GroupWriteApiImpl.class;

    private record CreationProof(String merchantId, String subject) {
    }

    private final GroupRepository groups;
    private final com.posadvance.platform.common.spi.NativeIdentityFenceApi identities;

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public GroupSummary createForSetup(String memberId, String name, String timeZoneId) {
        var jwt = SecurityUtils.requireAuthenticatedJwt();
        SecurityUtils.requireVerifiedEmail();
        identities.requireHeld(jwt.getSubject());

        if (memberId == null || name == null || name.isBlank() || name.strip().length() > 255
                || timeZoneId == null || timeZoneId.isBlank()) {
            throw new BusinessException("GROUP_PROFILE_INVALID", HttpStatus.BAD_REQUEST);
        }

        String zone;
        try {
            zone = ZoneId.of(timeZoneId.trim()).getId();
        } catch (DateTimeException ex) {
            throw new BusinessException("GROUP_TIME_ZONE_INVALID", HttpStatus.BAD_REQUEST);
        }

        Group group = groups.saveAndFlush(Group.builder().name(name.strip()).timeZoneId(zone)
                .status("ACTIVE").createdByMember(memberId).build());
        rememberCreation(group.getGroupId(), null, jwt.getSubject());
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void beforeCommit(boolean readOnly) {
                var owner = workings.ownCurrentWorking()
                        .orElseThrow(() -> new BusinessException("GROUP_OWNER_WORKING_REQUIRED", HttpStatus.CONFLICT));

                if (!memberId.equals(owner.memberId()) || !group.getGroupId().equals(owner.workingSpaceId())
                        || !"GROUP".equals(owner.scope()) || !"OWNER".equals(owner.memberType())
                        || !"WORKING".equals(owner.status())) {
                    throw new BusinessException("GROUP_OWNER_WORKING_REQUIRED", HttpStatus.CONFLICT);
                }
            }
        });
        return new GroupSummary(group.getGroupId(), group.getName(), zone, group.getStatus(), group.getVersion());
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public GroupSummary requireCreatedForSetup(String groupId, String memberId) {
        var jwt = com.posadvance.platform.common.security.SecurityUtils.requireAuthenticatedJwt();
        com.posadvance.platform.common.security.SecurityUtils.requireVerifiedEmail();
        identities.requireHeld(jwt.getSubject());
        Object value = TransactionSynchronizationManager.getResource(CREATED_GROUPS);
        if (!(value instanceof Map<?, ?> entries)
                || !new CreationProof(null, jwt.getSubject()).equals(entries.get(groupId))) {
            throw new BusinessException("GROUP_SETUP_CONTEXT_INVALID", HttpStatus.FORBIDDEN);
        }
        Group group = groups.findById(groupId)
                .filter(row -> memberId != null && memberId.equals(row.getCreatedByMember())
                        && "ACTIVE".equals(row.getStatus()))
                .orElseThrow(() -> new BusinessException("GROUP_SETUP_CONTEXT_INVALID", HttpStatus.FORBIDDEN));
        return new GroupSummary(groupId, group.getName(), group.getTimeZoneId(), group.getStatus(), group.getVersion());
    }

    private final MerchantQueryApi merchants;
    private final CurrentActorContextProvider actors;
    private final AuthorizationApi authorization;
    private final MemberWorkingQueryApi workings;
    private final BusinessRoleQueryApi roles;

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public GroupSummary createForOwnerUpgrade(String merchantId, String name, String timeZoneId) {
        CurrentActorContext actor = actors.current();
        if (actor == null || !actor.assignmentOwner() || !Objects.equals(merchantId, actor.merchantId())) {
            throw new BusinessException("GROUP_UPGRADE_DENIED", HttpStatus.FORBIDDEN);
        }
        if (name == null || name.isBlank() || name.trim().length() > 255 || timeZoneId == null
                || timeZoneId.isBlank()) {
            throw new BusinessException("GROUP_PROFILE_INVALID", HttpStatus.BAD_REQUEST);
        }
        String zone;
        try {
            zone = ZoneId.of(timeZoneId.trim()).getId();
        } catch (DateTimeException ex) {
            throw new BusinessException("GROUP_TIME_ZONE_INVALID", HttpStatus.BAD_REQUEST);
        }
        merchants.lockActiveMerchant(merchantId);
        var decision = authorization.lockAndAuthorize("MERCHANT_MANAGEMENT", actor.storeId(), actor.subject());
        if (decision == null || !decision.isAllowed() || !Objects.equals(actor.membershipId(), decision.membershipId())
                || !Objects.equals(merchantId, decision.merchantId())) {
            throw new BusinessException("GROUP_UPGRADE_DENIED", HttpStatus.FORBIDDEN);
        }
        if (merchants.findGroupId(merchantId).isPresent()) {
            throw new BusinessException("MERCHANT_ALREADY_IN_GROUP", HttpStatus.CONFLICT);
        }
        String groupOwnerRoleId = roles.lockSystemGroupOwnerRole();
        Group group = groups.saveAndFlush(Group.builder().name(name.trim()).timeZoneId(zone).status("ACTIVE")
                .createdByMember(actor.membershipId()).build());
        String groupId = group.getGroupId();
        rememberCreation(groupId, merchantId, actor.subject());
        // Không cho commit Group mồ côi nếu caller không hoàn tất liên kết trong
        // transaction.
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void beforeCommit(boolean readOnly) {
                if (!merchants.findGroupId(merchantId).filter(groupId::equals).isPresent()) {
                    throw new BusinessException("GROUP_UPGRADE_BINDING_REQUIRED", HttpStatus.CONFLICT);
                }
                var owner = workings.ownCurrentWorking()
                        .orElseThrow(() -> new BusinessException("GROUP_OWNER_WORKING_REQUIRED", HttpStatus.CONFLICT));
                if (!groupId.equals(owner.workingSpaceId()) || !"GROUP".equals(owner.scope())
                        || !"OWNER".equals(owner.memberType()) || !"WORKING".equals(owner.status())
                        || !actor.membershipId().equals(owner.memberId())
                        || !groupOwnerRoleId.equals(owner.roleId())) {
                    throw new BusinessException("GROUP_OWNER_WORKING_REQUIRED", HttpStatus.CONFLICT);
                }
            }
        });
        return new GroupSummary(groupId, group.getName(), zone, group.getStatus(), group.getVersion());
    }

    @SuppressWarnings("unchecked")
    private void rememberCreation(String groupId, String merchantId, String subject) {
        Map<String, CreationProof> entries = (Map<String, CreationProof>) TransactionSynchronizationManager
                .getResource(CREATED_GROUPS);
        if (entries == null) {
            entries = new HashMap<>();
            Map<String, CreationProof> resource = entries;
            TransactionSynchronizationManager.bindResource(CREATED_GROUPS, resource);
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void suspend() {
                    if (TransactionSynchronizationManager.getResource(CREATED_GROUPS) == resource)
                        TransactionSynchronizationManager.unbindResource(CREATED_GROUPS);
                }

                @Override
                public void resume() {
                    TransactionSynchronizationManager.bindResource(CREATED_GROUPS, resource);
                }

                @Override
                public void afterCompletion(int status) {
                    if (TransactionSynchronizationManager.getResource(CREATED_GROUPS) == resource)
                        TransactionSynchronizationManager.unbindResource(CREATED_GROUPS);
                }
            });
        }
        entries.put(groupId, new CreationProof(merchantId, subject));
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void requireCreatedForOwnerUpgrade(String groupId, String merchantId, String subject) {
        Object value = TransactionSynchronizationManager.getResource(CREATED_GROUPS);
        if (!(value instanceof Map<?, ?> entries)
                || !new CreationProof(merchantId, subject).equals(entries.get(groupId))) {
            throw new BusinessException("GROUP_UPGRADE_CONTEXT_INVALID", HttpStatus.FORBIDDEN);
        }
    }
}
