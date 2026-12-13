import { ReturnCaseResponse } from '../../../../../../shared/interfaces/sales-return.interface';
// Synthetic data for offline tests only. Never imported by production components/services.
export const RETURN_CASE: ReturnCaseResponse = {
  id: 'ret-1', returnNo: 'RET-TEST', orderId: 'order-1', merchantId: 'merchant-1', storeId: 'store-1',
  returnStatus: 'REQUESTED', refundStatus: 'PENDING_APPROVAL', refundRequested: true,
  requestedAmount: 16000, approvedRefundAmount: 0, actualRefundedAmount: 0,
  items: [{ id: 'return-item-1', orderItemId: 'order-item-1', requestedQty: 1, receivedQty: 0,
    unitPrice: 16000, unitCost: 10000, lineTotal: 16000, disposition: 'PENDING' }],
};
