package com.posadvance.platform.membership.api.membership;

import com.posadvance.platform.membership.api.dto.MemberSearchRequest;
import com.posadvance.platform.membership.api.dto.MemberWorkHistory;
import com.posadvance.platform.membership.api.dto.WorkTermResponse;
import com.posadvance.platform.membership.api.dto.memberRole.MemberHistoricalRole;
import com.posadvance.platform.membership.api.dto.MembershipDto;
import com.posadvance.platform.membership.api.dto.SystemMemberDirectoryRow;

import java.util.Collection;
import java.util.Optional;
import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface MemberQueryApi {

  /** Chỉ gọi trong transaction ghi; khóa và xác minh Member theo JWT hiện tại. */
  MembershipDto lockAuthenticatedMember();

  Optional<MembershipDto> findById(String membershipId);

  Optional<MembershipDto> findBySubject(String subject);

  boolean matchesCurrentIdentity(String membershipId, String subject);

  /** Chỉ trả về lịch sử của identity đã xác thực, kể cả sau khi nghỉ việc. */
  Page<MemberWorkHistory> ownMerchantWorkHistory(Pageable pageable);

  Page<MemberWorkHistory> ownStoreWorkHistory(Pageable pageable);

    /** Chỉ trả về các Role gắn với phân công thuộc identity đã xác thực. */
    List<MemberHistoricalRole> ownWorkRoles(String domain, String assignmentId);

    List<WorkTermResponse> ownWorkTerms(String domain, String assignmentId);

  /**
   * Caller phải xác định và kiểm tra quyền với từng membership ID trước khi tìm
   * kiếm.
   */
  Page<MembershipDto> search(Collection<String> allowedMembershipIds, MemberSearchRequest request, Pageable pageable);

  /** Thư mục member phẳng cho System Portal; caller đã xác minh actor SYSTEM. */
  Page<SystemMemberDirectoryRow> systemDirectory(String level, String keyword, String status,
          String sort, boolean ascending, Pageable pageable);

  /**
   * Hàm thư mục member dùng chung: scopedSpaceIds null nghĩa actor SYSTEM xem
   * toàn bộ; khác null nghĩa actor customer chỉ xem working space thuộc scope
   * của actor (backend ép, không tin client). Tập rỗng trả trang rỗng.
   */
  Page<SystemMemberDirectoryRow> directory(java.util.Collection<String> scopedSpaceIds,
          String level, String keyword, String status, String sort, boolean ascending,
          Pageable pageable);

}
