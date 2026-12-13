export interface SettlementEvidence {
  paymentId: string; storeId: string; orderId: string | null; orderCode: string | null;
  amount: string | null; orderAmount: string | null; difference: string | null;
  paymentMethod: string; paymentStatus: string; orderStatus: string | null; occurredAt: string;
  matchStatus: string; bankSettlementStatus: 'PENDING_RECONCILIATION' | 'NOT_APPLICABLE_CASH'; evidenceNote: string;
}
export interface SettlementQuery { storeId?: string; fromDate?: string; toDate?: string; paymentMethod?: string; status?: string; search?: string; page: number; size: number; }
export interface SettlementPage {content: SettlementEvidence[]; totalElements: number; totalPages: number;}
