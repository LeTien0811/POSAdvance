package com.posadvance.platform.policy.api;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.*;

import java.io.Serializable;
import java.math.RoundingMode;
import java.util.Collections;
import java.util.Objects;
import java.util.Set;

/**
 * Metadata định nghĩa đặc tả của một Formula đã đăng ký (PM-08).
 * Mô tả các RuleType hỗ trợ, SchemaVersion tương thích, yêu cầu runtime facts và quy tắc làm tròn.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class FormulaDefinition implements Serializable {

    private static final long serialVersionUID = 1L;

    @JsonProperty("key")
    private FormulaKey key;

    @JsonProperty("name")
    private String name;

    @JsonProperty("description")
    private String description;

    @JsonProperty("supportedRuleTypes")
    @Builder.Default
    private Set<String> supportedRuleTypes = Collections.emptySet();

    @JsonProperty("compatibleParameterSchemaVersions")
    @Builder.Default
    private Set<Integer> compatibleParameterSchemaVersions = Collections.emptySet();

    @JsonProperty("requiredRuntimeFacts")
    @Builder.Default
    private Set<String> requiredRuntimeFacts = Collections.emptySet();

    @JsonProperty("supportedCurrencies")
    @Builder.Default
    private Set<String> supportedCurrencies = Collections.emptySet();

    @JsonProperty("supportedUnits")
    @Builder.Default
    private Set<String> supportedUnits = Collections.emptySet();

    @JsonProperty("defaultScale")
    @Builder.Default
    private int defaultScale = 2;

    @JsonProperty("defaultRoundingMode")
    @Builder.Default
    private RoundingMode defaultRoundingMode = RoundingMode.HALF_UP;

    public FormulaKey getKey() {
        return key;
    }

    public void setKey(FormulaKey key) {
        this.key = key;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public Set<String> getSupportedRuleTypes() {
        return supportedRuleTypes;
    }

    public void setSupportedRuleTypes(Set<String> supportedRuleTypes) {
        this.supportedRuleTypes = supportedRuleTypes != null ? Collections.unmodifiableSet(supportedRuleTypes) : Collections.emptySet();
    }

    public Set<Integer> getCompatibleParameterSchemaVersions() {
        return compatibleParameterSchemaVersions;
    }

    public void setCompatibleParameterSchemaVersions(Set<Integer> compatibleParameterSchemaVersions) {
        this.compatibleParameterSchemaVersions = compatibleParameterSchemaVersions != null ? Collections.unmodifiableSet(compatibleParameterSchemaVersions) : Collections.emptySet();
    }

    public Set<String> getRequiredRuntimeFacts() {
        return requiredRuntimeFacts;
    }

    public void setRequiredRuntimeFacts(Set<String> requiredRuntimeFacts) {
        this.requiredRuntimeFacts = requiredRuntimeFacts != null ? Collections.unmodifiableSet(requiredRuntimeFacts) : Collections.emptySet();
    }

    public Set<String> getSupportedCurrencies() {
        return supportedCurrencies;
    }

    public void setSupportedCurrencies(Set<String> supportedCurrencies) {
        this.supportedCurrencies = supportedCurrencies != null ? Collections.unmodifiableSet(supportedCurrencies) : Collections.emptySet();
    }

    public Set<String> getSupportedUnits() {
        return supportedUnits;
    }

    public void setSupportedUnits(Set<String> supportedUnits) {
        this.supportedUnits = supportedUnits != null ? Collections.unmodifiableSet(supportedUnits) : Collections.emptySet();
    }

    public int getDefaultScale() {
        return defaultScale;
    }

    public void setDefaultScale(int defaultScale) {
        this.defaultScale = defaultScale;
    }

    public RoundingMode getDefaultRoundingMode() {
        return defaultRoundingMode;
    }

    public void setDefaultRoundingMode(RoundingMode defaultRoundingMode) {
        this.defaultRoundingMode = defaultRoundingMode != null ? defaultRoundingMode : RoundingMode.HALF_UP;
    }
}
