package com.posadvance.platform.merchant.internal.service.activities;

import com.posadvance.platform.merchant.api.activities.MerchantActivityQueryApi;
import com.posadvance.platform.merchant.internal.repository.BusinessActivitiesRepository;
import com.posadvance.platform.merchant.internal.repository.MerchantBusinessActivitiesRepository;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class MerchantActivityQueryService implements MerchantActivityQueryApi {
    private final BusinessActivitiesRepository activities;
    private final MerchantBusinessActivitiesRepository merchantBusinessActivitiesRepository;

    public Set<String> existingIds(Collection<String> ids) {
        if (ids == null || ids.isEmpty())
            return Set.of();
        return activities.findAllById(ids).stream().map(a -> a.getActivitiesId()).collect(Collectors.toSet());
    }

    @Override
    public Set<String> activeAssignedIds(String merchantId) {
        if (merchantId == null || merchantId.isBlank()) {
            throw new IllegalArgumentException(
                    "Merchant ID is required");
        }

        return merchantBusinessActivitiesRepository.findActiveActivityIds(
                merchantId);
    }

}
