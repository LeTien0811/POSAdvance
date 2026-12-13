package com.posadvance.platform.policy.api.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.*;

import java.io.Serializable;
import java.time.Instant;
import java.util.UUID;

/**
 * DTO chi tiết thông tin của một PolicyVersion (PM-07).
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PolicyVersionResponse implements Serializable {

    private static final long serialVersionUID = 1L;

    @JsonProperty("versionId")
    private UUID versionId;

    @JsonProperty("policyId")
    private UUID policyId;

    @JsonProperty("versionNo")
    private int versionNo;

    @JsonProperty("revision")
    private long revision;

    @JsonProperty("status")
    private String status;

    @JsonProperty("versionKind")
    private String versionKind; // "BASELINE" hoặc "TEMPORARY"

    @JsonProperty("effectiveFrom")
    private Instant effectiveFrom;

    @JsonProperty("effectiveTo")
    private Instant effectiveTo;

    @JsonProperty("contentHash")
    private String contentHash;

    @JsonProperty("parameterSchemaVersion")
    private int parameterSchemaVersion;

    @JsonProperty("formulaCode")
    private String formulaCode;

    @JsonProperty("formulaVersion")
    private Integer formulaVersion;

    @JsonProperty("createdAt")
    private Instant createdAt;

    @JsonProperty("submittedAt")
    private Instant submittedAt;

    @JsonProperty("approvedAt")
    private Instant approvedAt;

    @JsonProperty("publishedAt")
    private Instant publishedAt;

    @JsonProperty("sourceReference")
    private String sourceReference;

    public UUID getVersionId() {
        return versionId;
    }

    public void setVersionId(UUID versionId) {
        this.versionId = versionId;
    }

    public UUID getPolicyId() {
        return policyId;
    }

    public void setPolicyId(UUID policyId) {
        this.policyId = policyId;
    }

    public int getVersionNo() {
        return versionNo;
    }

    public void setVersionNo(int versionNo) {
        this.versionNo = versionNo;
    }

    public long getRevision() {
        return revision;
    }

    public void setRevision(long revision) {
        this.revision = revision;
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

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public Instant getSubmittedAt() {
        return submittedAt;
    }

    public void setSubmittedAt(Instant submittedAt) {
        this.submittedAt = submittedAt;
    }

    public Instant getApprovedAt() {
        return approvedAt;
    }

    public void setApprovedAt(Instant approvedAt) {
        this.approvedAt = approvedAt;
    }

    public Instant getPublishedAt() {
        return publishedAt;
    }

    public void setPublishedAt(Instant publishedAt) {
        this.publishedAt = publishedAt;
    }

    public String getSourceReference() {
        return sourceReference;
    }

    public void setSourceReference(String sourceReference) {
        this.sourceReference = sourceReference;
    }
}
