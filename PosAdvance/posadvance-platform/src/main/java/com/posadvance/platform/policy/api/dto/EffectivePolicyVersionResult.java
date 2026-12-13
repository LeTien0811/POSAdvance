package com.posadvance.platform.policy.api.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.*;

import java.io.Serializable;
import java.time.Instant;
import java.util.UUID;

/**
 * Kết quả tra cứu phiên bản PolicyVersion có hiệu lực tại một thời điểm (PM-07).
 * Phân biệt rõ giữa BASELINE (effectiveTo = NULL) và TEMPORARY (effectiveTo != NULL).
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class EffectivePolicyVersionResult implements Serializable {

    private static final long serialVersionUID = 1L;

    @JsonProperty("policyId")
    private UUID policyId;

    @JsonProperty("versionId")
    private UUID versionId;

    @JsonProperty("versionNo")
    private int versionNo;

    @JsonProperty("versionKind")
    private String versionKind; // "BASELINE" hoặc "TEMPORARY"

    @JsonProperty("effectiveFrom")
    private Instant effectiveFrom;

    @JsonProperty("effectiveTo")
    private Instant effectiveTo;

    @JsonProperty("contentHash")
    private String contentHash;

    @JsonProperty("revision")
    private long revision;

    @JsonProperty("parameterSchemaVersion")
    private int parameterSchemaVersion;

    @JsonProperty("formulaCode")
    private String formulaCode;

    @JsonProperty("formulaVersion")
    private Integer formulaVersion;

    public UUID getPolicyId() {
        return policyId;
    }

    public void setPolicyId(UUID policyId) {
        this.policyId = policyId;
    }

    public UUID getVersionId() {
        return versionId;
    }

    public void setVersionId(UUID versionId) {
        this.versionId = versionId;
    }

    public int getVersionNo() {
        return versionNo;
    }

    public void setVersionNo(int versionNo) {
        this.versionNo = versionNo;
    }

    public String getVersionKind() {
        return versionKind;
    }

    public void setVersionKind(String versionKind) {
        this.versionKind = versionKind;
    }

    public Instant getEffectiveFrom() {
        return effectiveFrom;
    }

    public void setEffectiveFrom(Instant effectiveFrom) {
        this.effectiveFrom = effectiveFrom;
    }

    public Instant getEffectiveTo() {
        return effectiveTo;
    }

    public void setEffectiveTo(Instant effectiveTo) {
        this.effectiveTo = effectiveTo;
    }

    public String getContentHash() {
        return contentHash;
    }

    public void setContentHash(String contentHash) {
        this.contentHash = contentHash;
    }

    public long getRevision() {
        return revision;
    }

    public void setRevision(long revision) {
        this.revision = revision;
    }

    public int getParameterSchemaVersion() {
        return parameterSchemaVersion;
    }

    public void setParameterSchemaVersion(int parameterSchemaVersion) {
        this.parameterSchemaVersion = parameterSchemaVersion;
    }

    public String getFormulaCode() {
        return formulaCode;
    }

    public void setFormulaCode(String formulaCode) {
        this.formulaCode = formulaCode;
    }

    public Integer getFormulaVersion() {
        return formulaVersion;
    }

    public void setFormulaVersion(Integer formulaVersion) {
        this.formulaVersion = formulaVersion;
    }
}
