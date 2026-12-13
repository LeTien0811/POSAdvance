package com.posadvance.platform.policy.api.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.*;

import java.io.Serializable;

/**
 * Thể hiện sự khác biệt giữa hai tham số tĩnh của hai PolicyVersion (PM-10).
 * DiffStatus: ADDED, REMOVED, CHANGED, UNCHANGED.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ParameterDifference implements Serializable {

    private String currentValueType;
    private String candidateValueType;
    private boolean currentPresent;
    private boolean candidatePresent;
    private boolean schemaCompatible;

    private static final long serialVersionUID = 1L;

    @JsonProperty("parameterKey")
    private String parameterKey;

    @JsonProperty("valueType")
    private String valueType; // "DECIMAL", "BOOLEAN", "TEXT"

    @JsonProperty("currentValue")
    private Object currentValue;

    @JsonProperty("candidateValue")
    private Object candidateValue;

    @JsonProperty("currentUnit")
    private String currentUnit;

    @JsonProperty("candidateUnit")
    private String candidateUnit;

    @JsonProperty("diffStatus")
    private String diffStatus; // "ADDED", "REMOVED", "CHANGED", "UNCHANGED"

    public String getParameterKey() {
        return parameterKey;
    }

    public void setParameterKey(String parameterKey) {
        this.parameterKey = parameterKey;
    }

    public String getValueType() {
        return valueType;
    }

    public void setValueType(String valueType) {
        this.valueType = valueType;
    }

    public Object getCurrentValue() {
        return currentValue;
    }

    public void setCurrentValue(Object currentValue) {
        this.currentValue = currentValue;
    }

    public Object getCandidateValue() {
        return candidateValue;
    }

    public void setCandidateValue(Object candidateValue) {
        this.candidateValue = candidateValue;
    }

    public String getCurrentUnit() {
        return currentUnit;
    }

    public void setCurrentUnit(String currentUnit) {
        this.currentUnit = currentUnit;
    }

    public String getCandidateUnit() {
        return candidateUnit;
    }

    public void setCandidateUnit(String candidateUnit) {
        this.candidateUnit = candidateUnit;
    }

    public String getDiffStatus() {
        return diffStatus;
    }

    public void setDiffStatus(String diffStatus) {
        this.diffStatus = diffStatus;
    }
}
