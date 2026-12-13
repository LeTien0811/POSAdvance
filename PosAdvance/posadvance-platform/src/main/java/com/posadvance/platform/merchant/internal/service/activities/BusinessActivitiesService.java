package com.posadvance.platform.merchant.internal.service.activities;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.merchant.api.dto.ActivitiesRequest;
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

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class BusinessActivitiesService {
    private final BusinessActivitiesRepository businessActivitiesRepository;
    private final MerchantBusinessActivitiesRepository merchantBusinessActivitiesRepository;
    private final com.posadvance.platform.store.api.StoreActivityApi storeActivities;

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
        Set<String> requestedIds = request.stream()
                .map(ActivitiesRequest::getActivitiesId)
                .collect(Collectors.toSet());

        if (requestedIds.size() < request.size()) {
            throw new BusinessException("Danh sách hoạt động kinh doanh có dữ liệu trùng lặp", HttpStatus.CONFLICT);
        }

        List<BusinessActivities> activities = businessActivitiesRepository.findAllById(requestedIds);
        if (activities.size() != requestedIds.size()) {
            throw new BusinessException("Hoạt động bạn vừa chọn không tồn tại", HttpStatus.BAD_REQUEST);
        }

        long primaryCountInRequest = request.stream().filter(ActivitiesRequest::getIsPrimary).count();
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

        List<String> alreadyMappedIds = merchantBusinessActivitiesRepository.findActivitiesIdByMerchantId(merchantID);

        List<MerchantBusinessActivities> merchantBusinessActivities = request.stream()
                .filter(act -> !alreadyMappedIds.contains(act.getActivitiesId()))
                .map(activity -> MerchantBusinessActivities.builder()
                        .merchantId(merchantID)
                        .activitiesId(activity.getActivitiesId())
                        .isPrimary(activity.getIsPrimary())
                        .build())
                .toList();

        if (!merchantBusinessActivities.isEmpty()) {
            merchantBusinessActivitiesRepository.saveAll(merchantBusinessActivities);
        }
        return true;
    }

    @Transactional
    public boolean matchStoreWithActivities(List<ActivitiesRequest> request, String storeId) {
        return storeActivities.matchStoreWithActivities(request, storeId);
    }
}
