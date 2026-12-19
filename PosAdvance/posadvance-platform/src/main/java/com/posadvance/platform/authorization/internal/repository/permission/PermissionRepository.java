package com.posadvance.platform.authorization.internal.repository.permission;

import com.posadvance.platform.authorization.internal.entity.Permissions;
import com.posadvance.platform.authorization.internal.entity.RolePermissionsAssignment;
import com.posadvance.platform.authorization.internal.enums.RoleStatus;
import com.posadvance.platform.authorization.api.permission.PermissionScope;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.Lock;
import jakarta.persistence.LockModeType;
import org.springframework.data.repository.query.Param;

/** Caller kiểm tra quyền; keyword tìm kiếm cần chuẩn hóa chữ thường và thêm ký tự %. */
public interface PermissionRepository extends JpaRepository<Permissions, String> {
    @Query("select link from RolePermissionsAssignment link where link.roleId = :roleId order by link.permissionId")
    List<RolePermissionsAssignment> findLinksForRole(@Param("roleId") String roleId);

    /** Batch-fetch link active của nhiều role một query, tránh N+1 catalogue. */
    @Query("select link from RolePermissionsAssignment link "
            + "where link.roleId in :roleIds and link.active = true order by link.roleId, link.permissionId")
    List<RolePermissionsAssignment> findActiveLinksForCatalogueRoles(
            @Param("roleIds") Collection<String> roleIds);

