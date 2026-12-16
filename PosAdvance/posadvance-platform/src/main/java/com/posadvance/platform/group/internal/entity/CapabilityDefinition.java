package com.posadvance.platform.group.internal.entity;

import jakarta.persistence.*;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "capability_definition", schema = "group_schema")
@Getter
@NoArgsConstructor(access = lombok.AccessLevel.PROTECTED)
public class CapabilityDefinition {
    @Id
    @Column(length = 32)
    private String code;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false, length = 1000)
    private String description;

    @Column(nullable = false, length = 16)
    private String status;

    @Version
    private long version;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;
}
