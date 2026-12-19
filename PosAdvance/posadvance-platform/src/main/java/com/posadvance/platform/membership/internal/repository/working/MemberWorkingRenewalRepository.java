package com.posadvance.platform.membership.internal.repository.working;

import com.posadvance.platform.membership.internal.entity.MemberWorkingRenewal;
import com.posadvance.platform.membership.internal.enums.WorkingRenewalStatus;
import jakarta.persistence.LockModeType;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MemberWorkingRenewalRepository extends JpaRepository<MemberWorkingRenewal, String> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select renewal from MemberWorkingRenewal renewal where renewal.renewalId = :id")
    Optional<MemberWorkingRenewal> lockById(@Param("id") String id);

    boolean existsByRenewalIdAndStatusAndContentHash(String renewalId, WorkingRenewalStatus status, String contentHash);

    Page<MemberWorkingRenewal> findByMemberIdOrderByCreatedAtDesc(String memberId, Pageable pageable);

    Page<MemberWorkingRenewal> findByWorkingScopeAndWorkingSpaceIdAndMemberIdNotOrderByCreatedAtDescRenewalIdDesc(
            String scope, String spaceId, String memberId, Pageable pageable);

    /**
     * Đơn gia hạn trong cây tổ chức của WorkingContext (commit 3): caller
     * tính scopedSpaceIds theo context và guard danh sách rỗng trước IN (),
     * không gồm đơn của chính actor.
     */
    Page<MemberWorkingRenewal> findByWorkingSpaceIdInAndMemberIdNotOrderByCreatedAtDescRenewalIdDesc(
            java.util.Collection<String> spaceIds, String actorMemberId, Pageable pageable);

    /** Như trên, lọc thêm trạng thái đơn trước phân trang. */
    Page<MemberWorkingRenewal> findByWorkingSpaceIdInAndMemberIdNotAndStatusOrderByCreatedAtDescRenewalIdDesc(
            java.util.Collection<String> spaceIds, String actorMemberId,
            WorkingRenewalStatus status, Pageable pageable);

    List<MemberWorkingRenewal> findByStatusAndRenewalIdGreaterThanOrderByRenewalId(
            WorkingRenewalStatus status, String cursor, Pageable pageable);

    boolean existsByWorkingIdAndStatusIn(String workingId, List<WorkingRenewalStatus> statuses);

    /** Đơn gia hạn đang sống của một kỳ cho chi tiết danh bạ. */
    Optional<MemberWorkingRenewal> findFirstByWorkingIdAndStatusInOrderByCreatedAtDesc(
            String workingId, List<WorkingRenewalStatus> statuses);

    /**
     * Batch kiểm tra kỳ nào đã có đơn gia hạn đang sống để tính cờ
     * canRenew cho cả trang danh bạ; caller guard danh sách rỗng trước IN ().
     */
    @Query("""
            select distinct renewal.workingId from MemberWorkingRenewal renewal
            where renewal.workingId in :workingIds and renewal.status in :statuses
            """)
    List<String> findWorkingIdsWithLiveRenewal(@Param("workingIds") java.util.Collection<String> workingIds,
            @Param("statuses") List<WorkingRenewalStatus> statuses);

    @Query("""
            select distinct renewal.timeZoneId from MemberWorkingRenewal renewal where renewal.status = :status
            """)
    List<String> findTimeZones(@Param("status") WorkingRenewalStatus status);

    @Query("""
            select renewal.renewalId from MemberWorkingRenewal renewal
            where renewal.status = :status and renewal.timeZoneId = :zone
            and renewal.workingStart <= :day and renewal.workingEnd > :day and renewal.renewalId > :cursor
            order by renewal.renewalId
            """)
    List<String> findDueIds(@Param("status") WorkingRenewalStatus status, @Param("zone") String zone,
            @Param("day") LocalDate day, @Param("cursor") String cursor, Pageable pageable);
}
