package com.posadvance.platform.policy.api;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.*;

import java.io.Serializable;
import java.math.BigDecimal;
import java.util.Collections;
import java.util.Map;

/**
 * Dữ liệu đầu vào cho Formula Execution (PM-08).
 * Tách biệt rõ ràng:
 * - Runtime Facts: Dữ liệu thực tế từ nghiệp vụ (đã được xác minh).
 * - Static Policy Parameters: Tham số tĩnh quản lý bởi PolicyVersion.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class FormulaExecutionInput<I> implements Serializable {

    private static final long serialVersionUID = 1L;

    @JsonProperty("facts")
    private I facts;

    @JsonProperty("parameters")
    @Builder.Default
    private Map<String, Object> parameters = Collections.emptyMap();

    public static <T> FormulaExecutionInput<T> of(T facts, Map<String, Object> parameters) {
        return FormulaExecutionInput.<T>builder()
                .facts(facts)
                .parameters(parameters != null ? parameters : Collections.emptyMap())
                .build();
    }

    public static <T> FormulaExecutionInput<T> of(T facts) {
        return of(facts, Collections.emptyMap());
    }

    public I getFacts() {
        return facts;
    }

    public void setFacts(I facts) {
        this.facts = facts;
    }

    public Map<String, Object> getParameters() {
        return parameters;
    }

    public void setParameters(Map<String, Object> parameters) {
        this.parameters = parameters != null ? Collections.unmodifiableMap(parameters) : Collections.emptyMap();
    }

    public BigDecimal getDecimalParam(String key) {
        if (parameters == null || key == null) return null;
        Object val = parameters.get(key);
        if (val instanceof BigDecimal dec) return dec;
        if (val instanceof Number num) return BigDecimal.valueOf(num.doubleValue());
        if (val instanceof String str && !str.isBlank()) return new BigDecimal(str.trim());
        return null;
    }

    public Boolean getBooleanParam(String key) {
        if (parameters == null || key == null) return null;
        Object val = parameters.get(key);
        if (val instanceof Boolean b) return b;
        if (val instanceof String str) return Boolean.parseBoolean(str.trim());
        return null;
    }

    public String getTextParam(String key) {
        if (parameters == null || key == null) return null;
        Object val = parameters.get(key);
        return val != null ? val.toString() : null;
    }
}
