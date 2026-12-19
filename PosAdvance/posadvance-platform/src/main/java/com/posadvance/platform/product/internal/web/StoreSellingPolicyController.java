package com.posadvance.platform.product.internal.web;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.posadvance.platform.authorization.api.workspace.WorkspaceContextHeaders;
import com.posadvance.platform.common.security.RequirePermission;
import com.posadvance.platform.product.internal.customer.CustomerProductService;
import com.posadvance.platform.product.internal.customer.CustomerProductService.StoreSettingRequest;
import com.posadvance.platform.product.internal.customer.CustomerProductService.StoreSettingView;

import lombok.RequiredArgsConstructor;

/**
 * Store setting bon truong (Dot 3B Commit 2c): sellingEnabled,
 * posVisible, displayOrder, localNote. Ma tran WorkingContext:
 * He Thong chi xem loc Chuoi con (ghi 403), Chuoi chinh cho Diem
 * thuoc minh (Diem anh em 404), Diem chinh cua chinh minh bang
 * STORE_PRODUCT_OVERRIDE (anh em 403). Bat selling cho san pham
 * INACTIVE tra 409 o service.
 */
@RestController
@RequestMapping("/api/v1/products/store-selling-settings")
@RequiredArgsConstructor
public class StoreSellingPolicyController {

    private final CustomerProductService customerProducts;

    @GetMapping
    @RequirePermission(action = "PRODUCT_READ,PRODUCT_CATALOG,PRODUCT_MANAGEMENT,PRODUCT_MANAGE,STORE_PRODUCT_READ,STORE_PRODUCT_OVERRIDE", resourceType = "PRODUCT")
    public List<StoreSettingView> list(
            @RequestHeader(value = WorkspaceContextHeaders.TYPE_HEADER, required = false) String contextType,
            @RequestHeader(value = WorkspaceContextHeaders.ID_HEADER, required = false) String contextId,
            @RequestParam(required = false) String storeId,
            @RequestParam(required = false) String merchantId) {
        return customerProducts.listStoreSettings(
                contextType, contextId, storeId, merchantId);
    }

    @PutMapping
    @RequirePermission(action = "PRODUCT_MANAGEMENT,PRODUCT_MANAGE,STORE_PRODUCT_OVERRIDE", resourceType = "PRODUCT")
    public StoreSettingView update(
            @RequestHeader(value = WorkspaceContextHeaders.TYPE_HEADER, required = false) String contextType,
            @RequestHeader(value = WorkspaceContextHeaders.ID_HEADER, required = false) String contextId,
            @RequestBody StoreSettingRequest request) {
        return customerProducts.updateStoreSetting(contextType, contextId, request);
    }
}
