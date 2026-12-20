package com.posadvance.platform.order.internal.salesreturn.service;

import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.finance.api.CashRefundApi;
import com.posadvance.platform.order.internal.entity.Order;
import com.posadvance.platform.order.internal.entity.OrderItem;
import com.posadvance.platform.order.internal.entity.OrderPaymentAllocation;
import com.posadvance.platform.order.internal.enums.PaymentMethod;
import com.posadvance.platform.order.internal.repository.OrderItemRepository;
import com.posadvance.platform.order.internal.repository.OrderPaymentAllocationRepository;
import com.posadvance.platform.order.internal.repository.OrderRepository;
import com.posadvance.platform.order.internal.salesreturn.dto.request.ApproveRefundRequest;
import com.posadvance.platform.order.internal.salesreturn.dto.response.ReturnCaseResponse;
import com.posadvance.platform.order.internal.salesreturn.entity.ReturnCase;
import com.posadvance.platform.order.internal.salesreturn.entity.ReturnCaseItem;
import com.posadvance.platform.order.internal.salesreturn.entity.ReturnRefundAllocation;
import com.posadvance.platform.order.internal.salesreturn.enums.RefundStatus;
import com.posadvance.platform.order.internal.salesreturn.repository.ReturnCaseRepository;
import com.posadvance.platform.order.internal.salesreturn.repository.ReturnRefundAllocationRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class RefundApprovalAcc1Test {

    @Test
    void approvalWithoutPostingPersistsCappedVatAndKeepsSplitRefundPending() {
        var cases = mock(ReturnCaseRepository.class);
        var access = mock(ReturnAccessPolicy.class);
        var returns = mock(SalesReturnService.class);
        var cashRefunds = mock(CashRefundApi.class);
        var orders = mock(OrderRepository.class);
        var orderItems = mock(OrderItemRepository.class);
        var paymentAllocations = mock(OrderPaymentAllocationRepository.class);
        var allocations = mock(ReturnRefundAllocationRepository.class);
        var service = new RefundExecutionService(cases, access, returns, cashRefunds, orders, orderItems,
                null, null);
        service.refundAllocationContract(paymentAllocations, allocations);

        UUID orderId = UUID.randomUUID(), caseId = UUID.randomUUID(), orderItemId = UUID.randomUUID();
        UUID cashId = UUID.randomUUID(), transferId = UUID.randomUUID();
        String merchant = "merchant", store = "store", member = "approver";
        var actor = mock(CurrentActorContext.class);
        when(actor.membershipId()).thenReturn(member);
        when(access.actor()).thenReturn(actor);
        var scope = mock(ReturnCaseRepository.DisbursementScope.class);
        when(scope.getOrderId()).thenReturn(orderId);
        when(scope.getMerchantId()).thenReturn(merchant);
        when(scope.getStoreId()).thenReturn(store);
        when(cases.findDisbursementScope(caseId)).thenReturn(Optional.of(scope));

        var order = Order.builder().id(orderId).build();
        var original = OrderItem.builder().id(orderItemId).quantity(new BigDecimal("2"))
                .vatAmount(new BigDecimal("20")).build();
        var line = ReturnCaseItem.builder().orderItemId(orderItemId)
                .requestedQty(BigDecimal.ONE).lineTotal(new BigDecimal("110")).build();
        var returned = ReturnCase.builder().id(caseId).orderId(orderId).merchantId(merchant).storeId(store)
                .refundRequested(true).refundStatus(RefundStatus.PENDING_APPROVAL)
                .requestedAmount(new BigDecimal("110")).items(List.of(line)).build();
        var prior = ReturnCase.builder().id(UUID.randomUUID()).approvedVatAmount(new BigDecimal("16")).build();
        when(orders.findByIdWithLock(orderId)).thenReturn(Optional.of(order));
        when(orders.findById(orderId)).thenReturn(Optional.of(order));
        when(cases.findByIdWithLock(caseId)).thenReturn(Optional.of(returned));
        when(cases.findByOrderId(orderId)).thenReturn(List.of(prior, returned));
        when(cases.save(any(ReturnCase.class))).thenAnswer(call -> call.getArgument(0));
        when(orderItems.findByOrderId(orderId)).thenReturn(List.of(original));
        when(paymentAllocations.findByOrderIdOrderBySequenceNoAsc(orderId)).thenReturn(List.of(
                OrderPaymentAllocation.builder().id(cashId).merchantId(merchant).storeId(store).sequenceNo(1)
                        .paymentMethod(PaymentMethod.CASH).amount(new BigDecimal("110")).build(),
                OrderPaymentAllocation.builder().id(transferId).merchantId(merchant).storeId(store).sequenceNo(2)
                        .paymentMethod(PaymentMethod.MANUAL_TRANSFER).amount(new BigDecimal("110")).build()));
        when(allocations.save(any(ReturnRefundAllocation.class))).thenAnswer(call -> call.getArgument(0));
        var response = mock(ReturnCaseResponse.class);
        when(returns.mapToResponse(returned)).thenReturn(response);

        assertThat(service.approveRefund(caseId, ApproveRefundRequest.builder()
                .approvedRefundAmount(new BigDecimal("88")).build())).isSameAs(response);

        assertThat(returned.getRefundStatus()).isEqualTo(RefundStatus.APPROVED);
        assertThat(returned.getApprovedBy()).isEqualTo(member);
        assertThat(returned.getApprovedRefundAmount()).isEqualByComparingTo("88");
        assertThat(returned.getApprovedVatAmount()).isEqualByComparingTo("4");
        assertThat(returned.getActualRefundedAmount()).isZero();
        verify(cases, times(2)).save(returned);
        verify(access, times(2)).require(merchant, store, caseId.toString(), "SALES_RETURN_REFUND_APPROVE");
        var locks = inOrder(orders, cases);
        locks.verify(orders).findByIdWithLock(orderId);
        locks.verify(cases).findByIdWithLock(caseId);

        var captured = ArgumentCaptor.forClass(ReturnRefundAllocation.class);
        verify(allocations, times(2)).save(captured.capture());
        assertThat(captured.getAllValues())
                .extracting(ReturnRefundAllocation::getOrderPaymentAllocationId).containsExactly(cashId, transferId);
        assertThat(captured.getAllValues())
                .extracting(ReturnRefundAllocation::getRefundMethod).containsExactly("CASH", "MANUAL_BANK_TRANSFER");
        assertThat(captured.getAllValues()).allSatisfy(allocation -> {
            assertThat(allocation.getReturnCaseId()).isEqualTo(caseId);
            assertThat(allocation.getAmount()).isEqualByComparingTo("44");
            assertThat(allocation.getStatus()).isEqualTo("PENDING");
        });
        verifyNoInteractions(cashRefunds);
    }
}
