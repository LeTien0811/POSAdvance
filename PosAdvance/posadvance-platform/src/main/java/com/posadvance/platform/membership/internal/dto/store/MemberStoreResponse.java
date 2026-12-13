package com.posadvance.platform.membership.internal.dto.store;

import java.time.LocalDateTime;

public record MemberStoreResponse(String storeId,
        String storeName,
        String storeAddress,
        String storePhone,
        LocalDateTime effectiveFrom,
        LocalDateTime effectiveTo) {
}