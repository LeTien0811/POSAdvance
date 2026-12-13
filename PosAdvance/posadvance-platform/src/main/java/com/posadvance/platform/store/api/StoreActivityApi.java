package com.posadvance.platform.store.api;

import java.util.List;

import com.posadvance.platform.merchant.api.dto.ActivitiesRequest;

/** Existing trusted onboarding operation; no new HTTP bypass. */
public interface StoreActivityApi {
    boolean matchStoreWithActivities(List<ActivitiesRequest> request, String storeId);
}
