package com.posadvance.platform.store.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class StoreCreateRequest {

    @NotBlank(message = "Tên cửa hàng không được để trống")
    private String storeName;

    /** Explicit business code required when native Store writes are staged. */
    private String storeCode;

    @jakarta.validation.constraints.Size(max = 255)
    private String storeAddress;

    @Pattern(regexp = "^(?:\\d{10})?$", message = "Số điện thoại không đúng định dạng 10 chữ số")
    private String storePhone;

    @NotBlank(message = "Loại cửa hàng không được để trống")
    private String storeType;

    private String receiptHeader;

    private String receiptFooter;

    /** Explicit Store business timezone; omitted values remain unconfigured, never inferred from the browser. */
    private String timeZoneId;

    private InventoryTrackingMode inventoryTrackingMode;
}
 