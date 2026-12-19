package com.posadvance.platform.category.internal.service;

import com.posadvance.platform.category.api.MerchantCategoryAssignmentWriteApi;
import com.posadvance.platform.category.api.dto.MerchantCategoryDto;
import com.posadvance.platform.common.exception.BusinessException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Commit 1 Category đợt 1 (V5_137): mô hình adopt/ownership qua
 * {@code merchant_categories_assignment} đã dứt điểm,
 * {@code categories.owner_merchant_id} là nguồn ownership duy nhất.
 *
 * <p>Hai đường ghi công khai này ngừng ghi ngay từ Commit 1 để không ai
 * insert lại dòng ownership/adopt sau khi migration đã dọn; trả lỗi rõ
 * 410 thay vì âm thầm dual-write. Gỡ hẳn endpoint + API ở Commit 2c khi
 * FE xác nhận hết caller (audit Commit 1: FE không còn caller nào của
 * {@code /merchant-assignments}).
 */
@Service
public class MerchantCategoryAssignmentWriteApiImpl implements MerchantCategoryAssignmentWriteApi {

    @Override
    @Transactional
    public MerchantCategoryDto createMerchantAssignment(String merchantId, String categoryId) {
        throw new BusinessException("CATEGORY_ADOPTION_REMOVED", HttpStatus.GONE);
    }

    @Override
    @Transactional
    public MerchantCategoryDto updateMerchantAssignment(MerchantCategoryDto request) {
        throw new BusinessException("CATEGORY_ADOPTION_REMOVED", HttpStatus.GONE);
    }
}
