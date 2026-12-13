package com.posadvance.platform.price.api.dto.request;

import jakarta.validation.constraints.NotNull;
import lombok.*;

import java.time.LocalDateTime;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PriceHistoryReuseRequest {

    private String storeId;

    @NotNull(message = "Thời điểm bắt đầu (startsAt) không được để trống")
    private LocalDateTime startsAt;

    @NotNull(message = "Thời điểm kết thúc (endsAt) không được để trống")
    private LocalDateTime endsAt;
}
