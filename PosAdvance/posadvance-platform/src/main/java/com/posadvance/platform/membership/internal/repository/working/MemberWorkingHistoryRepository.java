package com.posadvance.platform.membership.internal.repository.working;

import com.posadvance.platform.membership.internal.entity.MemberWorkingHistory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.repository.Repository;

/** Caller phải kiểm tra quyền xem lịch sử và phạm vi trước khi dùng kết quả. */
public interface MemberWorkingHistoryRepository extends Repository<MemberWorkingHistory, String> {
    <S extends MemberWorkingHistory> S save(S history);
    Page<MemberWorkingHistory> findByMemberIdOrderByChangedAtDesc(String memberId, Pageable page);

    /** Lịch sử của đúng một kỳ cho màn chi tiết danh bạ. */
    Page<MemberWorkingHistory> findByWorkingIdOrderByChangedAtDesc(String workingId, Pageable page);

    Page<MemberWorkingHistory> findByWorkingScopeAndWorkingSpaceIdOrderByChangedAtDesc(
            String workingScope, String workingSpaceId, Pageable page);

    Page<MemberWorkingHistory> findByMerchantIdOrderByChangedAtDesc(String merchantId, Pageable page);

    Page<MemberWorkingHistory> findByGroupIdOrderByChangedAtDesc(String groupId, Pageable page);

    Page<MemberWorkingHistory> findByStoreIdOrderByChangedAtDesc(String storeId, Pageable page);
}
