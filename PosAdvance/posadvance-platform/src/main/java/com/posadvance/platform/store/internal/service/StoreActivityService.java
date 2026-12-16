package com.posadvance.platform.store.internal.service;

import com.posadvance.platform.store.api.StoreActivityApi;
import com.posadvance.platform.store.api.StoreQueryApi;
import com.posadvance.platform.store.internal.entity.StoreBusinessActivities;
import com.posadvance.platform.store.internal.repository.StoreBusinessActivitiesRepository;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.merchant.api.activities.MerchantActivityQueryApi;
import com.posadvance.platform.merchant.api.dto.ActivitiesRequest;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;
import com.posadvance.platform.merchant.api.merchant.MerchantStoreAssignmentApi;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import lombok.RequiredArgsConstructor;
import java.util.*;

@Service
@RequiredArgsConstructor
class StoreActivityService implements StoreActivityApi {
    private final StoreBusinessActivitiesRepository storeBusinessActivitiesRepository;
    private final MerchantActivityQueryApi activityCatalog;
    private final MerchantStoreAssignmentApi merchantStoreBindings;
    private final MerchantQueryApi merchants;
    private final StoreQueryApi stores;

    @Transactional
    public boolean matchStoreWithActivities(List<ActivitiesRequest> request, String storeId) {

        if (storeId == null || storeId.isBlank()) {
            throw new BusinessException("Thiếu mã cửa hàng để gán hoạt động kinh doanh", HttpStatus.BAD_REQUEST);
        }
        if (request == null || request.isEmpty()) {
            throw new BusinessException("Danh sách hoạt động kinh doanh không được để trống", HttpStatus.BAD_REQUEST);
        }

        // Chuẩn hóa và kiểm tra từng phần tử trước khi truy vấn DB để tránh NPE hoặc dữ
        // liệu rỗng.
        Set<String> requestedIds = new LinkedHashSet<>();

        long primaryCountInRequest = 0;
        for (ActivitiesRequest item : request) {
            if (item == null || item.getActivitiesId() == null || item.getActivitiesId().isBlank()
                    || item.getIsPrimary() == null) {
                throw new BusinessException("Dữ liệu hoạt động kinh doanh không hợp lệ", HttpStatus.BAD_REQUEST);
            }
            String normalizedId = item.getActivitiesId().trim();
            if (!requestedIds.add(normalizedId)) {
                throw new BusinessException("Danh sách hoạt động kinh doanh có dữ liệu trùng lặp", HttpStatus.CONFLICT);
            }
            if (Boolean.TRUE.equals(item.getIsPrimary())) {
                primaryCountInRequest++;
            }
        }

        var merchantStoreBinding = merchantStoreBindings.findActiveAssignmentByStoreId(storeId)
                .orElseThrow(() -> new BusinessException("Cửa hàng không thuộc merchant", HttpStatus.FORBIDDEN));

        String merchantId = merchantStoreBinding.merchantId();

        // bao toan thu tu khoa merchant -> binding
        merchants.lockActiveMerchant(merchantId);
        merchantStoreBindings.lockActiveBinding(merchantId, storeId);
        // Inactive/CLOSED Store must not receive new activities (lock order:
        // merchant -> binding -> store, consistent with onboarding flow).
        stores.lockActiveStore(storeId);

        if (!activityCatalog.existingIds(requestedIds).containsAll(requestedIds)) {
            throw new BusinessException("Hoạt động bạn vừa chọn không tồn tại", HttpStatus.BAD_REQUEST);
        }

        Set<String> allowedActivityIds = activityCatalog.activeAssignedIds(merchantId);

        if (!allowedActivityIds.containsAll(requestedIds)) {
            throw new BusinessException("STORE_ACTIVITY_OUTSIDE_MERCHANT_SCOPE", HttpStatus.CONFLICT);
        }

        if (primaryCountInRequest > 1) {
            throw new BusinessException("Chỉ được phép chọn 1 hoạt động kinh doanh chính", HttpStatus.CONFLICT);
        }

        if (primaryCountInRequest == 1) {
            boolean alreadyHasPrimaryInDb = storeBusinessActivitiesRepository.existsByStoreIdAndIsPrimaryTrue(storeId);
            if (alreadyHasPrimaryInDb) {
                throw new BusinessException("Cửa hàng này đã có hoạt động kinh doanh chính rồi", HttpStatus.CONFLICT);
            }
        }

        Set<String> alreadyMappedIds = new HashSet<>(
                storeBusinessActivitiesRepository.findActivitiesIdByStoreId(storeId));

        List<StoreBusinessActivities> storeBusinessActivities = request.stream()
                .filter(act -> !alreadyMappedIds.contains(act.getActivitiesId().trim()))
                .map(activity -> StoreBusinessActivities.builder()
                        .storeId(storeId)
                        .activitiesId(activity.getActivitiesId().trim())
                        .isPrimary(activity.getIsPrimary())
                        .build())
                .toList();

        if (!storeBusinessActivities.isEmpty()) {
            storeBusinessActivitiesRepository.saveAllAndFlush(storeBusinessActivities);
        }
        return true;
    }
}
