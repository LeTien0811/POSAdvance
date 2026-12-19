package com.posadvance.platform.category.internal.service;

import com.posadvance.platform.category.api.MerchantCategoryAssignmentQueryApi;
import com.posadvance.platform.category.api.dto.MerchantCategoryDto;
import com.posadvance.platform.category.internal.entity.MerchantCategoryAssignment;
import com.posadvance.platform.category.internal.repository.MerchantCategoryRepository;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi;
import org.springframework.http.HttpStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class MerchantCategoryAssignmentQueryApiImpl implements MerchantCategoryAssignmentQueryApi {

    private final MerchantCategoryRepository repository;
    private final CurrentActorContextProvider catProvider;
    private final OrganizationBranchApi organizationBranchApi;

    @Override
    public List<MerchantCategoryDto> getByCategoryIds(List<String> categoryIds) {
        if (categoryIds == null || categoryIds.isEmpty()) {
            return List.of();
        }
        return repository.findByCategoryIdIn(categoryIds).stream()
                .map(this::toDto)
                .toList();
    }

    @Override
    public List<MerchantCategoryDto> getByCategoryId(String categoryId) {
        if (categoryId == null || categoryId.isBlank()) {
            return List.of();
        }
        return repository.findByCategoryId(categoryId).stream()
                .map(this::toDto)
                .toList();
    }

    @Override
    public List<MerchantCategoryDto> getByMerchant(String merchantId) {
        return getByMerchant(merchantId, null, null);
    }

    @Override
    public List<MerchantCategoryDto> getByMerchant(String merchantId,
                                                   String contextType, String contextId) {
        if (merchantId == null || merchantId.isBlank()) {
            return List.of();
        }
        // GET assignments còn giữ phải ép phạm vi actor (Commit 4/7,
        // 2c, mục 4.3): chỉ MERCHANT/STORE đọc assignments của chính
        // Merchant trong WorkingContext; GROUP không đọc qua đường này
        // (danh sách Category GROUP lọc Merchant con ở GET /categories),
        // merchantId client khai khác Merchant của context bị 403.
        // Internal batch reads above remain caller-responsibility.
        CategoryWorkingContext context = CategoryWorkingContext.resolve(
                catProvider.current(), contextType, contextId, organizationBranchApi);
        if (context.isGroup() || !context.merchantId().equals(merchantId.trim())) {
            throw new BusinessException("CATEGORY_ACCESS_DENIED", HttpStatus.FORBIDDEN);
        }
        return repository.findByMerchantId(merchantId).stream()
                .map(this::toDto)
                .toList();
    }

    @Override
    public List<MerchantCategoryDto> getByMerchantIds(List<String> merchantIds) {
        if (merchantIds == null || merchantIds.isEmpty()) {
            return List.of();
        }
        return repository.findByMerchantIdIn(merchantIds).stream()
                .map(this::toDto)
                .toList();
    }

    private MerchantCategoryDto toDto(MerchantCategoryAssignment entity) {
        return new MerchantCategoryDto(
                entity.getMerchantCategoryAssignmentId(),
                entity.getCategoryId(),
                entity.getMerchantId(),
                entity.getCreatedById(),
                entity.getUpdatedById(),
                toInstant(entity.getCreatedAt()),
                toInstant(entity.getUpdatedAt()));
    }

    private Instant toInstant(LocalDateTime dateTime) {
        return dateTime == null ? null : dateTime.atZone(ZoneId.systemDefault()).toInstant();
    }
}
