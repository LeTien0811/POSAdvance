package com.posadvance.platform.product.internal.uom;

import org.springframework.http.HttpStatus;

import com.posadvance.platform.authorization.api.workspace.WorkspaceContextHeaders;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi;

/**
 * Ma tran WorkingContext cua UOM Customer (Dot 3A Commit 2a, theo
 * khuon CategoryWorkingContext): cap dang chon lay tu header
 * X-Context-Type/Id da xac thuc qua WorkspaceContextHeaders (ke thua
 * cap cha, dich ngoai nhanh 403), khong suy tu membershipScope goc
 * va khong tin merchantId client tu khai. Thieu ca hai header thi
 * mac dinh cap thanh vien goc cho client cu.
 *
 * <ul>
 *   <li>GROUP (He Thong Kinh Doanh): chi doc; tab doanh nghiep loc
 *       theo Chuoi Kinh Doanh con thuoc Group, xem ACTIVE + INACTIVE.</li>
 *   <li>MERCHANT (Chuoi Kinh Doanh): ghi don vi rieng cua chinh minh.</li>
 *   <li>STORE (Diem Kinh Doanh): chi doc ACTIVE ke thua.</li>
 * </ul>
 */
record UomWorkingContext(
        String type,
        String contextId,
        String merchantId,
        String groupId,
        String storeId,
        String membershipId) {

    static final String GROUP = "GROUP";
    static final String MERCHANT = "MERCHANT";
    static final String STORE = "STORE";

    static UomWorkingContext resolve(CurrentActorContext actor, String contextType,
            String contextId, OrganizationBranchApi branches) {
        if (actor == null || isBlank(actor.membershipId())) {
            throw denied();
        }
        if (branches == null
                && ((contextType != null && !contextType.isBlank())
                    || (contextId != null && !contextId.isBlank()))) {
            throw denied();
        }
        var resolved = WorkspaceContextHeaders.resolve(actor, contextType, contextId, branches);
        return switch (resolved.contextType()) {
            case GROUP -> {
                if (isBlank(resolved.groupId())) {
                    throw denied();
                }
                yield new UomWorkingContext(GROUP, resolved.groupId(),
                        trimToNull(resolved.merchantId()), resolved.groupId(),
                        trimToNull(resolved.storeId()), actor.membershipId());
            }
            case STORE -> {
                if (isBlank(resolved.merchantId())) {
                    throw denied();
                }
                yield new UomWorkingContext(STORE,
                        isBlank(resolved.storeId()) ? resolved.merchantId() : resolved.storeId(),
                        resolved.merchantId(), trimToNull(resolved.groupId()),
                        trimToNull(resolved.storeId()), actor.membershipId());
            }
            case MERCHANT -> {
                if (isBlank(resolved.merchantId())) {
                    throw denied();
                }
                yield new UomWorkingContext(MERCHANT, resolved.merchantId(),
                        resolved.merchantId(), trimToNull(resolved.groupId()),
                        trimToNull(resolved.storeId()), actor.membershipId());
            }
            default -> throw denied();
        };
    }

    boolean isGroup() {
        return GROUP.equals(type);
    }

    boolean isMerchant() {
        return MERCHANT.equals(type);
    }

    boolean isStore() {
        return STORE.equals(type);
    }

    /** Chan ghi ngoai MERCHANT: nhin thay nhung cam thao tac tra 403. */
    void requireWritable() {
        if (isGroup()) {
            throw new BusinessException(
                    "Đang ở Hệ Thống Kinh Doanh (chỉ đọc); chuyển sang "
                            + "Chuỗi Kinh Doanh tương ứng để thay đổi đơn vị tính.",
                    HttpStatus.FORBIDDEN, "UOM_CONTEXT_READ_ONLY");
        }
        if (isStore()) {
            throw new BusinessException(
                    "Đang ở Điểm Kinh Doanh (chỉ đọc); chuyển sang "
                            + "Chuỗi Kinh Doanh để thay đổi đơn vị tính.",
                    HttpStatus.FORBIDDEN, "UOM_CONTEXT_READ_ONLY");
        }
    }

    private static BusinessException denied() {
        return new BusinessException("UOM_ACCESS_DENIED", HttpStatus.FORBIDDEN);
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private static String trimToNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }
}
