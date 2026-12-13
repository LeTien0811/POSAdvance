package com.posadvance.platform.merchant.internal.dto;
import com.posadvance.platform.merchant.api.dto.ActivitiesRequest;
import com.posadvance.platform.store.api.dto.StoreCreateRequest;
import com.posadvance.platform.merchant.api.dto.CreateMerchantRequest;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.util.List;

@Data
public class SetupWizardRequest {
    @Valid
    @NotNull(message = "Thông tin doanh nghiệp không được để trống")
    private CreateMerchantRequest merchantProfile;

    @Valid
    @NotNull(message = "Thông tin cửa hàng không được để trống")
    private StoreCreateRequest store;

    @Valid
    @NotEmpty(message = "Phải chọn ít nhất một hoạt động kinh doanh cho Doanh Nghiệp")
    private List<ActivitiesRequest> businessActivities;

    @Valid
    @NotEmpty(message = "Phải chọn ít nhất một hoạt động kinh doanh cho Cửa Hàng")
    private List<ActivitiesRequest> storeBusinessActivities;

    @Valid
    private MerchantBankAccountProfileRequest bankAccountProfileRequest;
}
