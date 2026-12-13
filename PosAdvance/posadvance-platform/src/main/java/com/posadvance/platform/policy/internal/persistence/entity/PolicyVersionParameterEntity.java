package com.posadvance.platform.policy.internal.persistence.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.UUID;

import org.springframework.data.domain.Persistable;

import java.math.BigDecimal;

@Entity
@Table(name = "policy_version_parameter", schema = "policy_schema", uniqueConstraints = {
        @UniqueConstraint(name = "uk_policy_version_parameter", columnNames = { "version_id", "parameter_key" })
}, indexes = {

})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PolicyVersionParameterEntity implements Persistable<UUID> {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "version_parameter_id", nullable = false, updatable = false)
    private UUID id;

    @Transient
    @Builder.Default
    private boolean isNewEntity = true;

    @Override
    public boolean isNew() {
        return isNewEntity;
    }

    @PostPersist
    @PostLoad
    void markNotNew() {
        this.isNewEntity = false;
    }

    @Column(name = "version_id", nullable = false)
    private UUID versionId;

    @Column(name = "parameter_key", nullable = false)
    private String parameterKey;

    @Column(name = "value_decimal", precision = 24, scale = 8)
    private BigDecimal valueDecimal;

    @Column(name = "value_boolean")
    private Boolean valueBoolean;

    @Column(name = "value_text", columnDefinition = "text", nullable = true)
    private String valueText;

    @Column(name = "value_unit", length = 32)
    private String valueUnit;

    @PrePersist
    @PreUpdate
    void validateTypedValue() {
        if (id == null || versionId == null || parameterKey == null || parameterKey.isBlank())
            throw new IllegalArgumentException("Invalid parameter identity");
        int count = (valueDecimal != null ? 1 : 0) + (valueBoolean != null ? 1 : 0) + (valueText != null ? 1 : 0);
        if (count != 1 || (valueUnit != null && valueDecimal == null))
            throw new IllegalArgumentException("Exactly one typed value; unit requires decimal");
    }
}
