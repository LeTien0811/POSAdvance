package com.posadvance.platform.merchant.api.activities;

import java.util.*;

public interface MerchantActivityQueryApi {
    Set<String> existingIds(Collection<String> ids);

    Set<String> activeAssignedIds(String merchantId);
}
