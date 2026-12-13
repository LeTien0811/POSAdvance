package com.posadvance.platform.store.api;

import com.posadvance.platform.store.api.dto.StoreCreateRequest;
import com.posadvance.platform.store.api.dto.StoreStatus;
import com.posadvance.platform.store.api.dto.StoreSummaryDto;
import com.posadvance.platform.store.api.dto.StoreUpdateRequest;

public interface StoreWriteApi {
    
    StoreSummaryDto createInitialStore(StoreCreateRequest request, String merchant, String memberId);

    StoreSummaryDto createStore(StoreCreateRequest request, String merchant, String memberId);

    StoreSummaryDto updateProfile(String storeId, StoreUpdateRequest request, String merchantId, String memberId);

    StoreSummaryDto updateStatus(String storeId, StoreStatus status, String merchant, String memberId);
}
