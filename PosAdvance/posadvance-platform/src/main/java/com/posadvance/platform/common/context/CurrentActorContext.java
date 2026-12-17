package com.posadvance.platform.common.context;

/**
 * One selected authoritative native membership; never a union of identities or
 * grants.
 */
public record CurrentActorContext(
        String membershipScope,
        String subject,
        String membershipId,
        String merchantId,
        String membershipType,
        MembershipDomain membershipDomain,
        String storeId,
        String storeAssignmentId,
        Long StoreAssignmentVersion,
        Long membershipVersion,
        String merchantAssignmentId,
        Long merchantAssignmentVersion,
        String issuer,
        String memberStatus,
        String bindingId,
        Long bindingVersion,
        String groupId,
        String workingId,
        String roleId) {

    /**
     * Compatibility constructor: selectors cũ không tự chứng minh Group hoặc Role.
     */
    public CurrentActorContext(String membershipScope, String subject, String membershipId, String merchantId,
            String membershipType, MembershipDomain membershipDomain, String storeId, String storeAssignmentId,
            Long storeAssignmentVersion, Long membershipVersion, String merchantAssignmentId,
            Long merchantAssignmentVersion, String issuer, String memberStatus, String bindingId, Long bindingVersion) {
        this(membershipScope, subject, membershipId, merchantId, membershipType, membershipDomain, storeId,
                storeAssignmentId, storeAssignmentVersion, membershipVersion, merchantAssignmentId,
                merchantAssignmentVersion, issuer, memberStatus, bindingId, bindingVersion, null, null, null);
    }

    /**
     * Constructor chọn lọc tối thiểu cho caller chỉ có scope, subject, Membership,
     * Merchant và loại Membership. Đây là dữ liệu chọn lọc chưa được xác minh:
     * không tự chứng minh Group, Store, Role hay quyền; caller phải để
     * Authorization/MemberContextApi kiểm tra lại trước khi cấp quyền.
     */
    public CurrentActorContext(String membershipScope, String subject, String membershipId, String merchantId,
            String membershipType) {
        this(membershipScope, subject, membershipId, merchantId, membershipType, null, null, null, null, null,
                null, null, null, null, null, null, null, null, null);
    }

    /**
     * Constructor chọn lọc của luồng Cart/Inventory Hold: mang Store đích cùng
     * binding và version để authority kiểm tra lại. Store trong constructor này
     * chỉ là selector do caller khai, không phải bằng chứng actor thuộc Store đó;
     * implementation của MembershipAuthorityApi phải xác minh lại phân công và
     * nhánh Merchant/Store, sai phạm vi thì từ chối fail-closed.
     */
    public CurrentActorContext(String membershipScope, String subject, String membershipId, String merchantId,
            String membershipType, MembershipDomain membershipDomain, String storeId, String bindingId,
            Long bindingVersion, Long membershipVersion) {
        this(membershipScope, subject, membershipId, merchantId, membershipType, membershipDomain, storeId,
                null, null, membershipVersion, null, null, null, null, bindingId, bindingVersion,
                null, null, null);
    }

    /**
     * Định danh người dùng Keycloak của actor, chính là subject của JWT đã xác
     * minh khi context được provider phân giải. Trả về đúng {@code subject},
     * không suy diễn từ membershipId hay bất kỳ selector nào của client.
     */
    public String keycloakUserId() {
        return subject;
    }

    /**
     * Tạo bản sao thu hẹp phạm vi Store của actor, giữ nguyên identity,
     * Membership, Merchant, Group, Role và binding còn lại. Chỉ cho phép bỏ
     * Store ({@code null}, đồng thời xóa phân công Store) hoặc giữ nguyên Store
     * hiện tại. Chuyển sang Store khác bị từ chối vì method thuần dữ liệu này
     * không thể chứng minh actor thuộc Store đích: caller phải phân giải lại
     * WorkingContext qua provider/authority để được xác minh phân công và nhánh.
     */
    public CurrentActorContext withStore(String selectedStoreId) {
        if (selectedStoreId != null && !selectedStoreId.equals(storeId)) {
            throw new IllegalStateException(
                    "ACTOR_STORE_REVALIDATION_REQUIRED: không tự chuyển actor sang Store khác; "
                            + "phải phân giải lại WorkingContext qua provider/authority");
        }
        if (selectedStoreId != null) {
            return this;
        }
        return new CurrentActorContext(membershipScope, subject, membershipId, merchantId, membershipType,
                membershipDomain, null, null, null, membershipVersion, merchantAssignmentId,
                merchantAssignmentVersion, issuer, memberStatus, bindingId, bindingVersion,
                groupId, workingId, roleId);
    }

    /**
     * Role của nhân viên scope Store gắn với phân công Store, kể cả khi thuộc
     * Merchant.
     */
    public String workAssignmentId() {
        if (workingId != null)
            return workingId;
        if ("STORE".equals(membershipScope)) {
            return storeAssignmentId;
        }
        if ("MERCHANT".equals(membershipScope) || "BUSINESS".equals(membershipScope)) {
            return merchantAssignmentId;
        }
        return null;
    }

    public MembershipDomain workAssignmentDomain() {
        if ("GROUP".equals(membershipScope))
            return MembershipDomain.GROUP;
        if ("STORE".equals(membershipScope)) {
            return MembershipDomain.STORE;
        }
        if ("MERCHANT".equals(membershipScope) || "BUSINESS".equals(membershipScope)) {
            return MembershipDomain.MERCHANT;
        }
        return null;
    }

    public boolean assignmentOwner() {
        if ("GROUP".equals(membershipScope))
            return workingId != null && "GROUP_OWNER".equals(membershipType);
        return (workingId != null || merchantAssignmentId != null) && !nativeStore()
                && (("MERCHANT_OWNER".equals(membershipType) && "MERCHANT".equals(membershipScope))
                        || ("BUSINESS_OWNER".equals(membershipType) && "BUSINESS".equals(membershipScope)));
    }

    public boolean nativeStore() {
        return membershipDomain == MembershipDomain.STORE;
    }
}
