package com.posadvance.platform.price.api.dto.management;

import java.util.List;

public record BulkPricePreviewResponse(
        int totalCount,
        int validCount,
        int invalidCount,
        List<BulkPriceItemPreviewDto> items
) {}

