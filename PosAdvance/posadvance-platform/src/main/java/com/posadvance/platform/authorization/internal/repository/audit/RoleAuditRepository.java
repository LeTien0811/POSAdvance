package com.posadvance.platform.authorization.internal.repository.audit;

import com.posadvance.platform.authorization.internal.entity.RoleChangeAudit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RoleAuditRepository extends JpaRepository<RoleChangeAudit, String> {
    Page<RoleChangeAudit> findByMerchantIdAndRoleId(String merchantId, String roleId, Pageable pageable);
    Page<RoleChangeAudit> findByGroupIdAndRoleId(String groupId, String roleId, Pageable pageable);

    Page<RoleChangeAudit> findByMerchantIdAndTargetMembershipId(String merchantId, String membershipId,
            Pageable pageable);
}
