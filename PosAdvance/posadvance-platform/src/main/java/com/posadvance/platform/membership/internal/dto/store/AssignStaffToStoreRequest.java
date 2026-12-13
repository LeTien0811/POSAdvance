package com.posadvance.platform.membership.internal.dto.store;

import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AssignStaffToStoreRequest {

    @NotBlank(message = "Mã thành viên (membershipId) không được để trống")
    private String membershipId;

    private LocalDateTime effectiveFrom;

    private LocalDateTime effectiveTo;
}
