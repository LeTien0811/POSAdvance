package com.posadvance.platform.policy.internal.persistence.entity;

import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

/** Composite primary key of policy_version_parameter. */
public class PolicyVersionParameterId implements Serializable {
    private UUID versionId;
    private String parameterKey;

    public PolicyVersionParameterId() {
    }

    public PolicyVersionParameterId(UUID versionId, String parameterKey) {
        this.versionId = versionId;
        this.parameterKey = parameterKey;
    }

    public UUID getVersionId() {
        return versionId;
    }

    public String getParameterKey() {
        return parameterKey;
    }

    public void setVersionId(UUID versionId) {
        this.versionId = versionId;
    }

    public void setParameterKey(String parameterKey) {
        this.parameterKey = parameterKey;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other)
            return true;
        if (!(other instanceof PolicyVersionParameterId that))
            return false;
        return Objects.equals(versionId, that.versionId)
                && Objects.equals(parameterKey, that.parameterKey);
    }

    @Override
    public int hashCode() {
        return Objects.hash(versionId, parameterKey);
    }
}