    /** Đếm role đang chứa permission qua link active, chặn ngừng dùng. */
    @Query("select count(link) from RolePermissionsAssignment link "
            + "where link.permissionId = :permissionId and link.active = true")
    long countActiveRoleLinks(@Param("permissionId") String permissionId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select permission from Permissions permission where permission.permissionId = :id")
    Optional<Permissions> lockById(@Param("id") String id);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select permission from Permissions permission where permission.code = :code")
    Optional<Permissions> lockByCode(@Param("code") String code);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select link from RolePermissionsAssignment link
            where link.roleId = :roleId and link.permissionId = :permissionId
            """)
    Optional<RolePermissionsAssignment> lockRolePermission(@Param("roleId") String roleId,
            @Param("permissionId") String permissionId);

    @Query("""
            select permission from RolePermissionsAssignment link
            join link.businessRole role
            join link.permission permission
            where role.roleId = :roleId and role.status = 'ACTIVE' and role.roleScope in :roleScopes
              and ((role.initialRole = true and role.ownerScope = 'SYSTEM' and role.ownerId is null)
                or (role.initialRole = false and :groupId is null
                    and role.ownerScope = 'MERCHANT' and role.ownerId = :merchantId)
                or (role.initialRole = false and :groupId is not null
                    and role.ownerScope = 'GROUP' and role.ownerId = :groupId))
              and link.active = true and permission.status = :status and permission.permissionScope in :scopes
              and (role.roleScope = 'BUSINESS'
                or (role.roleScope = 'GROUP' and permission.permissionScope in (:groupScope, :merchantScope, :storeScope))
                or (role.roleScope = 'MERCHANT' and permission.permissionScope in (:merchantScope, :storeScope))
                or (role.roleScope = 'STORE' and permission.permissionScope = :storeScope))
            order by permission.code
            """)
    List<Permissions> findOwnRolePermissions(@Param("roleId") String roleId, @Param("merchantId") String merchantId,
            @Param("groupId") String groupId,
            @Param("roleScopes") Collection<String> roleScopes, @Param("scopes") Collection<PermissionScope> scopes,
            @Param("status") RoleStatus status, @Param("groupScope") PermissionScope groupScope,
            @Param("merchantScope") PermissionScope merchantScope,
            @Param("storeScope") PermissionScope storeScope);

    @Query("""
            select permission from RolePermissionsAssignment link
            join link.businessRole role join link.permission permission
            where role.roleId = :roleId and role.status = 'ACTIVE' and role.roleScope in :roleScopes
              and ((role.initialRole = true and role.ownerScope = 'SYSTEM' and role.ownerId is null)
                or (role.initialRole = false and role.ownerScope = 'GROUP' and role.ownerId = :groupId))
              and link.active = true and permission.status = :status and permission.permissionScope in :scopes
              and ((role.roleScope = 'GROUP' and permission.permissionScope in :scopes)
                or (role.roleScope = 'MERCHANT' and permission.permissionScope in (:merchantScope, :storeScope))
                or (role.roleScope = 'STORE' and permission.permissionScope = :storeScope))
            order by permission.code
            """)
    List<Permissions> findOwnGroupRolePermissions(@Param("roleId") String roleId, @Param("groupId") String groupId,
            @Param("roleScopes") Collection<String> roleScopes, @Param("scopes") Collection<PermissionScope> scopes,
            @Param("status") RoleStatus status, @Param("merchantScope") PermissionScope merchantScope,
            @Param("storeScope") PermissionScope storeScope);

    @Query("""
            select link from RolePermissionsAssignment link
            join fetch link.permission permission
            where link.roleId in :roleIds and link.active = true
              and permission.status = :status and permission.permissionScope in :scopes
            order by permission.code
            """)
    List<RolePermissionsAssignment> findActiveLinksForRoles(@Param("roleIds") Collection<String> roleIds,
            @Param("status") RoleStatus status, @Param("scopes") Collection<PermissionScope> scopes);

    /**
     * Quyền hiệu lực của System Role: permission scope SYSTEM cộng toàn bộ
     * machine.* đã được gán tường minh cho role (V5_148 cấp full AI cho
     * SYSTEM_ADMIN, gồm mã scope MERCHANT và SERVICE_ONLY). Permission
     * nghiệp vụ ngoài machine.* vẫn bị lọc theo scope như cũ.
     */
    @Query("""
            select link from RolePermissionsAssignment link
            join fetch link.permission permission
            where link.roleId in :roleIds and link.active = true
              and permission.status = :status
              and (permission.permissionScope = :systemScope
                   or permission.code like 'machine.%')
            order by permission.code
            """)
    List<RolePermissionsAssignment> findActiveSystemLinksForRoles(
            @Param("roleIds") Collection<String> roleIds,
            @Param("status") RoleStatus status,
            @Param("systemScope") PermissionScope systemScope);

    Optional<Permissions> findByCode(String code);

    List<Permissions> findByPermissionIdIn(Collection<String> permissionIds);

    /** Chỉ dùng sau khi đã xác minh liên kết Member–Role và phạm vi tài nguyên. */
    @Query("""
            select count(permission) > 0 from RolePermissionsAssignment link
            join link.permission permission
            where link.roleId = :roleId and link.active = true
              and permission.code = :code and permission.status = :status
              and permission.permissionScope in :scopes
            """)
    boolean hasActivePermission(@Param("roleId") String roleId, @Param("code") String code,
            @Param("status") RoleStatus status, @Param("scopes") Collection<PermissionScope> scopes);

    @Query("""
            select permission from Permissions permission
            where cast(:keyword as string) is null
               or lower(permission.code) like cast(:keyword as string)
               or lower(permission.resource) like cast(:keyword as string)
               or lower(permission.action) like cast(:keyword as string)
               or lower(permission.description) like cast(:keyword as string)
            """)
    Page<Permissions> search(@Param("keyword") String keyword, Pageable pageable);

    @Query("""
            select permission from Permissions permission
            where permission.status = :status and permission.permissionScope in :scopes
              and (:redelegableOnly = false or permission.grantClassification = 'REDELEGABLE')
              and (cast(:keyword as string) is null or locate(cast(:keyword as string), lower(permission.code)) > 0
                   or locate(cast(:keyword as string), lower(permission.resource)) > 0
                   or locate(cast(:keyword as string), lower(permission.action)) > 0
                   or locate(cast(:keyword as string), lower(permission.description)) > 0)
            """)
    // redelegableOnly=true cho catalog nghiệp vụ non-owner: chỉ permission
    // grant_classification=REDELEGABLE; chưa phân loại (null) không hiện
    // và không cấp mới được (REVIEW-05, không fallback cột delegable).
    // Directory hệ thống (System Portal) truyền false để giữ contract cũ.
    Page<Permissions> searchActiveByScopes(@Param("keyword") String keyword,
            @Param("scopes") Collection<PermissionScope> scopes, @Param("status") RoleStatus status,
            @Param("redelegableOnly") boolean redelegableOnly, Pageable pageable);

    /** Catalogue hệ thống: mọi trạng thái để quản trị còn mở lại item INACTIVE. */
    @Query("""
            select permission from Permissions permission
            where permission.permissionScope in :scopes
              and (cast(:keyword as string) is null or locate(cast(:keyword as string), lower(permission.code)) > 0
                   or locate(cast(:keyword as string), lower(permission.resource)) > 0
                   or locate(cast(:keyword as string), lower(permission.action)) > 0
                   or locate(cast(:keyword as string), lower(coalesce(permission.description, ''))) > 0)
            order by permission.permissionScope asc, permission.code asc
            """)
    Page<Permissions> searchCatalogueByScopes(@Param("keyword") String keyword,
            @Param("scopes") Collection<PermissionScope> scopes, Pageable pageable);

    /**
     * Catalogue ADMIN của System Portal: permission scope SYSTEM cộng toàn bộ
     * machine.* để picker role hệ thống thấy đủ quyền AI đã gán cho
     * SYSTEM_ADMIN, không đổ permission nghiệp vụ ngoài machine.*.
     */
    @Query("""
            select permission from Permissions permission
            where (permission.permissionScope = :systemScope
                   or permission.code like 'machine.%')
              and (cast(:keyword as string) is null or locate(cast(:keyword as string), lower(permission.code)) > 0
                   or locate(cast(:keyword as string), lower(permission.resource)) > 0
                   or locate(cast(:keyword as string), lower(permission.action)) > 0
                   or locate(cast(:keyword as string), lower(coalesce(permission.description, ''))) > 0)
            order by permission.permissionScope asc, permission.code asc
            """)
    Page<Permissions> searchAdminCatalogue(@Param("keyword") String keyword,
            @Param("systemScope") PermissionScope systemScope, Pageable pageable);



    @Query("""
            select permission from RolePermissionsAssignment link
            join link.permission permission
            where link.roleId = :roleId and link.active = true and permission.status = :status
            order by permission.code
            """)
    List<Permissions> findActiveForRole(@Param("roleId") String roleId, @Param("status") RoleStatus status);
}
