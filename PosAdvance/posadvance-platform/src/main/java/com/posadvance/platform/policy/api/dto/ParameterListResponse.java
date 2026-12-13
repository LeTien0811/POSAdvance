package com.posadvance.platform.policy.api.dto;

import java.math.BigDecimal;
import java.util.UUID;

import lombok.Builder;
import lombok.Getter;
import lombok.Setter;

@Builder
@Getter
@Setter
public class ParameterListResponse {
    UUID versionParameterId;
    String parameterKey;
    BigDecimal valueDecimal;
    Boolean valueBoolean;
    String valueText;
    String valueUnit;
}
