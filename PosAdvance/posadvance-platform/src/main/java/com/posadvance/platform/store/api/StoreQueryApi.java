package com.posadvance.platform.store.api;

import com.posadvance.platform.store.api.dto.StoreSearchRequest;
import com.posadvance.platform.store.api.dto.StoreStatus;
import com.posadvance.platform.store.api.dto.StoreSummaryDto;

import java.util.*;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface StoreQueryApi {

    Optional<StoreSummaryDto> findStoreById(String storeId);

    Map<String, StoreSummaryDto> findStoresByIds(Collection<String> storeIds);

    StoreStatus findStatus(String storeId);

    Optional<String> findStoreTimeZone(String storeId);


    boolean isActiveStoreCreatedBy(String storeId, String assignmentId);

    StoreSummaryDto lockActiveStore(String storeId);

    Page<StoreSummaryDto> search(
        StoreSearchRequest request,
        Pageable pageable
);

    /** Chỉ tìm trong danh sách Store mà caller đã xác minh quyền xem. */
    Page<StoreSummaryDto> searchInStores(Collection<String> storeIds, StoreSearchRequest request, Pageable pageable);
    void requireCreatedForBinding(String storeId, String workingId);
}
