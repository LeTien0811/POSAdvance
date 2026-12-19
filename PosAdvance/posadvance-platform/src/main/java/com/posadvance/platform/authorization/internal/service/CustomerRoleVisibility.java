package com.posadvance.platform.authorization.internal.service;

import com.posadvance.platform.authorization.internal.entity.BusinessRoles;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * Nguồn sự thật duy nhất về khả năng nhìn thấy role Customer theo
 * WorkingContext đã được provider phân giải (membershipScope + id tổ chức
 * của actor). Dùng chung cho đọc (danh sách/chi tiết/lịch sử), kiểm tra
 * role nguồn khi sao chép và role thay thế khi ngừng dùng, để
 * anti-enumeration nhất quán: role ngoài nhánh nhìn thấy được luôn
 * {@code 404 ROLE_NOT_FOUND} (kể cả không tồn tại), role nhìn thấy được
 * nhưng thao tác bị cấm mới {@code 403}.
 *
 * <p>Ma trận nhìn thấy (Option A, fail-closed):
 * <ul>
 *   <li>GROUP: role mẫu GROUP/MERCHANT/STORE + role pool Group cả ba scope.</li>
 *   <li>MERCHANT (thuộc Group hoặc độc lập): role mẫu MERCHANT/STORE +
 *       role pool (Group nếu thuộc Group, Merchant nếu độc lập) scope
 *       MERCHANT/STORE. Pool Merchant mất hiệu lực khi Merchant vào Group.</li>
 *   <li>STORE: role mẫu STORE + role pool scope STORE.</li>
 * </ul>
 * Role mẫu là đúng predicate {@code initialRole=true AND ownerScope=SYSTEM
 * AND ownerId=null}; role hệ thống {@code initialRole=false} (SYSTEM_ADMIN,
 * legacy) không bao giờ hiện ở luồng Customer.
 */
@Component
@RequiredArgsConstructor
public class CustomerRoleVisibility {

    public static final String SOURCE_SYSTEM_TEMPLATE = "SYSTEM_TEMPLATE";
    public static final String SOURCE_ORGANIZATION = "ORGANIZATION";

    private final OrganizationBranchApi branches;

    /**
     * Context đã phân giải: type/id là không gian actor đang làm việc,
     * poolScope/poolId là pool role nhìn thấy được, groupId là Group của
     * nhánh (null nếu Merchant độc lập) để đối chiếu capability.
     */
    public record Context(String type, String contextId, String merchantId, String storeId,
            String groupId, String poolScope, String poolId, List<String> visibleRoleScopes) {

        /** Cấp sở hữu pool: sửa được mọi role trong pool. */
        public boolean poolOwnerLevel() {
            return ("GROUP".equals(type) && "GROUP".equals(poolScope))
                    || (("MERCHANT".equals(type) || "BUSINESS".equals(type))
                            && "MERCHANT".equals(poolScope));
        }
    }

    public BusinessException notFound() {
        return new BusinessException("ROLE_NOT_FOUND", HttpStatus.NOT_FOUND);
    }

    public BusinessException denied() {
        return new BusinessException("ROLE_ACCESS_DENIED", HttpStatus.FORBIDDEN);
    }

    /** Phân giải context từ actor; actor SYSTEM/không rõ nhánh bị 403. */
    public Context resolve(CurrentActorContext actor) {
        if (actor == null || actor.membershipId() == null || actor.membershipScope() == null) {
            throw denied();
        }
        return switch (actor.membershipScope()) {
            case "GROUP" -> {
                if (actor.groupId() == null || actor.groupId().isBlank()) {
                    throw denied();
                }
                yield new Context("GROUP", actor.groupId(), null, null, actor.groupId(),
                        "GROUP", actor.groupId(), List.of("GROUP", "MERCHANT", "STORE"));
            }
            case "MERCHANT", "BUSINESS" -> {
                if (actor.merchantId() == null || actor.merchantId().isBlank()) {
                    throw denied();
                }
                String groupId = branchGroupId(actor.merchantId());
                boolean business = "BUSINESS".equals(actor.membershipScope());
                yield new Context(actor.membershipScope(), actor.merchantId(), actor.merchantId(), null,
                        groupId,
                        groupId != null ? "GROUP" : "MERCHANT",
                        groupId != null ? groupId : actor.merchantId(),
                        business ? List.of("BUSINESS", "MERCHANT", "STORE")
                                : List.of("MERCHANT", "STORE"));
            }
            case "STORE" -> {
                if (actor.merchantId() == null || actor.merchantId().isBlank()
                        || actor.storeId() == null || actor.storeId().isBlank()) {
                    throw denied();
                }
                String groupId = branchGroupId(actor.merchantId());
                yield new Context("STORE", actor.storeId(), actor.merchantId(), actor.storeId(),
                        groupId,
                        groupId != null ? "GROUP" : "MERCHANT",
                        groupId != null ? groupId : actor.merchantId(),
                        List.of("STORE"));
            }
            default -> throw denied();
        };
    }

