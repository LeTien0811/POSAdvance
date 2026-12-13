package com.posadvance.platform.policy.api;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.*;

import java.io.Serializable;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Kết quả tính toán thuần túy của Formula (PM-08).
 * Không thay thế PolicyEvaluationResponse của PM-04.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class FormulaResult<O> implements Serializable {

    private static final long serialVersionUID = 1L;

    @JsonProperty("formulaKey")
    private FormulaKey formulaKey;

    @JsonProperty("success")
    private boolean success;

    @JsonProperty("value")
    private O value;

    @JsonProperty("errorCode")
    private String errorCode;

    @JsonProperty("errorMessage")
    private String errorMessage;

    @JsonProperty("diagnostics")
    @Builder.Default
    private Map<String, Object> diagnostics = Collections.emptyMap();

    public static <T> FormulaResult<T> success(FormulaKey key, T value, Map<String, Object> diagnostics) {
        return FormulaResult.<T>builder()
                .formulaKey(key)
                .success(true)
                .value(value)
                .diagnostics(diagnostics != null ? Collections.unmodifiableMap(new LinkedHashMap<>(diagnostics)) : Collections.emptyMap())
                .build();
    }

    public static <T> FormulaResult<T> success(FormulaKey key, T value) {
        return success(key, value, Collections.emptyMap());
    }

    public static <T> FormulaResult<T> failure(FormulaKey key, String errorCode, String errorMessage) {
        return FormulaResult.<T>builder()
                .formulaKey(key)
                .success(false)
                .errorCode(errorCode)
                .errorMessage(errorMessage)
                .diagnostics(Collections.emptyMap())
                .build();
    }

    public FormulaKey getFormulaKey() {
        return formulaKey;
    }

    public void setFormulaKey(FormulaKey formulaKey) {
        this.formulaKey = formulaKey;
    }

    public boolean isSuccess() {
        return success;
    }

    public void setSuccess(boolean success) {
        this.success = success;
    }

    public O getValue() {
        return value;
    }

    public void setValue(O value) {
        this.value = value;
    }

    public String getErrorCode() {
        return errorCode;
    }

    public void setErrorCode(String errorCode) {
        this.errorCode = errorCode;
    }

    public String getErrorMessage() {
        return errorMessage;
    }

    public void setErrorMessage(String errorMessage) {
        this.errorMessage = errorMessage;
    }

    public Map<String, Object> getDiagnostics() {
        return diagnostics;
    }

    public void setDiagnostics(Map<String, Object> diagnostics) {
        this.diagnostics = diagnostics != null ? Collections.unmodifiableMap(diagnostics) : Collections.emptyMap();
    }
}
