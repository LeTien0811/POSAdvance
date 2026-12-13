package com.posadvance.platform.policy.api.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.*;

import java.util.Set;

/**
 * Response tóm tắt thông tin của một RuleType trong Registry.
 * Giữ nguyên tính tương thích với PolicyDefinition (policyKind, mergeStrategy nằm tại PolicyDefinition).
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class RuleTypeSummaryResponse {

    @JsonProperty("ruleTypeCode")
    private String ruleTypeCode;

    @JsonProperty("domain")
    private String domain;

    @JsonProperty("description")
    private String description;

    @JsonProperty("defaultPolicyKind")
    private String defaultPolicyKind;

    @JsonProperty("allowedPolicyKinds")
    private Set<String> allowedPolicyKinds;

    @JsonProperty("defaultMergeStrategy")
    private String defaultMergeStrategy;

    @JsonProperty("allowedMergeStrategies")
    private Set<String> allowedMergeStrategies;

    @JsonProperty("allowedOwnerScopes")
    private Set<String> allowedOwnerScopes;

    @JsonProperty("schemaVersion")
    private int schemaVersion;

    @JsonProperty("implementationStatus")
    private String implementationStatus;

    @JsonProperty("resolutionSemantics")
    private String resolutionSemantics;

    @JsonProperty("requiresFormula")
    private boolean requiresFormula;

    @JsonProperty("supportedFormulaCodes")
    private Set<String> supportedFormulaCodes;

    public String getRuleTypeCode() {
        return ruleTypeCode;
    }

    public void setRuleTypeCode(String ruleTypeCode) {
        this.ruleTypeCode = ruleTypeCode;
    }

    public String getDomain() {
        return domain;
    }

    public void setDomain(String domain) {
        this.domain = domain;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getDefaultPolicyKind() {
        return defaultPolicyKind;
    }

    public void setDefaultPolicyKind(String defaultPolicyKind) {
        this.defaultPolicyKind = defaultPolicyKind;
    }

    public Set<String> getAllowedPolicyKinds() {
        return allowedPolicyKinds;
    }

    public void setAllowedPolicyKinds(Set<String> allowedPolicyKinds) {
        this.allowedPolicyKinds = allowedPolicyKinds;
    }

    public String getDefaultMergeStrategy() {
        return defaultMergeStrategy;
    }

    public void setDefaultMergeStrategy(String defaultMergeStrategy) {
        this.defaultMergeStrategy = defaultMergeStrategy;
    }

    public Set<String> getAllowedMergeStrategies() {
        return allowedMergeStrategies;
    }

    public void setAllowedMergeStrategies(Set<String> allowedMergeStrategies) {
        this.allowedMergeStrategies = allowedMergeStrategies;
    }

    public Set<String> getAllowedOwnerScopes() {
        return allowedOwnerScopes;
    }

    public void setAllowedOwnerScopes(Set<String> allowedOwnerScopes) {
        this.allowedOwnerScopes = allowedOwnerScopes;
    }

    public int getSchemaVersion() {
        return schemaVersion;
    }

    public void setSchemaVersion(int schemaVersion) {
        this.schemaVersion = schemaVersion;
    }

    public String getImplementationStatus() {
        return implementationStatus;
    }

    public void setImplementationStatus(String implementationStatus) {
        this.implementationStatus = implementationStatus;
    }

    public String getResolutionSemantics() {
        return resolutionSemantics;
    }

    public void setResolutionSemantics(String resolutionSemantics) {
        this.resolutionSemantics = resolutionSemantics;
    }

    public boolean isRequiresFormula() {
        return requiresFormula;
    }

    public void setRequiresFormula(boolean requiresFormula) {
        this.requiresFormula = requiresFormula;
    }

    public Set<String> getSupportedFormulaCodes() {
        return supportedFormulaCodes;
    }

    public void setSupportedFormulaCodes(Set<String> supportedFormulaCodes) {
        this.supportedFormulaCodes = supportedFormulaCodes;
    }
}
