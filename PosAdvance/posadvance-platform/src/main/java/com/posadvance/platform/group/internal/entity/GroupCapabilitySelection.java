package com.posadvance.platform.group.internal.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.io.Serializable;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Lựa chọn capability của Group; ánh xạ đúng bảng capability_selection hiện hữu (V5_52). */
@Entity(name = "GroupCapabilitySelection")
@Table(name = "capability_selection", schema = "group_schema")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class GroupCapabilitySelection {
    @EmbeddedId
    private Id id;

    @Embeddable
    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @EqualsAndHashCode
    public static class Id implements Serializable {
        @Column(name = "group_id", nullable = false, length = 255)
        private String groupId;

        @Column(name = "capability", nullable = false, length = 64)
        private String capability;
    }
}
