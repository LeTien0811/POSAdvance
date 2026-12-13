package com.posadvance.platform.policy.api.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.*;

/**
 * Đại diện cho một vi phạm validation cụ thể của cấu hình quy tắc hoặc tham số.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ValidationViolation {

    @JsonProperty("field")
    private String field;

    @JsonProperty("parameterKey")
    private String parameterKey;

    @JsonProperty("code")
    private String code;

    @JsonProperty("message")
    private String message;

    public String getField() {
        return field;
    }

    public void setField(String field) {
        this.field = field;
    }

    public String getParameterKey() {
        return parameterKey;
    }

    public void setParameterKey(String parameterKey) {
        this.parameterKey = parameterKey;
    }

    public String getCode() {
        return code;
    }

    public void setCode(String code) {
        this.code = code;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }
}
