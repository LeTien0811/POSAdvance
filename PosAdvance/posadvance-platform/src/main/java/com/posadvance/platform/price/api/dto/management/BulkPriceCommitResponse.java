package com.posadvance.platform.price.api.dto.management;

import java.time.LocalDateTime;

public record BulkPriceCommitResponse(
        int committedCount,
        LocalDateTime committedAt,
        String status,
        String message
) {}

