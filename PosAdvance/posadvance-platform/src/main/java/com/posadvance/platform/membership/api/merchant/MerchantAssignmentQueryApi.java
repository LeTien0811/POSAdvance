package com.posadvance.platform.membership.api.merchant;

import com.posadvance.platform.membership.api.dto.MemberAssignment;
import java.util.List;
import java.util.Optional;

/** Caller phải kiểm tra quyền trước khi sử dụng dữ liệu assignment. */
public interface MerchantAssignmentQueryApi {
    List<MemberAssignment> findWorkingAssignmentsForMerchant(String merchantId);

    Optional<MemberAssignment> findWorkingMerchantAssignment(String membershipId, String merchantId);

    /** Chỉ gọi khi đang có transaction và tuân thủ thứ tự khóa của nghiệp vụ. */
    Optional<MemberAssignment> lockWorkingMerchantAssignment(String membershipId, String merchantId);
}
