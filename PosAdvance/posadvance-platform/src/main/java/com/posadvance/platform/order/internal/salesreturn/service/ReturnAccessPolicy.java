package com.posadvance.platform.order.internal.salesreturn.service;

import com.posadvance.platform.finance.api.FinancePermissions;

import com.posadvance.platform.authorization.api.AuthorizationApi;
import com.posadvance.platform.authorization.api.dto.authorization.AuthorizationDecisionDto;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.security.SecurityUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class ReturnAccessPolicy {
    private final CurrentActorContextProvider actors;
    private final AuthorizationApi authorization;
    private static final String[] READ = {"ORDER_READ_STORE", "SALES_RETURN_REQUEST_CREATE", "SALES_RETURN_INSPECT", FinancePermissions.REFUND_APPROVAL, FinancePermissions.REFUND_DISBURSEMENT};

    public CurrentActorContext actor() {
        try {
            var a = actors.current();
            String user = SecurityUtils.getCurrentKeycloakUserId();
            if (a == null || blank(user) || !user.equals(a.keycloakUserId()) || blank(a.membershipId()) || blank(a.merchantId())) throw denied();
            return a;
        } catch (RuntimeException ex) { throw denied(); }
    }
    public CurrentActorContext require(String merchant, String store, String id, String action) {
        return requireAction(merchant, store, id, action,
                FinancePermissions.REFUND_DISBURSEMENT.equals(action) ? "SALES_REFUND" : "SALES_RETURN");
    }
    /** Kiem quyen tuong minh theo resourceType (vd ORDER_READ_STORE/ORDERS
     *  cho quan ly xu ly don cua thu ngan khac trong cung Diem). */
    public CurrentActorContext requireAction(String merchant, String store, String id,
                                             String action, String resourceType) {
        var a = actor();
        if (!a.merchantId().equals(merchant) || blank(store)
                || (("STORE".equals(a.membershipScope()) || a.nativeStore()) && !store.equals(a.storeId()))) throw denied();
        try {
            verify(authorization.checkStoreAccess(a.keycloakUserId(), store), a);
            verify(authorization.authorize(action, resourceType, id, merchant, store), a);
            return a;
        } catch (BusinessException ex) {
            if ("OPERATIONAL_SHIFT_REQUIRED".equals(ex.getMessage())) throw ex;
            throw denied();
        } catch (RuntimeException ex) { throw denied(); }
    }
    public CurrentActorContext read(String merchant, String store, String id) {
        for (String action : READ) {
            try { return require(merchant, store, id, action); }
            catch (BusinessException denied) {
                if ("OPERATIONAL_SHIFT_REQUIRED".equals(denied.getMessage())) throw denied;
                /* Try another existing read-capable action, never allow on absence. */
            }
        }
        throw denied();
    }
    private void verify(AuthorizationDecisionDto d, CurrentActorContext a) {
        if (d != null && !d.allowed() && "OPERATIONAL_SHIFT_REQUIRED".equals(d.reason())) {
            throw new BusinessException("OPERATIONAL_SHIFT_REQUIRED", HttpStatus.FORBIDDEN);
        }
        if (d == null || !d.allowed() || !a.merchantId().equals(d.merchantId()) || !a.membershipId().equals(d.membershipId())) throw denied();
    }
    public static BusinessException denied() { return new BusinessException("RETURN_ACCESS_DENIED", HttpStatus.FORBIDDEN); }
    private static boolean blank(String s) { return s == null || s.isBlank(); }
}
