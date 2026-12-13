package com.posadvance.platform.admin.internal.persistence.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;

@Entity
@Getter
@Setter
@Table(name = "platform_setting", schema = "admin_schema")
public class PlatformSettingEntity {
    @Id
    @Column(name = "setting_key", nullable = false, length = 128)
    private String key;
    @Column(name = "value_type", nullable = false, length = 16, updatable = false)
    private String type;
    @Column(name = "value_text", nullable = false, length = 512)
    private String value;
    @Version
    @Column(name = "revision", nullable = false)
    private long revision;
    @Column(name = "updated_by", nullable = false, length = 128)
    private String updatedBy;
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

}
