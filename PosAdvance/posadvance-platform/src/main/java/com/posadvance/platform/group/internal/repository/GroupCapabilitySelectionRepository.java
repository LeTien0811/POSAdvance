package com.posadvance.platform.group.internal.repository;

import com.posadvance.platform.group.internal.entity.GroupCapabilitySelection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface GroupCapabilitySelectionRepository
        extends JpaRepository<GroupCapabilitySelection, GroupCapabilitySelection.Id> {
    @Query("""
            select selection.id.capability from GroupCapabilitySelection selection
            where selection.id.groupId = :groupId order by selection.id.capability
            """)
    List<String> selectedCodes(String groupId);
}
