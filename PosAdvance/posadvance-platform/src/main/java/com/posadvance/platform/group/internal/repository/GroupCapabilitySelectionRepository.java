package com.posadvance.platform.group.internal.repository;

import com.posadvance.platform.group.internal.entity.GroupCapabilitySelection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface GroupCapabilitySelectionRepository
        extends JpaRepository<GroupCapabilitySelection, GroupCapabilitySelection.Id> {
    List<GroupCapabilitySelection> findByIdGroupIdOrderByIdCapabilityAsc(String groupId);

    boolean existsByIdGroupIdAndIdCapability(String groupId, String capability);
}
