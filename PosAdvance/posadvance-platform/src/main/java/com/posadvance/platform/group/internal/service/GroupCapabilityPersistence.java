package com.posadvance.platform.group.internal.service;

import com.posadvance.platform.group.api.GroupCapabilityApi.Capability;
import com.posadvance.platform.group.internal.repository.CapabilityDefinitionRepository;
import com.posadvance.platform.group.internal.repository.GroupCapabilitySelectionRepository;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Lớp persistence duy nhất cho selection/configuration/audit capability.
 * Giữ nguyên bảng và audit hiện hữu (V5_52/V5_53), chỉ thêm catalogue
 * definition (V5_73). Mọi ghi diễn ra trong transaction của caller đang
 * giữ khóa Group, không tự mở transaction mới.
 */
@Component
@RequiredArgsConstructor
public class GroupCapabilityPersistence {
    private final JdbcTemplate jdbc;
    private final CapabilityDefinitionRepository definitions;
    private final GroupCapabilitySelectionRepository selections;

    /** Capability chỉ vận hành khi có trong catalogue và đang active. */
    public boolean definitionActive(Capability capability) {
        return definitions.findById(capability.code())
                .map(definition -> definition.isActive())
                .orElse(false);
    }

    /** Danh sách capability đang active trong catalogue, theo thứ tự hiển thị. */
    public List<Capability> activeCatalogue() {
        return definitions.findByActiveTrueOrderBySortOrderAscCodeAsc().stream()
                .map(definition -> Capability.valueOf(definition.getCode()))
                .toList();
    }

    public List<Capability> selected(String groupId) {
        return selections.findByIdGroupIdOrderByIdCapabilityAsc(groupId).stream()
                .map(row -> Capability.valueOf(row.getId().getCapability()))
                .toList();
    }

    public boolean isSelected(String groupId, Capability capability) {
        return selections.existsByIdGroupIdAndIdCapability(groupId, capability.code());
    }

    public void insertSelection(String groupId, Capability capability, String changedBy) {
        jdbc.update("INSERT INTO group_schema.capability_selection (group_id, capability) VALUES (?, ?)",
                groupId, capability.code());
        auditSelection(groupId, capability, true, changedBy);
    }

    public void deleteSelection(String groupId, Capability capability, String changedBy) {
        jdbc.update("DELETE FROM group_schema.capability_selection WHERE group_id = ? AND capability = ?",
                groupId, capability.code());
        auditSelection(groupId, capability, false, changedBy);
    }

    public boolean isEnabled(String groupId, Capability capability) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (
                    SELECT 1 FROM group_schema.capability_configuration
                    WHERE group_id = ? AND capability = ? AND enabled
                )
                """, Boolean.class, groupId, capability.code()));
    }

    public void setEnabled(String groupId, Capability capability, String changedBy, boolean enabled) {
        jdbc.update("""
                INSERT INTO group_schema.capability_configuration (group_id, capability, enabled)
                VALUES (?, ?, ?)
                ON CONFLICT (group_id, capability) DO UPDATE SET enabled = EXCLUDED.enabled
                """, groupId, capability.code(), enabled);
        jdbc.update("""
                INSERT INTO group_schema.capability_configuration_audit
                    (audit_id, group_id, capability, enabled, changed_by)
                VALUES (?, ?, ?, ?, ?)
                """, UUID.randomUUID(), groupId, capability.code(), enabled, changedBy);
    }

    private void auditSelection(String groupId, Capability capability, boolean selected, String changedBy) {
        jdbc.update("""
                INSERT INTO group_schema.capability_selection_audit
                    (audit_id, group_id, capability, selected, changed_by)
                VALUES (?, ?, ?, ?, ?)
                """, UUID.randomUUID(), groupId, capability.code(), selected, changedBy);
    }
}
