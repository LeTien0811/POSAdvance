package com.posadvance.platform.group.internal.repository;

import com.posadvance.platform.group.api.GroupCapabilityApi.Capability;
import com.posadvance.platform.group.internal.entity.GroupCapabilitySelection;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class GroupCapabilityPersistence {
    private final GroupCapabilitySelectionRepository selections;
    private final JdbcTemplate jdbc;

    public List<Capability> selected(String groupId) {
        return selections.selectedCodes(groupId).stream().map(Capability::valueOf).toList();
    }

    public boolean selected(String groupId, Capability capability) {
        return selections.existsById(new GroupCapabilitySelection.Id(groupId, capability.name()));
    }

    public void select(String groupId, Capability capability, String memberId, boolean selected) {
        var id = new GroupCapabilitySelection.Id(groupId, capability.name());
        if (selected) selections.save(new GroupCapabilitySelection(id));
        else selections.deleteById(id);
        jdbc.update("""
                INSERT INTO group_schema.capability_selection_audit
                    (audit_id, group_id, capability, selected, changed_by)
                VALUES (?, ?, ?, ?, ?)
                """, UUID.randomUUID(), groupId, capability.name(), selected, memberId);
    }

    public java.util.Set<Capability> enabledCodes(String groupId) {
        return java.util.Set.copyOf(jdbc.query("""
                SELECT capability FROM group_schema.capability_configuration
                WHERE group_id = ? AND enabled
                """, (row, index) -> Capability.valueOf(row.getString("capability")), groupId));
    }

    public boolean enabled(String groupId, Capability capability) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (
                    SELECT 1 FROM group_schema.capability_configuration
                    WHERE group_id = ? AND capability = ? AND enabled
                )
                """, Boolean.class, groupId, capability.name()));
    }

    /** Giữ upsert nguyên tử và nhật ký append-only trong transaction hiện tại. */
    public void setEnabled(String groupId, Capability capability, String memberId, boolean enabled) {
        jdbc.update("""
                INSERT INTO group_schema.capability_configuration (group_id, capability, enabled)
                VALUES (?, ?, ?)
                ON CONFLICT (group_id, capability) DO UPDATE SET enabled = EXCLUDED.enabled
                """, groupId, capability.name(), enabled);
        jdbc.update("""
                INSERT INTO group_schema.capability_configuration_audit
                    (audit_id, group_id, capability, enabled, changed_by)
                VALUES (?, ?, ?, ?, ?)
                """, UUID.randomUUID(), groupId, capability.name(), enabled, memberId);
    }
}
