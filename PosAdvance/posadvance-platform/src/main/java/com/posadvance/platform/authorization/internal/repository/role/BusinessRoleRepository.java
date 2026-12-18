package com.posadvance.platform.authorization.internal.repository.role;

import com.posadvance.platform.authorization.internal.entity.BusinessRoles;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.Collection;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Service phải xác thực actor và phạm vi Store trước khi dùng kết quả. */
public interface BusinessRoleRepository extends JpaRepository<BusinessRoles, String> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select role from BusinessRoles role
            where role.code = 'V2_MERCHANT_OWNER' and role.roleScope = 'MERCHANT'
              and role.initialRole = true and role.status = 'ACTIVE'
            """)
    Optional<BusinessRoles> lockSystemMerchantOwnerRole();
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select role from BusinessRoles role where role.code = :code")
    Optional<BusinessRoles> lockSystemRoleByCode(@Param("code") String code);

    /** Role hệ thống theo code; caller kiểm tra status/ownerScope trước khi cấp quyền. */
    Optional<BusinessRoles> findByCodeAndRoleScope(String code, String roleScope);
    @Query("""
            select role from BusinessRoles role
            where role.roleScope in :scopes and (:merchantId is not null or :groupId is not null)
              and ((role.initialRole = true and role.ownerScope = 'SYSTEM' and role.ownerId is null)
                or (role.initialRole = false and :groupId is null and role.ownerScope = 'MERCHANT' and role.ownerId = :merchantId)
                or (role.initialRole = false and :groupId is not null and role.ownerScope = 'GROUP' and role.ownerId = :groupId))
              and (cast(:keyword as string) is null or lower(role.name) like cast(:keyword as string) or lower(role.code) like cast(:keyword as string))
            order by role.initialRole desc, role.name asc, role.roleId asc
            """)
    /** Catalogue role cấp hệ thống cho System Portal: role mẫu owner SYSTEM theo scope. */
    @Query("""
            select role from BusinessRoles role
            where role.ownerScope = 'SYSTEM' and role.ownerId is null
              and role.roleScope in :scopes
              and (cast(:keyword as string) is null
                   or locate(cast(:keyword as string), lower(role.name)) > 0
                   or locate(cast(:keyword as string), lower(role.code)) > 0
                   or locate(cast(:keyword as string), lower(coalesce(role.description, ''))) > 0)
            order by role.roleScope asc, role.name asc, role.roleId asc
            """)
    Page<BusinessRoles> searchSystemCatalogue(@Param("scopes") Collection<String> scopes,
            @Param("keyword") String keyword, Pageable page);

    Page<BusinessRoles> searchManageable(@Param("merchantId") String merchantId, @Param("groupId") String groupId,
            @Param("scopes") Collection<String> scopes, @Param("keyword") String keyword, Pageable page);

    @Query("""
            select role from BusinessRoles role
            where role.roleId = :roleId and role.roleScope in :scopes and (:merchantId is not null or :groupId is not null)
              and ((role.initialRole = true and role.ownerScope = 'SYSTEM' and role.ownerId is null)
                or (role.initialRole = false and :groupId is null and role.ownerScope = 'MERCHANT' and role.ownerId = :merchantId)
                or (role.initialRole = false and :groupId is not null and role.ownerScope = 'GROUP' and role.ownerId = :groupId))
            """)
    Optional<BusinessRoles> findManageable(@Param("merchantId") String merchantId, @Param("groupId") String groupId,
            @Param("roleId") String roleId, @Param("scopes") Collection<String> scopes);

    /** Role mẫu được dùng trực tiếp; Role riêng phải được gắn với Merchant. */
    @Query("""
            select role from BusinessRoles role
            where role.roleId = :roleId and role.status = 'ACTIVE'
              and (:merchantId is not null or :groupId is not null)
              and ((role.initialRole = true and role.ownerScope = 'SYSTEM' and role.ownerId is null)
                or (role.initialRole = false and :groupId is null and role.ownerScope = 'MERCHANT' and role.ownerId = :merchantId)
                or (role.initialRole = false and :groupId is not null and role.ownerScope = 'GROUP' and role.ownerId = :groupId))
            """)
    Optional<BusinessRoles> findActiveForMerchant(@Param("roleId") String roleId,
            @Param("merchantId") String merchantId, @Param("groupId") String groupId);

    @Query("""
            select role from BusinessRoles role
            where role.status = 'ACTIVE' and role.roleScope in :scopes
              and ((role.initialRole = true and role.ownerScope = 'SYSTEM' and role.ownerId is null)
                or (role.initialRole = false and :groupId is null and role.ownerScope = 'MERCHANT' and role.ownerId = :merchantId)
                or (role.initialRole = false and :groupId is not null and role.ownerScope = 'GROUP' and role.ownerId = :groupId))
            order by role.name, role.roleId
            """)
    java.util.List<BusinessRoles> findInvitationCandidates(@Param("merchantId") String merchantId,
            @Param("groupId") String groupId, @Param("scopes") Collection<String> scopes);

    @Query("""
            select role from BusinessRoles role
            where :merchantId is not null and role.status = 'ACTIVE'
              and role.roleScope in ('MERCHANT', 'STORE')
              and (:storeOnly = false or role.roleScope = 'STORE')
              and (role.initialRole = true or exists (
                  select 1 from MerchantRolesAssignment link
                  where link.roleId = role.roleId and link.merchantId = :merchantId and link.status = 'ACTIVE'
              ))
              and (cast(:keyword as string) is null or lower(role.name) like cast(:keyword as string) or lower(role.code) like cast(:keyword as string))
            order by role.initialRole desc, role.name asc, role.roleId asc
            """)
    Page<BusinessRoles> searchVisibleCandidates(@Param("merchantId") String merchantId,
            @Param("storeOnly") boolean storeOnly,
            @Param("keyword") String keyword, Pageable pageable);

    @Query("""
            select role from BusinessRoles role
            where role.roleId = :roleId and :merchantId is not null
              and (role.initialRole = true or exists (
                  select 1 from MerchantRolesAssignment link
                  where link.roleId = role.roleId and link.merchantId = :merchantId and link.status = 'ACTIVE'
              ))
            """)
    Optional<BusinessRoles> findVisibleCandidate(@Param("merchantId") String merchantId,
            @Param("roleId") String roleId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select role from BusinessRoles role where role.roleId = :roleId")
    Optional<BusinessRoles> lockById(@Param("roleId") String roleId);

    boolean existsByCode(String code);
    java.util.List<BusinessRoles> findByOwnerScopeAndOwnerIdOrderByRoleId(String ownerScope, String ownerId);
}
