package com.posadvance.platform.finance.api.query;

import java.util.*;

/** Consumer-owned synchronous read port, fulfilled by the Order module.
 * Management callers supply backend-authorized Store scope; webhook callers use
 * the Store bound to the verified persisted Payment, never request-selected scope. */
public interface PaymentOrderLookup {
    /** Mandatory caller transaction. Acquire authoritative Order FOR UPDATE BEFORE
     * any Payment row write/lock or provider initialization. Never call OrderService.
     * Missing/mismatched target is fail-closed; terminal rows remain visible for late-success audit. */
    Optional<PaymentOrderSnapshot> lockForPayment(String orderId, String paymentStoreId);
    Optional<PaymentOrderSnapshot> findForPayment(String orderId,String paymentStoreId);
    Map<String,PaymentOrderSnapshot> findForStores(Collection<String> orderIds,Collection<String> scopedStoreIds);
    List<PaymentOrderSnapshot> findRecentPaidForStores(Collection<String> scopedStoreIds,int limit);
    /** Dòng phân bổ thanh toán đã lưu của checkout (6B): Finance đối chiếu
     * đúng allocationId/đơn/Chuỗi/Điểm/phương thức/số tiền trước khi ghi
     * tiền thực thu, không chỉ kiểm số tiền <= tổng đơn. Mặc định rỗng =
     * fail-closed cho implementer chưa hỗ trợ. Caller transaction bắt buộc,
     * gọi sau lockForPayment. */
    default Optional<PaymentAllocationSnapshot> findAllocationForPayment(
            String allocationId, String orderId, String paymentStoreId) {
        return Optional.empty();
    }
    /** Batch read of immutable checkout allocations for already authorized Order/Store scope. */
    default Map<String,List<PaymentAllocationSnapshot>> findAllocationsForReconciliation(
            Collection<String> orderIds, Collection<String> scopedStoreIds, String merchantId) {
        throw new UnsupportedOperationException("Reconciliation allocation evidence unavailable");
    }
}