    private String branchGroupId(String merchantId) {
        return branches.findActiveMerchantBranch(merchantId)
                .orElseThrow(this::denied).groupId();
    }

    /** Predicate role mẫu hệ thống, không nới lỏng. */
    public boolean isSystemTemplate(BusinessRoles role) {
        return role != null && role.isInitialRole()
                && "SYSTEM".equals(role.getOwnerScope()) && role.getOwnerId() == null;
    }

    public String sourceKind(BusinessRoles role) {
        return isSystemTemplate(role) ? SOURCE_SYSTEM_TEMPLATE : SOURCE_ORGANIZATION;
    }

    /** Role có nằm trong nhánh nhìn thấy được của context không. */
    public boolean isVisible(Context context, BusinessRoles role) {
        if (context == null || role == null || role.getRoleScope() == null
                || !context.visibleRoleScopes().contains(role.getRoleScope())) {
            return false;
        }
        if (isSystemTemplate(role)) {
            return true;
        }
        return !role.isInitialRole()
                && context.poolScope().equals(role.getOwnerScope())
                && context.poolId().equals(role.getOwnerId());
    }

    /**
     * Anti-enumeration: null hoặc ngoài nhánh đều 404 như nhau; caller chỉ
     * trả 403 cho thao tác bị cấm trên role đã qua được kiểm tra này.
     */
    public BusinessRoles requireVisible(Context context, BusinessRoles role) {
        if (!isVisible(context, role)) {
            throw notFound();
        }
        return role;
    }

    /**
     * Owner đã xác minh của đúng tổ chức đích: membershipType đơn thuần
     * không đủ, id tổ chức của actor (do provider phân giải từ working
     * đang chọn) phải khớp Group/Merchant đích. GROUP_OWNER khớp Group
     * cha cũng là Owner của Merchant/Store trong Group đó; MERCHANT_OWNER
     * hoặc BUSINESS_OWNER chỉ khớp chính Merchant của mình. Không có
     * "Store Owner" tự phong.
     */
    public boolean isVerifiedOwner(CurrentActorContext actor, String groupId, String merchantId) {
        if (actor == null || actor.membershipType() == null) {
            return false;
        }
        return switch (actor.membershipType()) {
            case "GROUP_OWNER" -> groupId != null && groupId.equals(actor.groupId());
            case "MERCHANT_OWNER", "BUSINESS_OWNER" ->
                    merchantId != null && merchantId.equals(actor.merchantId());
            default -> false;
        };
    }

    /** Owner đã xác minh trong WorkingContext đang chọn. */
    public boolean isVerifiedOwner(CurrentActorContext actor, Context context) {
        return context != null && isVerifiedOwner(actor, context.groupId(), context.merchantId());
    }

    /**
     * Stewardship sửa/đổi trạng thái: cấp sở hữu pool sửa mọi role pool;
     * cấp dưới chỉ sửa role do chính không gian đó tạo
     * (createdScope/createdSpaceId khớp context). Role mẫu và dữ liệu cũ
     * thiếu createdScope/createdSpaceId đều fail-closed ở cấp dưới.
     */
    public boolean hasStewardship(Context context, BusinessRoles role) {
        if (context == null || role == null || isSystemTemplate(role) || role.isInitialRole()) {
            return false;
        }
        if (!context.poolScope().equals(role.getOwnerScope())
                || !context.poolId().equals(role.getOwnerId())) {
            return false;
        }
        if (context.poolOwnerLevel()) {
            return true;
        }
        return context.type().equals(role.getCreatedScope())
                && context.contextId().equals(role.getCreatedSpaceId());
    }
}
