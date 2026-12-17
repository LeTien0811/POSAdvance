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
    @RequirePermission(action = "PRODUCT_CATALOG,PRODUCT_MANAGEMENT", resourceType = "PRODUCT")
    public List<StoreSellingPolicyService.SellingSetting> list(@RequestParam UUID storeId) {
        var a = actors.current();
        if (a.merchantId() == null)
            throw new com.posadvance.platform.common.exception.BusinessException("MERCHANT_CONTEXT_REQUIRED",
                    org.springframework.http.HttpStatus.FORBIDDEN);
        return policy.list(UuidUtils.parseUuid(a.merchantId(), "Cannot pare UUID for merchant id"), storeId);
    }

    @PutMapping
    @RequirePermission(action = "PRODUCT_MANAGEMENT", resourceType = "PRODUCT")
    public StoreSellingPolicyService.SellingSetting update(
            @RequestBody StoreSellingPolicyService.UpdateSelling request) {
        var actor = actors.current();
        if (actor.merchantId() == null || actor.membershipId() == null)
            throw new com.posadvance.platform.common.exception.BusinessException("MERCHANT_CONTEXT_REQUIRED",
                    org.springframework.http.HttpStatus.FORBIDDEN);
        return policy.update(UuidUtils.parseUuid(actor.merchantId(), "Cannot pare UUID for merchant id"),
                UuidUtils.parseUuid(actor.membershipId(), "Cannot pare UUID for membership id"), request);
    }
}
