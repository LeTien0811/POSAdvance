package com.posadvance.platform.inventory.internal.stock.service;

import com.posadvance.platform.authorization.api.AuthorizationApi;
import com.posadvance.platform.authorization.api.dto.authorization.AuthorizationDecisionDto;
import com.posadvance.platform.catalog.api.CatalogPermissions;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.security.SecurityUtils;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/** Kiểm phạm vi Store cho chứng từ một Store; điều chuyển kiểm riêng hai đầu. */
@Component
@RequiredArgsConstructor
public class StockReceiptAccessPolicy {
    private final CurrentActorContextProvider actors;
    private final AuthorizationApi authorization;
    private final MerchantQueryApi merchants;

    public CurrentActorContext currentActor() {
        CurrentActorContext actor = actors.current();
        if (actor == null || blank(actor.keycloakUserId()) || blank(actor.membershipId()) || blank(actor.merchantId())) {
            throw denied();
        }
        return actor;
    }

    public void requireStore(String merchantId, String storeId, String action) {
        CurrentActorContext actor = currentActor();
        if (!actor.merchantId().equals(merchantId) || blank(storeId)
                || (actor.storeId() != null && !actor.storeId().equals(storeId))
                || !merchants.isStoreActive(merchantId, storeId)) {
            throw denied();
        }
        // Action permission and Store assignment are distinct contracts; require both.
        requireDecision(authorization.authorize(action, "INVENTORY", null, merchantId, storeId), actor);
        requireDecision(authorization.checkStoreAccess(actor.keycloakUserId(), storeId), actor);
    }

    public String resolveReadStore(String merchantId, String requestedStoreId) {
        CurrentActorContext actor = currentActor();
        if (!actor.merchantId().equals(merchantId)) throw denied();
        if (!blank(requestedStoreId)) {
            requireStore(merchantId, requestedStoreId, CatalogPermissions.STOCK_DOCUMENT_HISTORY);
            return requestedStoreId;
        }
        AuthorizationDecisionDto permission = authorization.checkPermission(merchantId, actor.keycloakUserId(), CatalogPermissions.STOCK_DOCUMENT_HISTORY);
        requireDecision(permission, actor);
        // Use fresh Authorization evidence, never a client-supplied/cached Owner label.
        String type = permission.membershipType();
        if (actor.storeId() == null && ("MERCHANT_OWNER".equals(type) || "GROUP_OWNER".equals(type))) return null;
        String selectedStoreId = SecurityUtils.getCurrentStoreId();
        requireStore(merchantId, selectedStoreId, CatalogPermissions.STOCK_DOCUMENT_HISTORY);
        return selectedStoreId;
    }

    private void requireDecision(AuthorizationDecisionDto decision, CurrentActorContext actor) {
        if (decision == null || !decision.allowed() || !actor.merchantId().equals(decision.merchantId())
                || !actor.membershipId().equals(decision.membershipId())) throw denied();
    }

    private static boolean blank(String value) { return value == null || value.isBlank(); }
    private static BusinessException denied() {
        return new BusinessException("STOCK_RECEIPT_ACCESS_DENIED", HttpStatus.FORBIDDEN);
    }
}
