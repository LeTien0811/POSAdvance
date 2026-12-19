package com.posadvance.platform.membership.internal.repository.working;

import com.posadvance.platform.membership.internal.entity.MemberWorkingHistory;
import java.util.Collection;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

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

    /**
     * Kỳ có bằng chứng hết hạn tự nhiên EXPIRE cho cờ canRenew danh bạ;
     * caller guard danh sách rỗng trước IN (). Kỳ terminate chủ động ghi
     * MEMBERSHIP_TERMINATION nên không xuất hiện ở đây.
     */
    @Query("""
            select distinct history.workingId from MemberWorkingHistory history
            where history.workingId in :workingIds and history.action = 'EXPIRE'
            """)
    List<String> findWorkingIdsWithExpire(@Param("workingIds") Collection<String> workingIds);
}
