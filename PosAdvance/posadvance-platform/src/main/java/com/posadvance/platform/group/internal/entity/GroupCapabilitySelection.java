package com.posadvance.platform.group.internal.entity;

import jakarta.persistence.*;
import java.io.Serializable;

@Entity
@Table(name = "capability_selection", schema = "group_schema")
public class GroupCapabilitySelection {
    @EmbeddedId
    private Id id;

    protected GroupCapabilitySelection() {}

    public GroupCapabilitySelection(Id id) {
        this.id = id;
    }

    @Embeddable
    public record Id(@Column(name = "group_id", nullable = false) String groupId,
                     @Column(name = "capability", nullable = false, length = 32) String capability)
            implements Serializable {}
}
