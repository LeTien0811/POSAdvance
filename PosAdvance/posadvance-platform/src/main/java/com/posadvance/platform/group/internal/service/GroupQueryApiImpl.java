package com.posadvance.platform.group.internal.service;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.group.api.GroupQueryApi;
import com.posadvance.platform.group.api.GroupSummary;
import com.posadvance.platform.group.internal.entity.Group;
import com.posadvance.platform.group.internal.repository.GroupRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.Collection;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class GroupQueryApiImpl implements GroupQueryApi {
    private final GroupRepository groups;
    private final EntityManager entityManager;

    private GroupSummary toSummary(Group group) {
        return new GroupSummary(group.getGroupId(), group.getName(), group.getTimeZoneId(), group.getStatus(), group.getVersion());
    }

    @Override
    public Optional<GroupSummary> findById(String groupId) {
        if (groupId == null || groupId.isBlank()) return Optional.empty();
        return groups.findById(groupId).map(this::toSummary);
    }

    @Override
    public List<GroupSummary> findByIds(Collection<String> groupIds) {
        if (groupIds == null || groupIds.isEmpty()) return List.of();
        var ids = new LinkedHashSet<String>();
        for (String id : groupIds) {
            if (id != null && !id.isBlank()) ids.add(id);
        }
        if (ids.isEmpty()) return List.of();
        var result = new ArrayList<GroupSummary>();
        for (Group group : groups.findAllById(ids)) result.add(toSummary(group));
        return List.copyOf(result);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public GroupSummary lockById(String groupId) {
        if (groupId == null || groupId.isBlank()) {
            throw new BusinessException("GROUP_NOT_FOUND", HttpStatus.NOT_FOUND);
        }
        Group group = groups.lockById(groupId)
                .orElseThrow(() -> new BusinessException("GROUP_NOT_FOUND", HttpStatus.NOT_FOUND));
        entityManager.refresh(group, LockModeType.PESSIMISTIC_WRITE);
        return toSummary(group);
    }
}
