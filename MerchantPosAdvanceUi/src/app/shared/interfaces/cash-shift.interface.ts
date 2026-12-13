export interface CashShift {
  id: string; merchantId: string; storeId: string; cashierId: string; businessDate: string; zoneId: string;
  periodStart: string; periodEnd: string; currencyCode: string | null; status: 'OPEN' | 'LOCKED'; revision: number;
  transactions: {id: string; paymentId: string; orderId: string; amount: string; occurredAt: string; currencyCode: string | null}[];
  evidenceHash: string; expected: string; counted: string | null; variance: string | null;
  cashPosition?: CashPosition | null;
  countReason: string | null; openedAt: string; closedAt: string | null; closeKey: string | null;
}
export interface CashShiftReview {id: string; shiftId: string; actorId: string; decision: string; reason: string; shiftRevision: number; createdAt: string;}
export interface CashShiftCapability {enabled: boolean; zoneId: string | null; multipleShiftsPerDay: boolean | null; businessDate: string | null; boundaryStatus: string; warning: string;}

export interface CashLedgerEntry {
  id: string; shiftId: string; kind: string; amount: string; currencyCode: string;
  giverId: string | null; recipientId: string | null; actorMembershipId: string; confirmedAt: string;
  refundTransactionId: string | null; sourceKey: string; note: string | null;
}
export interface CashPosition {
  openingCashFloat: string; cashSales: string; authorizedCashIn: string; cashRefunds: string;
  otherCashOut: string; cashTransfersOut: string; expectedCash: string; currencyCode: string | null;
  evidenceHash: string; entries: CashLedgerEntry[];
}
export interface CashFunding {
  id: string; shiftId: string; merchantId: string; storeId: string; cashierId: string;
  kind: 'OPENING_FLOAT' | 'CASH_IN'; amount: number; currencyCode: string; giverId: string;
  giverMembershipId: string; sourceKey: string; note: string; proposedAt: string;
}
export interface FloatDefault {
  merchantId: string; storeId: string; revision: number; amount: number; currencyCode: string;
  actorMembershipId: string; configuredAt: string;
}
export interface FundingRequest {kind: 'OPENING_FLOAT' | 'CASH_IN'; amount: number; currencyCode: string; note: string;}
