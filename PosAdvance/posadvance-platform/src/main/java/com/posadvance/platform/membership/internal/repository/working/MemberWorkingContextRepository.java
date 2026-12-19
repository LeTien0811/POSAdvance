package com.posadvance.platform.membership.internal.repository.working;

import com.posadvance.platform.membership.internal.entity.MemberWorkingContext;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface MemberWorkingContextRepository extends Repository<MemberWorkingContext, String> {
    <S extends MemberWorkingContext> S save(S work);
    Optional<MemberWorkingContext> findByWorkingId(String workingId);

    boolean existsByMemberIdAndCreatedAtAfter(String memberId, java.time.Instant createdAt);

    List<MemberWorkingContext> findByMemberIdAndWorkingStatusIn(String memberId, List<String> statuses);

    List<MemberWorkingContext> findByRoleIdAndWorkingStatusIn(String roleId, List<String> statuses);

    Page<MemberWorkingContext> findByWorkingScopeAndWorkingSpaceId(String scope, String spaceId, Pageable page);

    List<MemberWorkingContext> findByWorkingScopeAndWorkingSpaceIdAndWorkingStatus(String scope, String spaceId, String status);

    @Query("""
            select distinct work.timeZoneId from MemberWorkingContext work
            where work.workingStatus in ('PENDING', 'WORKING')
            """)
    List<String> findCurrentTimeZones();

    @Query("""
            select work.workingId from MemberWorkingContext work
            where work.timeZoneId = :zone and work.workingId > :cursor
            and ((work.workingStatus = 'PENDING' and work.workingStart <= :day)
              or (work.workingStatus in ('PENDING', 'WORKING') and work.workingEnd <= :day))
            order by work.workingId
            """)
    List<String> findDueIds(@Param("zone") String zone, @Param("day") java.time.LocalDate day,
            @Param("cursor") String cursor, Pageable page);

    @Query(value = """
            select work.* from membership_schema.member_working_context work
            where work.working_status = 'WORKING' and work.working_end > :day
            and work.time_zone_id = :zone and work.working_scope in ('GROUP', 'MERCHANT', 'STORE')
            and work.working_start + cast(ceil((work.working_end - work.working_start) * 0.7) as integer) <= :day
            and work.working_id > :cursor
            order by work.working_id
            """, nativeQuery = true)
    List<MemberWorkingContext> findDueProgress(@Param("zone") String zone, @Param("day") java.time.LocalDate day,
            @Param("cursor") String cursor, Pageable page);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select work from MemberWorkingContext work where work.workingId = :workingId")
    Optional<MemberWorkingContext> lockById(@Param("workingId") String workingId);
    @Query("""
            select work from MemberWorkingContext work, Membership member
            where member.membershipId = work.memberId and work.workingScope = :scope and work.workingSpaceId = :space
              and work.workingStatus in ('PENDING', 'WORKING')
              and (cast(:member as string) is null or work.memberId = cast(:member as string))
              and (cast(:keyword as string) is null or locate(cast(:keyword as string), lower(member.fullName)) > 0
                    or locate(cast(:keyword as string), lower(member.email)) > 0 or locate(cast(:keyword as string), lower(member.membershipId)) > 0)
            order by work.workingId
            """)
    Page<MemberWorkingContext> searchCurrentDirectory(@Param("scope") String scope, @Param("space") String spaceId,
            @Param("member") String memberId, @Param("keyword") String keyword, Pageable page);

    /**
     * Danh bạ kỳ làm việc theo WorkingContext (commit 2): caller đã tính
     * cây tổ chức con của context thành scopedSpaceIds và giao thêm lọc
     * cấp/tổ chức con/trạng thái/từ khóa, tất cả trước phân trang. Tìm
     * kiếm literal locate() trên tên/email/SĐT/ID đã trim + lower ở
     * service, không dùng LIKE nên %/_ trong từ khóa không thành wildcard.
     * Trả cặp (kỳ, member) để service không N+1 khi dựng dòng danh bạ.
     */
    @Query(value = """
            select work, member from MemberWorkingContext work, Membership member
            where member.membershipId = work.memberId
              and work.workingScope in ('GROUP', 'MERCHANT', 'STORE')
              and work.workingSpaceId in :scopedSpaceIds
              and (cast(:level as string) is null or work.workingScope = cast(:level as string))
              and (cast(:childSpaceId as string) is null
                   or work.workingSpaceId = cast(:childSpaceId as string))
              and (cast(:status as string) is null or work.workingStatus = cast(:status as string))
              and (cast(:keyword as string) is null
                   or locate(cast(:keyword as string), lower(coalesce(member.fullName, ''))) > 0
                   or locate(cast(:keyword as string), lower(coalesce(member.email, ''))) > 0
                   or locate(cast(:keyword as string), lower(coalesce(member.phone, ''))) > 0
                   or locate(cast(:keyword as string), lower(member.membershipId)) > 0)
            order by work.workingScope asc, work.workingSpaceId asc,
                     lower(coalesce(member.fullName, '')) asc, work.memberId asc
            """, countQuery = """
            select count(work) from MemberWorkingContext work, Membership member
            where member.membershipId = work.memberId
              and work.workingScope in ('GROUP', 'MERCHANT', 'STORE')
              and work.workingSpaceId in :scopedSpaceIds
              and (cast(:level as string) is null or work.workingScope = cast(:level as string))
              and (cast(:childSpaceId as string) is null
                   or work.workingSpaceId = cast(:childSpaceId as string))
              and (cast(:status as string) is null or work.workingStatus = cast(:status as string))
              and (cast(:keyword as string) is null
                   or locate(cast(:keyword as string), lower(coalesce(member.fullName, ''))) > 0
                   or locate(cast(:keyword as string), lower(coalesce(member.email, ''))) > 0
                   or locate(cast(:keyword as string), lower(coalesce(member.phone, ''))) > 0
                   or locate(cast(:keyword as string), lower(member.membershipId)) > 0)
            """)
    Page<Object[]> searchContextDirectory(@Param("scopedSpaceIds") java.util.Collection<String> scopedSpaceIds,
            @Param("level") String level, @Param("childSpaceId") String childSpaceId,
            @Param("keyword") String keyword, @Param("status") String status, Pageable page);

    /** Thư mục phẳng tăng dần: join Membership cùng schema, tìm literal locate. */
    @Query(value = """
            select work, member from MemberWorkingContext work, Membership member
            where member.membershipId = work.memberId
              and work.workingScope in ('GROUP', 'MERCHANT', 'STORE')
              and (:scopedSpaceIds is null or work.workingSpaceId in :scopedSpaceIds)
              and (cast(:level as string) is null or work.workingScope = cast(:level as string))
              and (cast(:status as string) is null or work.workingStatus = cast(:status as string))
              and (cast(:keyword as string) is null
                   or locate(cast(:keyword as string), lower(coalesce(member.fullName, ''))) > 0
                   or locate(cast(:keyword as string), lower(coalesce(member.email, ''))) > 0
                   or locate(cast(:keyword as string), lower(member.membershipId)) > 0)
            order by case when :sort = 'status' then work.workingStatus
                          when :sort = 'name' then lower(coalesce(member.fullName, ''))
                          else work.workingScope end asc,
                     work.workingScope asc, work.workingSpaceId asc, work.memberId asc
            """, countQuery = """
            select count(work) from MemberWorkingContext work, Membership member
            where member.membershipId = work.memberId
              and work.workingScope in ('GROUP', 'MERCHANT', 'STORE')
              and (:scopedSpaceIds is null or work.workingSpaceId in :scopedSpaceIds)
              and (cast(:level as string) is null or work.workingScope = cast(:level as string))
              and (cast(:status as string) is null or work.workingStatus = cast(:status as string))
              and (cast(:keyword as string) is null
                   or locate(cast(:keyword as string), lower(coalesce(member.fullName, ''))) > 0
                   or locate(cast(:keyword as string), lower(coalesce(member.email, ''))) > 0
                   or locate(cast(:keyword as string), lower(member.membershipId)) > 0)
            """)
    Page<Object[]> searchSystemDirectoryAsc(@Param("level") String level,
            @Param("keyword") String keyword, @Param("status") String status,
            @Param("sort") String sort, @Param("scopedSpaceIds") java.util.Collection<String> scopedSpaceIds, Pageable page);

    /** Thư mục phẳng giảm dần, cùng điều kiện lọc với bản tăng dần. */
    @Query(value = """
            select work, member from MemberWorkingContext work, Membership member
            where member.membershipId = work.memberId
              and work.workingScope in ('GROUP', 'MERCHANT', 'STORE')
              and (:scopedSpaceIds is null or work.workingSpaceId in :scopedSpaceIds)
              and (cast(:level as string) is null or work.workingScope = cast(:level as string))
              and (cast(:status as string) is null or work.workingStatus = cast(:status as string))
              and (cast(:keyword as string) is null
                   or locate(cast(:keyword as string), lower(coalesce(member.fullName, ''))) > 0
                   or locate(cast(:keyword as string), lower(coalesce(member.email, ''))) > 0
                   or locate(cast(:keyword as string), lower(member.membershipId)) > 0)
            order by case when :sort = 'status' then work.workingStatus
                          when :sort = 'name' then lower(coalesce(member.fullName, ''))
                          else work.workingScope end desc,
                     work.workingScope asc, work.workingSpaceId asc, work.memberId asc
            """, countQuery = """
            select count(work) from MemberWorkingContext work, Membership member
            where member.membershipId = work.memberId
              and work.workingScope in ('GROUP', 'MERCHANT', 'STORE')
              and (:scopedSpaceIds is null or work.workingSpaceId in :scopedSpaceIds)
              and (cast(:level as string) is null or work.workingScope = cast(:level as string))
              and (cast(:status as string) is null or work.workingStatus = cast(:status as string))
              and (cast(:keyword as string) is null
                   or locate(cast(:keyword as string), lower(coalesce(member.fullName, ''))) > 0
                   or locate(cast(:keyword as string), lower(coalesce(member.email, ''))) > 0
                   or locate(cast(:keyword as string), lower(member.membershipId)) > 0)
            """)
    Page<Object[]> searchSystemDirectoryDesc(@Param("level") String level,
            @Param("keyword") String keyword, @Param("status") String status,
            @Param("sort") String sort, @Param("scopedSpaceIds") java.util.Collection<String> scopedSpaceIds, Pageable page);
}
