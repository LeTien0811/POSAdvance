package com.posadvance.platform.merchant.internal.dto;

import com.posadvance.platform.merchant.api.dto.ActivitiesRequest;
import com.posadvance.platform.merchant.api.dto.CreateMerchantRequest;
import com.posadvance.platform.store.api.dto.InventoryTrackingMode;
import com.posadvance.platform.store.api.dto.StoreCreateRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Payload tổ chức dùng trong Simplified Group-first Setup Wizard.
 * Hỗ trợ bỏ qua bước nhập Store/ngành nghề Store (tự sinh từ hồ sơ Merchant),
 * đồng thời giữ tương thích ngược với client truyền đầy đủ trường Store tùy chỉnh.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class GroupOrganizationSetupRequest {

    @Valid
    @NotNull(message = "Thông tin doanh nghiệp không được để trống")
    private CreateMerchantRequest merchantProfile;

    @Valid
    private OptionalStoreSetupRequest store;

    @Valid
    @NotEmpty(message = "Phải chọn ít nhất một hoạt động kinh doanh cho Doanh Nghiệp")
    private List<ActivitiesRequest> businessActivities;

    @Valid
    private List<ActivitiesRequest> storeBusinessActivities;

    @Valid
    private MerchantBankAccountProfileRequest bankAccountProfileRequest;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class OptionalStoreSetupRequest {
        @Size(max = 255)
        private String storeName;

        @Size(max = 64)
        private String storeCode;

        @Size(max = 255)
        private String storeAddress;

        @Pattern(regexp = "^(?:\\d{10})?$", message = "Số điện thoại không đúng định dạng 10 chữ số")
        private String storePhone;

        @Size(max = 64)
        private String storeType;

        private String receiptHeader;

        private String receiptFooter;

        @Size(max = 64)
        private String timeZoneId;

        private InventoryTrackingMode inventoryTrackingMode;
    }

    public static GroupOrganizationSetupRequest fromLegacy(SetupWizardRequest legacy) {
        if (legacy == null) return null;
        OptionalStoreSetupRequest optStore = null;
        StoreCreateRequest s = legacy.getStore();
        if (s != null) {
            optStore = OptionalStoreSetupRequest.builder()
                    .storeName(s.getStoreName())
                    .storeCode(s.getStoreCode())
                    .storeAddress(s.getStoreAddress())
                    .storePhone(s.getStorePhone())
                    .storeType(s.getStoreType())
                    .receiptHeader(s.getReceiptHeader())
                    .receiptFooter(s.getReceiptFooter())
                    .timeZoneId(s.getTimeZoneId())
                    .inventoryTrackingMode(s.getInventoryTrackingMode())
                    .build();
        }
        return GroupOrganizationSetupRequest.builder()
                .merchantProfile(legacy.getMerchantProfile())
                .store(optStore)
                .businessActivities(legacy.getBusinessActivities())
                .storeBusinessActivities(legacy.getStoreBusinessActivities())
                .bankAccountProfileRequest(legacy.getBankAccountProfileRequest())
                .build();
    }
}
