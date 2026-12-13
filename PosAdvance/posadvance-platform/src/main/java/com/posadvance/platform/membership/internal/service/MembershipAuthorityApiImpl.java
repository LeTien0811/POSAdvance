package com.posadvance.platform.membership.internal.service;

import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.spi.MembershipAuthorityApi;
import com.posadvance.platform.membership.api.MemberContextApi;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Xác minh lại Membership cho luồng Cart và Inventory Hold tại Store đích.
 *
 * <p>Actor caller truyền vào chỉ là selector chưa được chứng minh, kể cả khi
 * subject của nó trùng JWT hiện tại. Implementation này không tin bất kỳ
 * tenant ID nào trong selector: nó phân giải lại actor từ subject của JWT đã
 * xác minh (email đã xác minh, issuer đúng cấu hình) qua
 * {@link MemberContextApi#initMemberContext}, nơi WorkingContext là nguồn
 * thẩm quyền duy nhất cho kỳ làm việc, Role và nhánh Group/Merchant/Store.
 * Merchant/Store đích trong selector chỉ đóng vai trò chọn lọc và bị kiểm tra
 * thuộc đúng nhánh của actor; Store của tenant khác, Membership không còn
 * ACTIVE, kỳ WORKING hết hạn hoặc nhánh bị đình chỉ đều bị từ chối.
 *
 * <p>Sau khi phân giải, mọi bằng chứng selector mang theo (subject,
 * membershipId, Merchant, Store, scope, loại Membership, domain, binding và
 * version) phải khớp actor thẩm quyền; lệch bất kỳ trường nào đều ném
 * {@link BusinessException} 403 để caller từ chối fail-closed, không lộ lý do
 * chi tiết ra ngoài. Binding là bằng chứng của Store đang chọn: caller đã
 * chọn một Store khác trước đó phải phân giải lại context cho Store đích thay
 * vì mang binding cũ sang. Kết quả chỉ chứng minh actor thuộc phạm vi đích;
 * caller vẫn phải kiểm tra permission của Use Case riêng.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class MembershipAuthorityApiImpl implements MembershipAuthorityApi {

    private static final String DENIED_CODE = "MEMBERSHIP_AUTHORITY_DENIED";

    private final MemberContextApi memberContext;

    /** Selector thiếu trường định danh bắt buộc thì từ chối ngay, không truy vấn. */
    private static void requireCompleteSelector(CurrentActorContext selectedActor) {
        if (selectedActor == null
                || isBlank(selectedActor.subject())
                || isBlank(selectedActor.membershipId())
                || isBlank(selectedActor.merchantId())
                || isBlank(selectedActor.storeId())
                || selectedActor.membershipDomain() == null) {
            throw denied();
        }
    }

    /**
     * Đối chiếu bằng chứng selector với actor thẩm quyền vừa phân giải lại.
     * Trường selector không khai (null) không được dùng làm căn cứ cấp quyền,
     * nhưng trường đã khai mà lệch với dữ liệu thẩm quyền thì từ chối: đó là
     * dấu hiệu context đã thay đổi hoặc selector thuộc tenant/identity khác.
     */
    private static void requireSelectorMatchesAuthority(
            CurrentActorContext selectedActor, CurrentActorContext authoritativeActor) {
        boolean identityMatches = selectedActor.subject().equals(authoritativeActor.subject())
                && selectedActor.membershipId().equals(authoritativeActor.membershipId())
                && selectedActor.merchantId().equals(authoritativeActor.merchantId())
                && selectedActor.storeId().equals(authoritativeActor.storeId())
                && selectedActor.membershipDomain() == authoritativeActor.membershipDomain();
        boolean scopeMatches = selectedActor.membershipScope() == null
                || selectedActor.membershipScope().equals(authoritativeActor.membershipScope());
        boolean typeMatches = selectedActor.membershipType() == null
                || selectedActor.membershipType().equals(authoritativeActor.membershipType());
        boolean bindingMatches = selectedActor.bindingId() == null
                || (selectedActor.bindingId().equals(authoritativeActor.bindingId())
                        && Objects.equals(
                                selectedActor.bindingVersion(), authoritativeActor.bindingVersion()));
        boolean membershipVersionMatches = selectedActor.membershipVersion() == null
                || selectedActor.membershipVersion().equals(authoritativeActor.membershipVersion());
        if (!identityMatches || !scopeMatches || !typeMatches
                || !bindingMatches || !membershipVersionMatches) {
            throw denied();
        }
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private static BusinessException denied() {
        return new BusinessException(DENIED_CODE, HttpStatus.FORBIDDEN);
    }

    /**
     * Phân giải lại actor tại Merchant/Store đích từ JWT hiện tại và kiểm tra
     * selector khớp dữ liệu thẩm quyền trước khi trả kết quả.
     *
     * @param selectedActor selector do Cart/Inventory Hold dựng từ actor của
     *                      request và Store đích, chưa được chứng minh
     * @return actor thẩm quyền tại phạm vi đích, gồm Group/Role/binding thật
     * @throws BusinessException 403 khi thiếu JWT hợp lệ, selector lệch
     *                           identity/tenant, hoặc actor không thuộc nhánh đích
     */
    @Override
    public Resolved resolve(CurrentActorContext selectedActor) {
        requireCompleteSelector(selectedActor);
        // MemberContextApi tự xác minh JWT (subject, email, issuer) và chỉ trả
        // actor khi WorkingContext, Membership ACTIVE và nhánh đích còn hiệu lực.
        CurrentActorContext authoritativeActor = memberContext.initMemberContext(
                selectedActor.membershipDomain(),
                selectedActor.merchantId(),
                selectedActor.storeId());
        requireSelectorMatchesAuthority(selectedActor, authoritativeActor);
        return new Resolved(authoritativeActor);
    }
}
