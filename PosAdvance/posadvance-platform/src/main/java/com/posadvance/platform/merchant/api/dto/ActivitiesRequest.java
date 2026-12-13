package com.posadvance.platform.merchant.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class ActivitiesRequest {

    @NotBlank(message = "ID hoạt động không được để trống")
    private String activitiesId;

    @NotNull(message = "Trạng thái hoạt động không được để trống")
    private Boolean isPrimary;
}
