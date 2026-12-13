package com.posadvance.platform.policy.api;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.EqualsAndHashCode;

import java.io.Serializable;
import java.util.Objects;

/**
 * Định danh duy nhất và bất biến của một Formula trong PosAdvance (PM-08).
 * Quản lý cặp (formulaCode + formulaVersion).
 * Độc lập hoàn toàn với PolicyVersion.versionNo và ParameterSchemaVersion.
 */
@EqualsAndHashCode
public final class FormulaKey implements Serializable, Comparable<FormulaKey> {

    private static final long serialVersionUID = 1L;

    @JsonProperty("formulaCode")
    private final String formulaCode;

    @JsonProperty("formulaVersion")
    private final int formulaVersion;

    public FormulaKey(
            @JsonProperty("formulaCode") String formulaCode,
            @JsonProperty("formulaVersion") int formulaVersion) {
        if (formulaCode == null || formulaCode.isBlank()) {
            throw new IllegalArgumentException("formulaCode không được để trống");
        }
        if (formulaVersion < 1) {
            throw new IllegalArgumentException("formulaVersion phải lớn hơn hoặc bằng 1, thực tế: " + formulaVersion);
        }
        this.formulaCode = formulaCode.trim().toUpperCase();
        this.formulaVersion = formulaVersion;
    }

    public static FormulaKey of(String formulaCode, Integer formulaVersion) {
        if (formulaVersion == null) {
            throw new IllegalArgumentException("formulaVersion không được null");
        }
        return new FormulaKey(formulaCode, formulaVersion);
    }

    public String getFormulaCode() {
        return formulaCode;
    }

    public int getFormulaVersion() {
        return formulaVersion;
    }

    @Override
    public String toString() {
        return formulaCode + ":v" + formulaVersion;
    }

    @Override
    public int compareTo(FormulaKey other) {
        Objects.requireNonNull(other, "other FormulaKey");
        int codeComparison = this.formulaCode.compareTo(other.formulaCode);
        if (codeComparison != 0) {
            return codeComparison;
        }
        return Integer.compare(this.formulaVersion, other.formulaVersion);
    }
}
