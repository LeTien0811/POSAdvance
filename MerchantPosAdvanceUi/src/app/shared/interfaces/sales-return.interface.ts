export type ItemCondition = 'GOOD' | 'DAMAGED' | 'MOLDY' | 'EXPIRED' | 'UNKNOWN';

export type FaultAttribution = 'STORE_FAULT' | 'CUSTOMER_FAULT' | 'UNKNOWN';

export type ReturnDisposition = 'PENDING' | 'RESTOCK' | 'QUARANTINE' | 'DISPOSAL';

export type RefundStatus =
  | 'NOT_REQUESTED'
  | 'PENDING_APPROVAL'
  | 'APPROVED'
  | 'REJECTED'
  | 'PENDING_DISBURSEMENT'
  | 'REFUNDED'
  | 'FAILED';

export type ReturnStatus =
  | 'REQUESTED'
  | 'INSPECTING'
  | 'PENDING_APPROVAL'
  | 'APPROVED'
  | 'REJECTED'
  | 'PROCESSING'
  | 'COMPLETED';

export type RefundPaymentMethod = 'CASH' | 'STORE_CREDIT' | 'ORIGINAL_PAYMENT';

// ==========================================
// BACKEND REQUEST DTOs (SSOT)
// ==========================================

export interface CreateReturnEvidenceRequest {
  orderItemId?: string;
  evidenceType: 'IMAGE' | 'NOTE' | 'RECEIPT' | string;
  fileUrl: string;
}

export interface CreateReturnItemRequest {
  orderItemId: string;
  requestedQty: number;
  merchantProductId?: string;
  lotId?: string;
}

export interface CreateReturnCaseRequest {
  orderId: string;
  reason?: string;
  refundRequested: boolean;
  items: CreateReturnItemRequest[];
  evidences?: CreateReturnEvidenceRequest[];
}

export interface PreliminaryInspectionRequest {
  condition: ItemCondition; faultType: FaultAttribution; notes?: string;
  suggestedDisposition?: ReturnDisposition; customerReportedAt?: string;
}

export interface InspectReturnItemRequest {
  receivedQty?: number;
  condition: ItemCondition;
  faultType: FaultAttribution;
  disposition?: ReturnDisposition;
  notes?: string;
}

export interface ApproveRefundRequest {
  approvedRefundAmount?: number;
  notes?: string;
}

export interface RejectRefundRequest {
  rejectionReason: string;
}

export interface DisburseRefundRequest {
  amount: number;
  paymentMethod: 'CASH' | 'MANUAL_BANK_TRANSFER';
  notes?: string;
  /** MANUAL_BANK_TRANSFER: quỹ BANK/E_WALLET chi hoàn + mã giao dịch ngân hàng làm bằng chứng đối soát. */
  moneyAccountId?: string;
  externalReference?: string;
}

// ==========================================
// BACKEND RESPONSE DTOs (SSOT)
// ==========================================

export interface ReturnInspectionResponse {
  id: string;
  condition: ItemCondition | string;
  faultType: FaultAttribution | string;
  inspectorMembershipId?: string | null;
  notes?: string | null;
  inspectedAt?: string | null;
  preliminary?: boolean;
  suggestedDisposition?: ReturnDisposition | null;
  customerReportedAt?: string | null;
}

export interface ReturnCaseItemResponse {
  id: string;
  orderItemId: string;
  merchantProductId?: string | null;
  productName?: string | null;
  sku?: string | null;
  lotId?: string | null;
  lotAllocations?: { lotId: string; baseQuantity: number; unitCost?: number }[] | null;
  lotNumber?: string | null;
  requestedQty: number;
  receivedQty: number;
  unitPrice: number;
  unitCost: number;
  lineTotal: number;
  disposition: ReturnDisposition | string;
  dispositionStatus?: string | null;
  dispositionConfirmedBy?: string | null;
  dispositionConfirmedAt?: string | null;
  inspection?: ReturnInspectionResponse | null;
}

export interface ReturnRefundAllocation {
  sequenceNo: number;
  refundMethod: string;
  amount: number;
  status: string;
  refundTransactionId?: string | null;
  shiftId?: string | null;
  moneyAccountId?: string | null;
  externalReference?: string | null;
  settledAt?: string | null;
}

