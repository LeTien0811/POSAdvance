export interface SettlementEvidence {
  paymentId: string; storeId: string; orderId: string | null; orderCode: string | null;
  amount: string | null; orderAmount: string | null; difference: string | null;
  paymentMethod: string; paymentStatus: string; orderStatus: string | null; occurredAt: string;
  matchStatus: string; bankSettlementStatus: 'PENDING_RECONCILIATION' | 'NOT_APPLICABLE_CASH'; evidenceNote: string;
  comparisonBasis: 'NONE' | 'CHECKOUT_ALLOCATION' | 'ORDER_TOTAL';
  expectedPaymentAmount: string | null; orderAllocationTotal: string | null; allocatedDebtAmount: string | null;
}
export type SettlementSortField = 'createdAt' | 'id' | 'paymentMethod' | 'amount' | 'status';
export interface SettlementQuery { storeId?: string; fromDate?: string; toDate?: string; paymentMethod?: string; status?: string; search?: string; page: number; size: number; sort?: `${SettlementSortField},${'asc' | 'desc'}`; }
export interface SettlementPage {content: SettlementEvidence[]; totalElements: number; totalPages: number;}
