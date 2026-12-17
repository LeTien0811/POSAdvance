package com.posadvance.platform.authorization.api;

import com.posadvance.platform.authorization.api.dto.authorization.AuthorizationDecisionDto;
import com.posadvance.platform.authorization.api.dto.authorization.LocalAuthorizationDecisionDto;
import com.posadvance.platform.common.context.CurrentActorContext;

/**
 * Contract kiểm tra quyền dùng chung giữa các module.
 *
 * <p>Implementation thật là {@code AuthorizationApiImpl} trong module
 * Authorization. Mọi quyết định đều fail-closed (AUTH-10): thiếu actor đã
 * xác minh, lệch subject, Store/resource ngoài nhánh Group/Merchant của
 * actor, WorkingContext không hợp lệ hoặc không có permission đều trả
 * quyết định từ chối, không bao giờ cấp quyền dự phòng.
 */
public interface AuthorizationApi {

    /**
     * Kiểm tra mã permission của actor cùng phạm vi Store/resource được chọn.
     *
     * <p>Resource thuộc tổ chức (GROUP/MERCHANT/STORE) phải nằm trong nhánh
     * đã xác minh của actor; chỉ sở hữu permission không đủ để chạm tài
     * nguyên của tenant khác. Resource nghiệp vụ cụ thể vẫn do module sở hữu
     * xác minh lại ownership trong transaction của nó.
     *
     * @param action mã permission cần kiểm tra
     * @param resourceType loại resource, ví dụ GROUP, MERCHANT, STORE
     * @param resourceId định danh resource, có thể null nếu không gắn resource
     * @param storeId Store được chọn, có thể null để dùng Store của actor
     * @param subjectId subject Keycloak của actor, phải khớp actor đã xác minh
     * @return quyết định cho phép kèm merchant/membership đã xác minh, hoặc từ chối kèm mã lý do
     */
    AuthorizationDecisionDto author(String action, String resourceType, String resourceId, String storeId,
            String subjectId);

    /**
     * Revalidate a previously authenticated business CHAT submission from a
     * Core-signed, request-bound delegation. This is not an impersonation API:
     * the internal Machine controller must validate the service identity and proof first.
     * Only machine.ai.request.create is evaluated on the original actor.
     */
    AuthorizationDecisionDto authorizeMachineChatContinuation(CurrentActorContext saved);

    /** Khóa và kiểm tra quyền actor trong transaction ghi. */
    AuthorizationDecisionDto lockAndAuthorize(String action, String storeId, String subjectId);

    /**
     * Kiểm tra actor hiện tại có thuộc nhánh tổ chức của Store hay không,
     * không gắn với một mã permission cụ thể.
     *
     * <p>Khác {@link #author}: method này chỉ xác minh identity, WorkingContext
     * còn hiệu lực và Store nằm trong nhánh Group/Merchant đã xác minh của
     * actor; caller vẫn phải kiểm tra permission của Use Case riêng. Actor
     * scope STORE chỉ qua được Store của chính mình.
     *
     * @param keycloakUserId subject Keycloak, phải khớp actor đã xác minh
     * @param storeId Store cần kiểm tra phạm vi
     * @return quyết định cho phép kèm Merchant sở hữu Store, hoặc từ chối kèm mã lý do
     */
    AuthorizationDecisionDto checkStoreAccess(String keycloakUserId, String storeId);

    /**
     * Kiểm tra một mã permission tại Merchant tường minh.
     *
     * <p>Merchant tham số phải là Merchant của actor, hoặc thuộc Group của
     * actor scope GROUP; lệch nhánh bị từ chối dù actor có permission đó ở
     * Merchant khác. Đây có thể là kiểm tra quyền tại Store của actor, không
     * phải bằng chứng cho phép truy vấn toàn Merchant. Để đọc Order toàn Merchant,
     * dùng authorize("ORDER_READ", "MERCHANT", merchantId, merchantId, null).
     * Thứ tự tham số merchant trước subject theo contract
     * caller đang dùng.
     *
     * @param merchantId Merchant cần kiểm tra phạm vi
     * @param keycloakUserId subject Keycloak, phải khớp actor đã xác minh
     * @param permission mã permission cần kiểm tra
     * @return quyết định cho phép kèm merchant/membership đã xác minh, hoặc từ chối
     */
    AuthorizationDecisionDto checkPermission(String merchantId, String keycloakUserId, String permission);

    /**
     * Kiểm tra permission trên resource kèm Merchant/Store tường minh.
     *
     * <p>Khác {@link #author} ở tham số thứ tư: đây là {@code merchantId}
     * phải đối chiếu với nhánh actor, không phải Store được chọn. Store tham
     * số (nếu có) phải thuộc đúng Merchant đó. Resource tổ chức
     * GROUP/MERCHANT/STORE phải nằm trong nhánh đã xác minh; resource nghiệp
     * vụ cụ thể do module sở hữu xác minh lại ownership trong transaction.
     * ORDER_READ trên MERCHANT với storeId null yêu cầu WorkingContext và Role
     * cấp Merchant/Group; quyền Store không được nâng lên Merchant-wide.
     *
     * @param action mã permission cần kiểm tra
     * @param resourceType loại resource, ví dụ GROUP, MERCHANT, STORE, ORDER
     * @param resourceId định danh resource, có thể null nếu không gắn resource
     * @param merchantId Merchant của resource, phải thuộc nhánh actor
     * @param storeId Store của resource, có thể null nếu resource cấp Merchant
     * @return quyết định cho phép kèm merchant/membership đã xác minh, hoặc từ chối
     */
    AuthorizationDecisionDto authorize(String action, String resourceType, String resourceId,
            String merchantId, String storeId);

    /**
     * Kiểm tra lại permission ngay trong giao dịch cục bộ của caller.
     *
     * <p>Actor tham số phải khớp actor đã xác minh của request hiện tại
     * (subject, membership, Merchant); không chấp nhận actor tự khai của
     * người khác. Quyết định được đánh giá tươi tại thời điểm gọi theo
     * WorkingContext, Role và permission hiện hành, kèm {@code decisionId}
     * tương quan và {@code reasonCode}. Method này không khóa ghi: luồng ghi
     * cần khóa và revalidation trong transaction phải dùng
     * {@link #lockAndAuthorize}.
     *
     * @param actor context actor caller đang giữ, phải khớp actor đã xác minh
     * @param permission mã permission cần kiểm tra lại
     * @return quyết định cục bộ kèm decisionId/reasonCode và phạm vi đã xác minh
     */
    LocalAuthorizationDecisionDto checkPermissionForLocalTransaction(
            CurrentActorContext actor, String permission);
}
