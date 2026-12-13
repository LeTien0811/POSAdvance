package com.posadvance.platform.store.internal.service;

import com.posadvance.platform.store.api.StoreActivityApi;
import com.posadvance.platform.store.internal.entity.StoreBusinessActivities;
import com.posadvance.platform.store.internal.repository.StoreBusinessActivitiesRepository;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.merchant.api.activities.MerchantActivityQueryApi;
import com.posadvance.platform.merchant.api.dto.ActivitiesRequest;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import lombok.RequiredArgsConstructor;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
class StoreActivityService implements StoreActivityApi {
    private final StoreBusinessActivitiesRepository storeBusinessActivitiesRepository;
    private final MerchantActivityQueryApi activityCatalog;

    @Transactional
    public boolean matchStoreWithActivities(List<ActivitiesRequest> request, String storeId) {
        Set<String> requestedIds = request.stream()
                .map(ActivitiesRequest::getActivitiesId)
                .collect(Collectors.toSet());

        if (requestedIds.size() < request.size()) {
            throw new BusinessException("Danh sách hoạt động kinh doanh có dữ liệu trùng lặp", HttpStatus.CONFLICT);
        }

        var activities = activityCatalog.existingIds(requestedIds);
        if (activities.size() != requestedIds.size()) {
            throw new BusinessException("Hoạt động bạn vừa chọn không tồn tại", HttpStatus.BAD_REQUEST);
        }

        long primaryCountInRequest = request.stream().filter(ActivitiesRequest::getIsPrimary).count();
        if (primaryCountInRequest > 1) {
            throw new BusinessException("Chỉ được phép chọn 1 hoạt động kinh doanh chính", HttpStatus.CONFLICT);
        }

        if (primaryCountInRequest == 1) {
            boolean alreadyHasPrimaryInDb = storeBusinessActivitiesRepository.existsByStoreIdAndIsPrimaryTrue(storeId);
            if (alreadyHasPrimaryInDb) {
                throw new BusinessException("Cửa hàng này đã có hoạt động kinh doanh chính rồi", HttpStatus.CONFLICT);
            }
        }

        List<String> alreadyMappedIds = storeBusinessActivitiesRepository.findActivitiesIdByStoreId(storeId);

        List<StoreBusinessActivities> storeBusinessActivities = request.stream()
                .filter(act -> !alreadyMappedIds.contains(act.getActivitiesId()))
                .map(activity -> StoreBusinessActivities.builder()
                        .storeId(storeId)
                        .activitiesId(activity.getActivitiesId())
                        .isPrimary(activity.getIsPrimary())
                        .build())
                .toList();

        if (!storeBusinessActivities.isEmpty()) {
            storeBusinessActivitiesRepository.saveAll(storeBusinessActivities);
        }
        return true;
    }
}
