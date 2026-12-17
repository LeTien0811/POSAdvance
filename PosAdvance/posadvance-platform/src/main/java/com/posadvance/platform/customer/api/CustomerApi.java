package com.posadvance.platform.customer.api;
import java.util.List; import java.util.UUID;
/** Hồ sơ khách hàng theo Merchant (DEC-10): tên + SĐT bắt buộc, chuẩn hóa tra cứu cùng Merchant,
 *  không gộp chỉ theo SĐT, chỉ tạo khi người dùng xác nhận. */
public interface CustomerApi {
    record CustomerView(UUID id, String merchantId, String name, String phone, boolean ambiguousPhone) {}
    record LookupResult(List<CustomerView> exactMatches, List<CustomerView> samePhoneDifferentName) {}
    LookupResult lookup(String merchantId, String name, String phone);
    /** Khách có thuộc đúng Merchant của WorkingContext không; mặc định fail-closed. */
    default boolean existsForMerchant(String merchantId, UUID customerId) { return false; }
    /** confirmed=false chỉ trả ứng viên; confirmed=true mới tạo (idempotent theo tên+SĐT chuẩn hóa). */
    CustomerView resolveOrCreate(String merchantId, String name, String phone, boolean confirmed);
}
