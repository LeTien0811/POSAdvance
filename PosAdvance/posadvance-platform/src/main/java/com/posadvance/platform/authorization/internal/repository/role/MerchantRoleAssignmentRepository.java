package com.posadvance.platform.authorization.internal.repository.role;

import com.posadvance.platform.authorization.internal.entity.MerchantRolesAssignment;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MerchantRoleAssignmentRepository extends JpaRepository<MerchantRolesAssignment, String> {
    List<MerchantRolesAssignment> findByRoleId(String roleId);
    List<MerchantRolesAssignment> findByMerchantIdOrderByRoleId(String merchantId);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select link from MerchantRolesAssignment link
            where link.merchantId = :merchantId and link.roleId = :roleId
            """)
    Optional<MerchantRolesAssignment> lockAssignment(@Param("merchantId") String merchantId,
            @Param("roleId") String roleId);
}
