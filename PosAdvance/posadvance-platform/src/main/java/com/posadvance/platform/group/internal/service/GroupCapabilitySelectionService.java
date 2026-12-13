package com.posadvance.platform.group.internal.service;

import com.posadvance.platform.authorization.api.AuthorizationApi;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.group.api.GroupCapabilityApi.Capability;
import com.posadvance.platform.group.api.GroupQueryApi;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class GroupCapabilitySelectionService {
    private static final String DIRECTORY = "GROUP_DIRECTORY";
    private static final String MANAGE = "GROUP_MANAGEMENT";

    public record View(List<Capability> selected, List<Capability> configured, List<String> actions,
            List<com.posadvance.platform.group.api.GroupCapabilityApi.CapabilityState> states) {}

    private final CurrentActorContextProvider actors;
    private final AuthorizationApi authorization;
    private final JdbcTemplate jdbc;
    private final GroupCapabilityLifecycle lifecycle;
    private final GroupQueryApi groups;

    @Transactional
    public View read(String groupId) {
        var actor = requireGroupActor(groupId);
        if (!allowed(actor, DIRECTORY)) throw denied();
        return view(actor, selected(groupId));
    }

    @Transactional
    public View update(String groupId, Capability capability, boolean enabled) {
        var actor = requireGroupActor(groupId);
        lockManagement(actor);
        // DEC-02: a suspended Group cannot change capability selection.
        if (!"ACTIVE".equals(groups.lockById(groupId).status())) {
            throw new BusinessException("GROUP_INACTIVE", HttpStatus.CONFLICT);
        }

        // Re-read the previous selection inside the transaction, after authorization and Group locks.
        var previous = selected(groupId);
        if (enabled != previous.contains(capability)) {
            if (enabled) {
                jdbc.update("INSERT INTO group_schema.capability_selection (group_id, capability) VALUES (?, ?)",
                        groupId, capability.name());
            } else {
                if (lifecycle.enabled(groupId, capability)) {
                    throw new BusinessException("GROUP_CAPABILITY_DEACTIVATION_REQUIRED", HttpStatus.CONFLICT);
                }
                jdbc.update("DELETE FROM group_schema.capability_selection WHERE group_id = ? AND capability = ?",
                        groupId, capability.name());
            }
            jdbc.update("""
                    INSERT INTO group_schema.capability_selection_audit
                        (audit_id, group_id, capability, selected, changed_by)
                    VALUES (?, ?, ?, ?, ?)
                    """, UUID.randomUUID(), groupId, capability.name(), enabled, actor.membershipId());
        }
        return view(actor, selected(groupId));
    }

    @Transactional
    public View configure(String groupId, Capability capability, boolean enabled) {
        var actor = requireGroupActor(groupId);
        lockManagement(actor);
        if (enabled) lifecycle.activate(groupId, actor.merchantId(), actor.storeId(), capability, actor.membershipId());
        else lifecycle.deactivate(groupId, capability, actor.membershipId());
        return view(actor, selected(groupId));
    }

    private void lockManagement(CurrentActorContext actor) {
        var grant = authorization.lockAndAuthorize(MANAGE, actor.storeId(), actor.subject());
        if (grant == null || !grant.isAllowed() || !actor.membershipId().equals(grant.membershipId())
                || !Objects.equals(actor.merchantId(), grant.merchantId())) throw denied();
    }

    private List<Capability> selected(String groupId) {
        return jdbc.query("""
                SELECT capability FROM group_schema.capability_selection
                WHERE group_id = ? ORDER BY capability
                """, (row, index) -> Capability.valueOf(row.getString("capability")), groupId);
    }

    private View view(CurrentActorContext actor, List<Capability> selection) {
        var states = java.util.Arrays.stream(Capability.values())
                .map(capability -> lifecycle.state(actor.groupId(), actor.merchantId(), actor.storeId(), capability))
                .toList();
        return new View(selection, selection.stream().filter(capability -> lifecycle.enabled(actor.groupId(), capability)).toList(),
                allowed(actor, MANAGE) ? List.of("EDIT_CAPABILITY_SELECTION") : List.of(), states);
    }

    private CurrentActorContext requireGroupActor(String groupId) {
        var actor = actors.current();
        if (actor == null || actor.membershipId() == null || !"GROUP".equals(actor.membershipScope())
                || !Objects.equals(groupId, actor.groupId())) throw denied();
        return actor;
    }

    private boolean allowed(CurrentActorContext actor, String permission) {
        var decision = authorization.author(permission, "GROUP", actor.groupId(), actor.storeId(), actor.subject());
        return decision != null && decision.isAllowed() && actor.membershipId().equals(decision.membershipId())
                && Objects.equals(actor.merchantId(), decision.merchantId());
    }

    private BusinessException denied() {
        return new BusinessException("GROUP_CAPABILITY_ACCESS_DENIED", HttpStatus.FORBIDDEN);
    }
}
