package com.posadvance.platform.customer.api;
import java.util.List; import java.util.UUID;
/** Hồ sơ khách hàng theo Merchant (DEC-10): tên + SĐT bắt buộc, chuẩn hóa tra cứu cùng Merchant,
 *  không gộp chỉ theo SĐT, chỉ tạo khi người dùng xác nhận. */
public interface CustomerApi {
    record CustomerView(UUID id, String merchantId, String name, String phone, boolean ambiguousPhone) {}
    record LookupResult(List<CustomerView> exactMatches, List<CustomerView> samePhoneDifferentName) {}
    LookupResult lookup(String merchantId, String name, String phone);
    /** Trang khach hien huu chi doc cho POS ban no (6B-1-BE). */
    record SearchPage(List<CustomerView> content, long totalElements, int page, int size) {
        public SearchPage { content = content == null ? List.of() : List.copyOf(content); }
    }
    /**
     * Tim khach Hien huu cua dung Chuoi theo ten/SDT mot phan, phan
     * trang server-side, CHI DOC: tuyet doi khong tao khach (khac
     * resolveOrCreate). keyword rong tra trang dau danh sach khach
     * cua Chuoi. Caller da cang che POS_OPERATION tai Diem va truyen
     * merchantId tu WorkingContext da xac minh.
     */
    default SearchPage searchExisting(String merchantId, String keyword, int page, int size) {
        throw new UnsupportedOperationException("searchExisting chua duoc cai dat");
    }
    /** Khách có thuộc đúng Merchant của WorkingContext không; mặc định fail-closed. */
    default boolean existsForMerchant(String merchantId, UUID customerId) { return false; }
    /** confirmed=false chỉ trả ứng viên; confirmed=true mới tạo (idempotent theo tên+SĐT chuẩn hóa). */
    CustomerView resolveOrCreate(String merchantId, String name, String phone, boolean confirmed);
}
