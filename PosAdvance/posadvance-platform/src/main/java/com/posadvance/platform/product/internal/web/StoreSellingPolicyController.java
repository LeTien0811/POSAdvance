package com.posadvance.platform.product.internal.web;

import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.security.RequirePermission;
import com.posadvance.platform.common.utils.UuidUtils;
import com.posadvance.platform.product.internal.service.StoreSellingPolicyService;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

/** API Store Selling Policy; merchant chỉ từ WorkingContext. */
@RestController
@RequestMapping("/api/v1/products/store-selling-settings")
@RequiredArgsConstructor
public class StoreSellingPolicyController {
    private final StoreSellingPolicyService policy;
    private final CurrentActorContextProvider actors;

    @GetMapping
    @RequirePermission(action = "PRODUCT_CATALOG,PRODUCT_MANAGEMENT,PRODUCT_READ,STORE_PRODUCT_READ,STORE_PRODUCT_OVERRIDE", resourceType = "PRODUCT")
    public List<StoreSellingPolicyService.SellingSetting> list(@RequestParam UUID storeId) {
        var a = actors.current();
        requireOwnStoreIfStoreScope(a, storeId);
        if (a.merchantId() == null)
            throw new com.posadvance.platform.common.exception.BusinessException("MERCHANT_CONTEXT_REQUIRED",
                    org.springframework.http.HttpStatus.FORBIDDEN);
        return policy.list(UuidUtils.parseUuid(a.merchantId(), "Cannot pare UUID for merchant id"), storeId);
    }

    @PutMapping
    @RequirePermission(action = "PRODUCT_MANAGEMENT,PRODUCT_MANAGE,STORE_PRODUCT_OVERRIDE", resourceType = "PRODUCT")
    public StoreSellingPolicyService.SellingSetting update(
            @RequestBody StoreSellingPolicyService.UpdateSelling request) {
        var actor = actors.current();
        if (request != null) {
            requireOwnStoreIfStoreScope(actor, request.storeId());
        }
        if (actor.merchantId() == null || actor.membershipId() == null)
            throw new com.posadvance.platform.common.exception.BusinessException("MERCHANT_CONTEXT_REQUIRED",
                    org.springframework.http.HttpStatus.FORBIDDEN);
        return policy.update(UuidUtils.parseUuid(actor.merchantId(), "Cannot pare UUID for merchant id"),
                UuidUtils.parseUuid(actor.membershipId(), "Cannot pare UUID for membership id"), request);
    }

    /** Actor cap Diem Kinh Doanh chi doc/ghi cai dat cua chinh Diem do. */
    private void requireOwnStoreIfStoreScope(
            com.posadvance.platform.common.context.CurrentActorContext actor, UUID storeId) {
        if (actor != null && "STORE".equals(actor.membershipScope())
                && (storeId == null || actor.storeId() == null
                        || !actor.storeId().equals(storeId.toString()))) {
            throw new com.posadvance.platform.common.exception.BusinessException(
                    "STORE_SCOPE_DENIED", org.springframework.http.HttpStatus.FORBIDDEN);
        }
    }
}
