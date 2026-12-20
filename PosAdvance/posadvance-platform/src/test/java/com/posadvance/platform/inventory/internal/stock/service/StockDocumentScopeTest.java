package com.posadvance.platform.inventory.internal.stock.service;

import com.posadvance.platform.authorization.api.AuthorizationApi;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.context.MembershipDomain;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.security.SecurityUtils;
import com.posadvance.platform.inventory.internal.stock.entity.StockDailyClose;
import com.posadvance.platform.inventory.internal.stock.entity.StockIssueVoucher;
import com.posadvance.platform.inventory.internal.stock.entity.StockTakeAdjustment;
import com.posadvance.platform.inventory.internal.stock.repository.StockDailyCloseRepository;
import com.posadvance.platform.inventory.internal.stock.repository.StockIssueVoucherRepository;
import com.posadvance.platform.inventory.internal.stock.repository.StockTakeAdjustmentRepository;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;
import java.util.Optional;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class StockDocumentScopeTest {
    @Test
    void deniesPostingDocumentsFromAnotherStoreOfTheSameMerchant() {
        var actors = mock(CurrentActorContextProvider.class);
        when(actors.current()).thenReturn(new CurrentActorContext("STORE", "actor", "membership", "merchant",
                "STORE_STAFF", MembershipDomain.STORE, "own-store", null, null, null, null, null,
                null, "ACTIVE", null, null));
        var authorization = mock(AuthorizationApi.class);
        var policy = new StockReceiptAccessPolicy(actors, authorization, mock(MerchantQueryApi.class));
        var issues = mock(StockIssueVoucherRepository.class);
        var takes = mock(StockTakeAdjustmentRepository.class);
        var closes = mock(StockDailyCloseRepository.class);
        when(issues.findByIdAndMerchantIdWithLock("id", "merchant"))
                .thenReturn(Optional.of(StockIssueVoucher.builder().storeId("other-store").build()));
        when(takes.findByIdAndMerchantIdWithLock("id", "merchant"))
                .thenReturn(Optional.of(StockTakeAdjustment.builder().storeId("other-store").build()));
        when(closes.findByIdAndMerchantIdWithLock("id", "merchant"))
                .thenReturn(Optional.of(StockDailyClose.builder().storeId("other-store").build()));

        try (var security = mockStatic(SecurityUtils.class)) {
            security.when(SecurityUtils::getCurrentMerchantId).thenReturn("merchant");
            assertEquals("STOCK_RECEIPT_ACCESS_DENIED", assertThrows(BusinessException.class,
                    () -> new StockIssueService(issues, policy, null, null, null).postIssueVoucher("id")).getMessage());
            assertEquals("STOCK_RECEIPT_ACCESS_DENIED", assertThrows(BusinessException.class,
                    () -> new StockTakeService(takes, policy, null, null, null, null).postStockTake("id")).getMessage());
            assertEquals("STOCK_RECEIPT_ACCESS_DENIED", assertThrows(BusinessException.class,
                    () -> new StockDailyCloseService(closes, policy, null, null, null, null).postDailyClose("id")).getMessage());
        }
        verify(issues, never()).save(any());
        verify(takes, never()).save(any());
        verify(closes, never()).save(any());
    }
}
