package com.posadvance.platform.policy.api.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.*;

import java.io.Serializable;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/**
 * Danh sách toàn bộ các phiên bản của một PolicyDefinition (PM-07).
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PolicyVersionListResponse implements Serializable {

    private static final long serialVersionUID = 1L;

    @JsonProperty("policyId")
    private UUID policyId;

    @JsonProperty("versions")
    @Builder.Default
    private List<PolicyVersionResponse> versions = Collections.emptyList();

    public UUID getPolicyId() {
        return policyId;
    }

    public void setPolicyId(UUID policyId) {
        this.policyId = policyId;
    }

    public List<PolicyVersionResponse> getVersions() {
        return versions;
    }

    public void setVersions(List<PolicyVersionResponse> versions) {
        this.versions = versions != null ? Collections.unmodifiableList(versions) : Collections.emptyList();
    }
}
