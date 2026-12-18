package com.posadvance.platform.merchant.api.merchant;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import com.posadvance.platform.merchant.api.dto.MembershipQueryDto;
import com.posadvance.platform.merchant.api.dto.MerchantSearchRequest;
import com.posadvance.platform.merchant.api.dto.MerchantSummaryDto;
import com.posadvance.platform.merchant.api.dto.StoreQueryDto;
import com.posadvance.platform.merchant.api.dto.StoreReceiptPresentationDto;

/**
 * Contract truy vấn Merchant và các liên kết tổ chức Merchant sở hữu.
 *
 * <p>
 * Merchant module sở hữu binding Merchant–Store và Merchant–Group; dữ liệu
 * Store/Membership được đọc qua public API của module sở hữu tương ứng, không
 * truy cập internal/repository của module khác. Các method có tham số
 * {@code merchantId} tường minh kiểm tra ownership theo binding ACTIVE và
 * caller vẫn phải xác minh actor/permission của Use Case. Các method batch
 * không có {@code merchantId} tự lọc theo nhánh Group/Merchant của actor đã
 * xác minh (WorkingContext) và trả rỗng khi không xác định được nhánh, để
 * không lộ Store/Membership của tenant khác.
 */
public interface MerchantQueryApi {

    Optional<MerchantSummaryDto> findById(String merchantId);

    /** Batch theo ID cho thư mục hệ thống; caller đã xác minh actor SYSTEM. */
    Map<String, MerchantSummaryDto> findByIds(Collection<String> merchantIds);

    /** Batch Merchant -> Group cha ACTIVE; caller đã xác minh actor SYSTEM. */
    Map<String, String> findGroupIdsByMerchantIds(Collection<String> merchantIds);

    Optional<String> findMerchantTimeZone(String merchantId);

    /** Liên kết đã được Owner phê duyệt; caller vẫn phải xác thực phạm vi. */
    Optional<String> findGroupId(String merchantId);

    Optional<MerchantSummaryDto> findByTaxCode(String taxCode);

    void lockActiveMerchant(String merchantId);

    Page<MerchantSummaryDto> search(MerchantSearchRequest request, Pageable pageable);

    /** Tóm tắt Merchant theo ID; cùng dữ liệu với {@link #findById(String)}. */
    Optional<MerchantSummaryDto> getMerchantSummary(String merchantId);

    /**
     * Store có thuộc Merchant qua binding ACTIVE, Merchant và Group cha (nếu
     * có) đang ACTIVE, và bản thân Store đang ACTIVE hay không (DEC-02:
     * Group đình chỉ làm nhánh con không hoạt động). Sai phạm vi trả false,
     * không lộ Store của tenant khác.
     */
    boolean isStoreActive(String merchantId, String storeId);

    /**
     * Đọc một Store kèm Merchant sở hữu, chỉ khi Store nằm trong nhánh của
     * actor đã xác minh; ngoài nhánh trả rỗng như không tồn tại.
     */
    Optional<StoreQueryDto> findStoreById(String storeId);

    /**
     * Đọc batch Store theo ID, chỉ giữ Store thuộc nhánh actor đã xác minh.
     * ID của tenant khác bị loại khỏi kết quả thay vì trả dữ liệu.
     */
    Map<String, StoreQueryDto> findStoresByIds(Collection<String> storeIds);

    /**
     * Danh sách Store đang gắn ACTIVE với Merchant. Caller phải xác minh
     * actor có quyền với Merchant này trước khi dùng kết quả để cấp quyền.
     */
    List<StoreQueryDto> findStoresByMerchantId(String merchantId);

    /**
     * Múi giờ của Store thuộc Merchant qua binding ACTIVE. Không yêu cầu
     * Store ACTIVE vì caller tài chính cần múi giờ để chốt kỳ của chứng từ
     * đã phát sinh; sai ownership trả rỗng.
     */
    Optional<String> findStoreTimeZone(String merchantId, String storeId);

    /**
     * Membership hiện tại của actor tại Merchant: phải có phân công Merchant
     * đang làm việc và subject khớp. Trả rỗng khi lệch bất kỳ điều kiện nào.
     */
    Optional<MembershipQueryDto> findCurrentMembership(
            String keycloakUserId, String membershipId, String merchantId);

    /**
     * Membership có được phân công tới Store đang ACTIVE hay không, qua phân
     * công Merchant đang làm việc của Merchant sở hữu Store hoặc phân công
     * Store trực tiếp của chính actor. Không suy diễn quyền từ nhãn Owner.
     */
    boolean isStoreAssignedAndActive(String membershipId, String storeId);

    /**
     * Đọc batch Membership đang làm việc trong nhánh actor đã xác minh, phục
     * vụ hiển thị loại Membership của người tạo/thay đổi. Membership ngoài
     * nhánh hoặc đã ngừng làm việc bị loại khỏi kết quả.
     */
    Map<String, MembershipQueryDto> findMembershipsByIds(Collection<String> membershipIds);

    /**
     * Trình bày hóa đơn hiện tại của Store trong nhánh actor đã xác minh.
     * Đây là cấu hình hiện tại, không phải snapshot pháp nhân lúc bán.
     */
    Optional<StoreReceiptPresentationDto> findStoreReceiptPresentation(String storeId);
}
