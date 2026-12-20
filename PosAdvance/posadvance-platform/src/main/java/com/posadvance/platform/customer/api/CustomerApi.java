package com.posadvance.platform.customer.api;
import java.util.Collection; import java.util.List; import java.util.Map; import java.util.UUID;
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
    /**
     * Tra cứu khách ghi nợ tại quầy (6B-1C-BE): SĐT chuẩn hóa là khóa
     * nhận diện chính trong đúng Chuỗi. Chỉ đọc, tuyệt đối không tạo
     * khách khi tra cứu. AMBIGUOUS_MATCH = nhiều khách cũ trùng cả
     * tên + SĐT chuẩn hóa, không tự chọn một người để gắn nợ.
     */
    enum PosLookupState { EXACT_MATCH, PHONE_EXISTS_DIFFERENT_NAME, NOT_FOUND, AMBIGUOUS_MATCH }
    record PosLookupResult(PosLookupState state, List<CustomerView> customers) {
        public PosLookupResult { customers = customers == null ? List.of() : List.copyOf(customers); }
    }
    default PosLookupResult lookupForPosDebt(String merchantId, String name, String phone) {
        throw new UnsupportedOperationException("lookupForPosDebt chua duoc cai dat");
    }
    /** Kết quả tạo/lấy khách khi thu ngân bấm Tạo & gắn khách để ghi nợ. */
    record PosResolveResult(UUID customerId, String name, String phone, boolean created) {}
    /**
     * Tạo hoặc lấy khách ghi nợ tại quầy (6B-1C-BE), khác resolveOrCreate
     * quản trị: trùng SĐT khác tên bị chặn 409 kèm tên đã lưu trong
     * details, không tạo khách trùng số và không gắn nợ. Số mới được
     * khóa theo (merchantId, SĐT chuẩn hóa) trong transaction để hai
     * quầy không tạo trùng. Caller đã cưỡng chế POS_OPERATION tại Điểm.
     */
    default PosResolveResult resolveForPosDebt(String merchantId, String name, String phone) {
        throw new UnsupportedOperationException("resolveForPosDebt chua duoc cai dat");
    }
    /** Identity-only read for already-authorized consumers; no contact data. */
    default Map<UUID,String> displayNames(String merchantId, Collection<UUID> ids) { return Map.of(); }
    /** Khách có thuộc đúng Merchant của WorkingContext không; mặc định fail-closed. */
    default boolean existsForMerchant(String merchantId, UUID customerId) { return false; }
    /** confirmed=false chỉ trả ứng viên; confirmed=true mới tạo (idempotent theo tên+SĐT chuẩn hóa). */
    CustomerView resolveOrCreate(String merchantId, String name, String phone, boolean confirmed);
}
