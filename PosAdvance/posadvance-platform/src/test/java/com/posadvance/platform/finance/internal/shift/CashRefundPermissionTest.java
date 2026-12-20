package com.posadvance.platform.finance.internal.shift;

import com.posadvance.platform.authorization.api.AuthorizationApi;
import com.posadvance.platform.authorization.api.dto.authorization.AuthorizationDecisionDto;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.security.SecurityUtils;
import com.posadvance.platform.finance.api.CashRefundApi;
import com.posadvance.platform.finance.api.query.CashRefundApprovalLookup;
import com.posadvance.platform.finance.api.query.PaymentOrderLookup;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.math.BigDecimal;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

/**
 * Chi hoan tien mat phai dung quyen canonical da seed
 * SALES_REFUND_EXECUTE voi loai tai nguyen SALES_REFUND, khong dung ma cu
 * REFUND_DISBURSEMENT va khong kiem nham sang tai nguyen CASH_SHIFT.
 */
class CashRefundPermissionTest {

    @Test
    void cashRefundDisburseRequiresCanonicalPermission() {
        PaymentOrderLookup orders = mock(PaymentOrderLookup.class);
        CashRefundApprovalLookup approvals = mock(CashRefundApprovalLookup.class);
        CashShiftStore store = mock(CashShiftStore.class);
        CashFundingService funds = mock(CashFundingService.class);
        CurrentActorContextProvider actors = mock(CurrentActorContextProvider.class);
        MerchantQueryApi merchants = mock(MerchantQueryApi.class);
        CurrentActorContext actor = mock(CurrentActorContext.class);
        UUID caseId = UUID.randomUUID();
        when(funds.require("merchant-1", "store-1", caseId.toString(), "SALES_REFUND_EXECUTE"))
                .thenReturn(actor);

        var service = new CashRefundService(orders, approvals, store, funds, actors, merchants);
        assertThrows(BusinessException.class, () -> service.disburse(new CashRefundApi.Command(
                caseId, "order-1", "merchant-1", "store-1", new BigDecimal("60000"))));

        verify(funds).require("merchant-1", "store-1", caseId.toString(), "SALES_REFUND_EXECUTE");
        verify(funds, never()).require(anyString(), anyString(), anyString(), eq("REFUND_DISBURSEMENT"));
    }

    @Test
    void refundExecutionMapsToSalesRefundResourceNotCashShift() {
        CashShiftStore store = mock(CashShiftStore.class);
        CurrentActorContextProvider actors = mock(CurrentActorContextProvider.class);
        AuthorizationApi authorization = mock(AuthorizationApi.class);
        MerchantQueryApi merchants = mock(MerchantQueryApi.class);
        CashShiftProperties properties = mock(CashShiftProperties.class);
        CurrentActorContext actor = mock(CurrentActorContext.class);
        when(actors.current()).thenReturn(actor);
        when(actor.keycloakUserId()).thenReturn("owner-1");
        when(actor.membershipId()).thenReturn("membership-1");
        when(actor.merchantId()).thenReturn("merchant-1");
        when(merchants.isStoreActive("merchant-1", "store-1")).thenReturn(true);
        when(properties.isEnabled()).thenReturn(true);
        AuthorizationDecisionDto allowed = mock(AuthorizationDecisionDto.class);
        when(allowed.allowed()).thenReturn(true);
        when(allowed.merchantId()).thenReturn("merchant-1");
        when(allowed.membershipId()).thenReturn("membership-1");
        when(authorization.checkStoreAccess("owner-1", "store-1")).thenReturn(allowed);
        when(authorization.authorize("SALES_REFUND_EXECUTE", "SALES_REFUND",
                "case-1", "merchant-1", "store-1")).thenReturn(allowed);

        try (MockedStatic<SecurityUtils> security = mockStatic(SecurityUtils.class)) {
            security.when(SecurityUtils::getCurrentKeycloakUserId).thenReturn("owner-1");
            var result = new CashFundingService(store, actors, authorization, merchants, properties)
                    .require("merchant-1", "store-1", "case-1", "SALES_REFUND_EXECUTE");
            assertEquals(actor, result);
        }
        verify(authorization).authorize("SALES_REFUND_EXECUTE", "SALES_REFUND",
                "case-1", "merchant-1", "store-1");
        verify(authorization, never()).authorize(eq("SALES_REFUND_EXECUTE"), eq("CASH_SHIFT"),
                anyString(), anyString(), anyString());
        verify(authorization, never()).authorize(eq("REFUND_DISBURSEMENT"), anyString(),
                anyString(), anyString(), anyString());
    }
}
