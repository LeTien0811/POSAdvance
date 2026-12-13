package com.posadvance.platform.group.internal.service;

import com.posadvance.platform.authorization.api.AuthorizationApi;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.group.api.GroupSummary;
import com.posadvance.platform.group.internal.dto.GroupProfileRequest;
import com.posadvance.platform.group.internal.entity.Group;
import com.posadvance.platform.group.internal.repository.GroupRepository;
import java.util.Objects;
import java.util.List;
import com.posadvance.platform.merchant.api.dto.MerchantSummaryDto;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;
import com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class GroupProfileService {
    private final GroupRepository groups;
    private final CurrentActorContextProvider actors;
    private final AuthorizationApi authorization;
    private final JdbcTemplate jdbc;
    private final MerchantQueryApi merchants;
    private final OrganizationBranchApi branches;

    @Transactional(readOnly = true)
    public List<GroupSummary> directory() {
        var actor = actors.current();
        if (actor == null || actor.groupId() == null) throw denied();
        return List.of(detail(actor.groupId()));
    }

    @Transactional(readOnly = true)
    public Page<MerchantSummaryDto> childMerchants(String groupId, Pageable page) {
        detail(groupId);
        // Filter by scope/status before pagination so page content and total agree (MER-03).
        var visible = branches.findActiveMerchantIdsInGroup(groupId).stream()
                .flatMap(id -> merchants.findById(id).stream()).filter(MerchantSummaryDto::isActive)
                .filter(merchant -> branches.findActiveMerchantBranch(merchant.merchantId())
                        .filter(branch -> groupId.equals(branch.groupId())).isPresent()).toList();
        int from = (int) Math.min(page.getOffset(), visible.size());
        int to = (int) Math.min(from + page.getPageSize(), visible.size());
        return new PageImpl<>(visible.subList(from, to), page, visible.size());
    }

    @Transactional(readOnly = true)
    public GroupSummary detail(String groupId) {
        var actor = requireActor(groupId);
        var decision = authorization.author("GROUP_DIRECTORY", "GROUP", groupId, actor.storeId(), actor.subject());
        if (decision == null || !decision.isAllowed() || !actor.membershipId().equals(decision.membershipId())) throw denied();
        return view(groups.findById(groupId).orElseThrow(this::denied));
    }

    @Transactional
    public GroupSummary update(String groupId, GroupProfileRequest request) {
        var actor = requireActor(groupId);
        var decision = authorization.lockAndAuthorize("GROUP_MANAGEMENT", actor.storeId(), actor.subject());
        if (decision == null || !decision.isAllowed() || !actor.membershipId().equals(decision.membershipId())
                || !Objects.equals(actor.merchantId(), decision.merchantId())) throw denied();
        Group group = groups.lockById(groupId).orElseThrow(this::denied);
        if (!"ACTIVE".equals(group.getStatus())) throw denied();
        if (!Objects.equals(group.getVersion(), request.version())) {
            throw new BusinessException("GROUP_VERSION_CHANGED", HttpStatus.CONFLICT);
        }
        String name = request.name().trim();
        String previous = group.getName();
        if (previous.equals(name)) return view(group);
        group.setName(name);
        groups.flush();
        jdbc.update("""
                INSERT INTO group_schema.group_profile_audit
                    (group_id, changed_by, previous_name, new_name)
                VALUES (?, ?, ?, ?)
                """, groupId, actor.membershipId(), previous, name);
        return view(group);
    }

    private CurrentActorContext requireActor(String groupId) {
        var actor = actors.current();
        if (actor == null || !"GROUP".equals(actor.membershipScope()) || !groupId.equals(actor.groupId())) throw denied();
        return actor;
    }

    private GroupSummary view(Group group) {
        return new GroupSummary(group.getGroupId(), group.getName(), group.getTimeZoneId(), group.getStatus(), group.getVersion());
    }

    private BusinessException denied() {
        return new BusinessException("GROUP_ACCESS_DENIED", HttpStatus.FORBIDDEN);
    }
}