export interface ReturnCaseResponse {
  id: string;
  returnNo: string;
  orderId: string;
  merchantId?: string | null;
  storeId?: string | null;
  storeName?: string | null;
  returnStatus: ReturnStatus | string;
  refundStatus: RefundStatus | string;
  refundRequested: boolean;
  requestedAmount: number;
  approvedRefundAmount: number;
  actualRefundedAmount: number;
  debtAdjustedAmount?: number;
  refundAllocations?: ReturnRefundAllocation[] | null;
  remainingRefundAmount?: number;
  requestedBy?: string | null;
  approvedBy?: string | null;
  disbursedBy?: string | null;
  disbursedAt?: string | null;
  refundTransactionId?: string | null;
  refundShiftId?: string | null;
  disbursementBlockReason?: string | null;
  refundMethod?: string | null;
  refundMoneyAccountId?: string | null;
  refundExternalReference?: string | null;
  evidences?: ReturnEvidenceResponse[];
  rejectedBy?: string | null;
  rejectionReason?: string | null;
  reason?: string | null;
  requestedAt?: string | null;
  approvedAt?: string | null;
  completedAt?: string | null;
  items: ReturnCaseItemResponse[];
}

export interface SpringPage<T> {
  content: T[];
  totalElements: number;
  totalPages: number;
  size: number;
  number: number;
  empty?: boolean;
  first?: boolean;
  last?: boolean;
}

// ==========================================
// UI & CLIENT-SIDE DTOs (Adapters)
// ==========================================

export interface PhotoEvidenceItem {
  id: string;
  file?: File;
  fileName: string;
  fileSize?: number;
  fileUrl: string;
  isUploaded: boolean;
  uploadedAt: string;
}

export interface ClientReturnItemDraft {
  orderItemId: string;
  merchantProductId: string;
  productName: string;
  sku: string;
  maxReturnableQuantity: number;
  unitPrice: number;
  quantity: number;
  lotId?: string;
  lotNumber?: string;
  isVerifiedLot?: boolean;
  condition: ItemCondition;
  faultAssessment: FaultAttribution;
  proposedDisposition: ReturnDisposition;
  conditionNotes: string;
  photos: PhotoEvidenceItem[];
  customerReportedAt?: string;
}

export interface SalesReturnReceipt {
  returnNumber: string;
  orderCode: string;
  storeName: string;
  storeAddress?: string;
  cashierName?: string;
  returnedAt: string;
  items: {
    productName: string;
    sku: string;
    quantity: number;
    unitPrice: number;
    totalAmount: number;
    disposition: string;
    lotNumber?: string;
  }[];
  totalRefundAmount: number;
  refundMethod: string;
  returnReason: string;
}

export interface QualityLossReportSummary {
  totalDamagedQty: number;
  totalMoldyQty: number;
  totalQuarantinedQty: number;
  totalScrappedQty: number;
  totalScrapLossValue: number;
  totalCases: number;
  byStore: { storeId: string; storeName: string; lossValue: number; itemCount: number }[];
  byCondition: { condition: ItemCondition; count: number; lossValue: number }[];
}

export interface SalesReturnReportSummary {
  totalReturnCases: number;
  approvedCases: number;
  rejectedCases: number;
  pendingCases: number;
  totalItemsReturned: number;
  byReason: { reason: string; count: number }[];
  byStore: { storeId: string; storeName: string; returnCount: number; itemCount: number }[];
}

export interface RefundReportSummary {
  totalProposedAmount: number;
  totalApprovedAmount: number;
  totalDisbursedAmount: number;
  disbursedByCashShift: { cashShiftId: string; shiftCode?: string; amount: number; count: number }[];
  byDate: { date: string; amount: number; count: number }[];
}

export interface ReturnEvidenceResponse {
  id: string;
  returnCaseId: string;
  returnCaseItemId?: string | null;
  evidenceType: string;
  fileUrl?: string | null;
  storageKey?: string | null;
  contentType?: string | null;
  fileSize?: number | null;
  uploadedAt?: string | null;
  fileHash?: string | null;
  uploadedBy?: string | null;
}
