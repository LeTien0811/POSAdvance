package com.posadvance.platform.policy.api.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.*;

import java.io.Serializable;
import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/**
 * Snapshot lịch sử bất biến của một PolicyVersion đã xuất bản/phê duyệt (PM-07).
 * Phục vụ việc replay và kiểm toán lịch sử chính xác với các tham số tại thời điểm áp dụng.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PolicyHistoricalSnapshot implements Serializable {

    private static final long serialVersionUID = 1L;

    @JsonProperty("policyId")
    private UUID policyId;

    @JsonProperty("policyCode")
    private String policyCode;

    @JsonProperty("ruleTypeCode")
    private String ruleTypeCode;

    @JsonProperty("versionId")
    private UUID versionId;

    @JsonProperty("versionNo")
    private int versionNo;

    @JsonProperty("status")
    private String status;

    @JsonProperty("versionKind")
    private String versionKind; // "BASELINE" hoặc "TEMPORARY"

    @JsonProperty("revision")
    private long revision;

    @JsonProperty("parameterSchemaVersion")
    private int parameterSchemaVersion;

    @JsonProperty("formulaCode")
    private String formulaCode;

    @JsonProperty("formulaVersion")
    private Integer formulaVersion;

    @JsonProperty("contentHash")
    private String contentHash;

    @JsonProperty("effectiveFrom")
    private Instant effectiveFrom;

    @JsonProperty("effectiveTo")
    private Instant effectiveTo;

    @JsonProperty("publishedAt")
    private Instant publishedAt;

    @JsonProperty("createdBy")
    private UUID createdBy;

    @JsonProperty("updatedBy")
    private UUID updatedBy;

    @JsonProperty("basedOnSourceVersionId")
    private UUID basedOnSourceVersionId;

    @JsonProperty("sourceReference")
    private String sourceReference;

    @JsonProperty("parameters")
    @Builder.Default
    private List<ParameterDraftInput> parameters = Collections.emptyList();

    public UUID getPolicyId() {
        return policyId;
    }

    public void setPolicyId(UUID policyId) {
        this.policyId = policyId;
    }

    public String getPolicyCode() {
        return policyCode;
    }

    public void setPolicyCode(String policyCode) {
        this.policyCode = policyCode;
    }

    public String getRuleTypeCode() {
        return ruleTypeCode;
    }

    public void setRuleTypeCode(String ruleTypeCode) {
        this.ruleTypeCode = ruleTypeCode;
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

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getVersionKind() {
        return versionKind;
    }

    public void setVersionKind(String versionKind) {
        this.versionKind = versionKind;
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

    public String getContentHash() {
        return contentHash;
    }

    public void setContentHash(String contentHash) {
        this.contentHash = contentHash;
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

    public Instant getPublishedAt() {
        return publishedAt;
    }

    public void setPublishedAt(Instant publishedAt) {
        this.publishedAt = publishedAt;
    }

    public UUID getCreatedBy() {
        return createdBy;
    }

    public void setCreatedBy(UUID createdBy) {
        this.createdBy = createdBy;
    }

    public UUID getUpdatedBy() {
        return updatedBy;
    }

    public void setUpdatedBy(UUID updatedBy) {
        this.updatedBy = updatedBy;
    }

    public UUID getBasedOnSourceVersionId() {
        return basedOnSourceVersionId;
    }

    public void setBasedOnSourceVersionId(UUID basedOnSourceVersionId) {
        this.basedOnSourceVersionId = basedOnSourceVersionId;
    }

    public String getSourceReference() {
        return sourceReference;
    }

    public void setSourceReference(String sourceReference) {
        this.sourceReference = sourceReference;
    }

    public List<ParameterDraftInput> getParameters() {
        return parameters;
    }

    public void setParameters(List<ParameterDraftInput> parameters) {
        this.parameters = parameters != null ? Collections.unmodifiableList(parameters) : Collections.emptyList();
    }
}
