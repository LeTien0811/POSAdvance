package com.posadvance.platform.merchant.api;

import lombok.NoArgsConstructor;

@NoArgsConstructor
public final class MembershipsPermissions {
    public static final String MEMBERSHIP_CHANGE_REQUEST = "MEMBERSHIP_CHANGE_REQUEST"; // Yêu cầu thay đổi nhân sự

    public static final String MEMBERSHIP_DIRECTORY = "MEMBERSHIP_DIRECTORY"; // Tra cứu nhân sự

    public static final String MEMBERSHIP_INVITATION = "MEMBERSHIP_INVITATION"; // Mời nhân sự tham gia

    public static final String MEMBERSHIP_MANAGEMENT = "MEMBERSHIP_MANAGEMENT"; // Quản lý thành viên

    public static final String MEMBERSHIP_REQUEST_APPROVAL = "MEMBERSHIP_REQUEST_APPROVAL"; // Phê duyệt yêu cầu nhân sự

    public static final String MEMBERSHIP_TERMINATION = "MEMBERSHIP_TERMINATION"; // Ngưng hợp tác với nhân sự

    public static final String MERCHANT_CONFIGURATION = "MERCHANT_CONFIGURATION"; // Cấu hình doanh nghiệp

    public static final String MERCHANT_DIRECTORY = "MERCHANT_DIRECTORY"; // Tra cứu doanh nghiệp

    public static final String MERCHANT_LIFECYCLE_MANAGEMENT = "MERCHANT_LIFECYCLE_MANAGEMENT"; // Quản lý trạng thái
                                                                                                // doanh nghiệp

    public static final String MERCHANT_MANAGEMENT = "MERCHANT_MANAGEMENT"; // Quản lý hồ sơ và hoạt động doanh nghiệp

    public static final String MERCHANT_OVERVIEW = "MERCHANT_OVERVIEW"; // Tổng quan doanh nghiệp

    public static final String MERCHANT_REGISTRATION = "MERCHANT_REGISTRATION"; // Đăng ký doanh nghiệp

    public static final String STORE_CONFIGURATION = "STORE_CONFIGURATION"; // Cấu hình khả năng bán và theo dõi tồn

    public static final String STORE_DIRECTORY = "STORE_DIRECTORY"; // Tra cứu cửa hàng

    public static final String STORE_LIFECYCLE_MANAGEMENT = "STORE_LIFECYCLE_MANAGEMENT"; // Quản lý trạng thái cửa hàng

    public static final String STORE_MANAGEMENT = "STORE_MANAGEMENT"; // Tạo và quản lý cửa hàng

    public static final String STORE_OVERVIEW = "STORE_OVERVIEW"; // Tổng quan cửa hàng

    public static final String STORE_STAFF_ASSIGNMENT = "STORE_STAFF_ASSIGNMENT"; // Phân công nhân sự tại cửa hàng
}
