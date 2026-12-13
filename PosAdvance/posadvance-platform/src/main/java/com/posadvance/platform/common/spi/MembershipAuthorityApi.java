package com.posadvance.platform.common.spi;

import com.posadvance.platform.common.context.CurrentActorContext;

/**
 * Cổng xác minh lại Membership cho các luồng nội bộ (Cart, Inventory Hold) mà
 * actor chọn lọc có thể mang Store đích khác Store đang làm việc.
 *
 * <p>Actor truyền vào chỉ là selector chưa được chứng minh, kể cả khi subject
 * khớp JWT hiện tại. Implementation thuộc module sở hữu Membership phải kiểm
 * tra lại từ dữ liệu thẩm quyền: Membership còn ACTIVE, phân công đúng
 * Merchant/Store đích, nhánh Group/Merchant/Store còn hiệu lực và version khớp
 * bằng chứng caller cung cấp. Không suy diễn quyền từ nhãn Owner/Role, không
 * tin tenant ID do client khai, sai bất kỳ điều kiện nào thì ném
 * BusinessException để caller từ chối fail-closed.
 *
 * <p>Kết quả chỉ là actor đã xác minh lại; caller vẫn phải kiểm tra permission
 * của Use Case (ví dụ qua ScopedPermissionApi) trước khi thực hiện thao tác.
 */
public interface MembershipAuthorityApi {

    /** Actor đã được xác minh lại tại phạm vi Merchant/Store đích. */
    record Resolved(CurrentActorContext actor) {
    }

    /**
     * Xác minh lại actor chọn lọc và trả về context thẩm quyền tương ứng.
     *
     * @param selectedActor selector actor do caller dựng, chưa được chứng minh
     * @return actor đã xác minh lại, giữ nguyên identity của selector
     */
    Resolved resolve(CurrentActorContext selectedActor);
}
