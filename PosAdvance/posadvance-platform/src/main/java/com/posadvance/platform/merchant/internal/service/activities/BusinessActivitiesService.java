package com.posadvance.platform.merchant.internal.service.activities;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.merchant.api.dto.ActivitiesRequest;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;
import com.posadvance.platform.merchant.internal.dto.BusinessActivitiesRequest;
import com.posadvance.platform.merchant.internal.entity.BusinessActivities;
import com.posadvance.platform.merchant.internal.entity.MerchantBusinessActivities;

import com.posadvance.platform.merchant.internal.repository.BusinessActivitiesRepository;
import com.posadvance.platform.merchant.internal.repository.MerchantBusinessActivitiesRepository;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class BusinessActivitiesService {
    private final BusinessActivitiesRepository businessActivitiesRepository;
    private final MerchantBusinessActivitiesRepository merchantBusinessActivitiesRepository;
    private final com.posadvance.platform.store.api.StoreActivityApi storeActivities;
    private final MerchantQueryApi merchants;

    public BusinessActivities createNewActivities(BusinessActivitiesRequest request) {
        BusinessActivities newActivity = BusinessActivities.builder()
                .code(request.getCode())
                .name(request.getName())
                .groupCode(request.getGroupCode())
                .description(request.getDescription())
                .status(request.getStatus())
                .sortOrder(request.getSortOrder())
                .build();
        return businessActivitiesRepository.save(newActivity);
    }

    public Page<BusinessActivities> getAllActivities(Pageable pageable) {
        return businessActivitiesRepository.findAll(pageable);
    }

    @Transactional
    public boolean matchMerchantWithActivities(List<ActivitiesRequest> request, String merchantID) {
        if (merchantID == null || merchantID.isBlank()) {
            throw new BusinessException("Thiếu mã doanh nghiệp để gán hoạt động kinh doanh", HttpStatus.BAD_REQUEST);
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

        // ARCH-01A FIX-03/04: lock Merchant row (also enforces ACTIVE) before
        // primary check/insert so concurrent assignments serialize on Merchant,
        // same lock order as Store path (merchant -> binding).
        merchants.lockActiveMerchant(merchantID);

        List<BusinessActivities> activities = businessActivitiesRepository.findAllById(requestedIds);
        if (activities.size() != requestedIds.size()) {
            throw new BusinessException("Hoạt động bạn vừa chọn không tồn tại", HttpStatus.BAD_REQUEST);
        }

        if (activities.stream().anyMatch(activity -> !"ACTIVE".equals(activity.getStatus()))) {
            throw new BusinessException("BUSINESS_ACTIVITY_INACTIVE", HttpStatus.CONFLICT);
        }

        if (primaryCountInRequest > 1) {
            throw new BusinessException("Chỉ được phép chọn 1 hoạt động kinh doanh chính", HttpStatus.CONFLICT);
        }

        if (primaryCountInRequest == 1) {
            boolean alreadyHasPrimaryInDb = merchantBusinessActivitiesRepository
                    .existsByMerchantIdAndIsPrimaryTrue(merchantID);
            if (alreadyHasPrimaryInDb) {
                throw new BusinessException("Doanh Nghiệp này đã có hoạt động kinh doanh chính rồi",
                        HttpStatus.CONFLICT);
            }
        }

        Set<String> alreadyMappedIds = new HashSet<>(
                merchantBusinessActivitiesRepository.findActivitiesIdByMerchantId(merchantID));

        List<MerchantBusinessActivities> merchantBusinessActivities = request.stream()
                .filter(act -> !alreadyMappedIds.contains(act.getActivitiesId().trim()))
                .map(activity -> MerchantBusinessActivities.builder()
                        .merchantId(merchantID)
                        .activitiesId(activity.getActivitiesId().trim())
                        .isPrimary(activity.getIsPrimary())
                        .build())
                .toList();

        if (!merchantBusinessActivities.isEmpty()) {
            merchantBusinessActivitiesRepository.saveAllAndFlush(merchantBusinessActivities);
        }
        return true;
    }

    @Transactional
    public boolean matchStoreWithActivities(List<ActivitiesRequest> request, String storeId) {
        return storeActivities.matchStoreWithActivities(request, storeId);
    }
}
