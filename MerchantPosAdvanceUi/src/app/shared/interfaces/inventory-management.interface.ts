export type InventoryStockStatus =
  | 'IN_STOCK'
  | 'LOW_STOCK'
  | 'OUT_OF_STOCK'
  | 'NEGATIVE_STOCK'
  | 'TRACKED_NO_BALANCE'
  | 'UNTRACKED'
  | 'OUT_OF_STORE_SCOPE';

export interface InventoryRowDto {
  productId: string;
  productName: string;
  sku: string;
  barcode?: string;
  unitCode: string;
  categoryId?: string;
  categoryName?: string;
  scope: 'MERCHANT_WIDE' | 'STORE_SPECIFIC';
  storeId?: string;
  storeName?: string;
  onHandQuantity: number;
  reservedQuantity: number;
  availableQuantity: number;
  trackingMode: 'TRACKED' | 'UNTRACKED';
  stockStatus: InventoryStockStatus;
  lowStockThreshold: number;
  averageUnitCost: number | null;
}

export interface StoreStockSummaryDto {
  storeId: string;
  storeName: string;
  onHandQuantity: number;
  reservedQuantity: number;
  availableQuantity: number;
  averageUnitCost?: number | null;
  stockStatus: InventoryStockStatus;
  trackingMode: string;
}

export interface InventoryMatrixRowDto {
  productId: string;
  productName: string;
  sku: string;
  unitCode: string;
  categoryId?: string;
  categoryName?: string;
  totalOnHand: number;
  totalAvailable: number;
  totalSelectedOnHand?: number;
  totalSelectedAvailable?: number;
  totalMerchantOnHand?: number;
  storeStocks: Record<string, StoreStockSummaryDto>;
}

export type StockDocumentType = 'ALL' | 'RECEIPT' | 'ISSUE' | 'TRANSFER' | 'ADJUSTMENT';

export interface UnifiedStockDocumentDto {
  id: string;
  documentType: StockDocumentType;
  documentNumber: string;
  storeId: string;
  storeName: string;
  targetStoreId?: string;
  targetStoreName?: string;
  status: string;
  totalItems: number;
  totalQuantity: number;
  totalAmount: number | null;
  reason?: string;
  createdByMembershipId: string;
  createdByName?: string;
  createdAt: string;
}

export interface StockDocumentItemDto {
  itemId: string;
  productId: string;
  productName: string;
  sku: string;
  unitCode: string;
  quantity: number;
  unitCost: number | null;
  totalCost: number | null;
  notes?: string;
}

export interface UnifiedStockDocumentDetailDto {
  id: string;
  documentType: StockDocumentType;
  documentNumber: string;
  storeId: string;
  storeName: string;
  targetStoreId?: string;
  targetStoreName?: string;
  status: string;
  totalItems: number;
  totalQuantity: number;
  totalAmount: number | null;
  reason?: string;
  createdByMembershipId: string;
  createdByName?: string;
  createdAt: string;
  updatedAt?: string;
  items: StockDocumentItemDto[];
}

export type ReconciliationStatus =
  | 'MATCHED'
  | 'MISMATCHED'
  | 'INSUFFICIENT_HISTORY'
  | 'UNSUPPORTED_POLICY';

export interface InventoryReconciliationDto {
  merchantId?: string;
  storeId: string;
  storeName: string;
  productId: string;
  productName: string;
  sku: string;
  unitCode: string;
  currentOnHandQty: number;
  calculatedOnHandQty: number;
  difference: number;
  movementCount: number;
  hasOpeningBalance: boolean;
  status: ReconciliationStatus;
  reconciledAt?: string;
  details?: string;
  note?: string;
}

export interface LotReconciliationItem {
  merchantProductId: string;
  inventoryBalanceOnHand: number;
  sumLotBalanceOnHand: number;
  status: 'MATCHED' | 'MISMATCHED';
}

export interface LotReconciliationResponse {
  storeId: string;
  merchantId?: string;
  allMatched: boolean;
  totalCheckedProducts: number;
  items: LotReconciliationItem[];
}

export interface StockReceiptDraftRequest {
  storeId: string;
  receiptNo: string;
  receiptType: 'OPENING_BALANCE' | 'PURCHASE';
  supplierName?: string;
  supplierTaxCode?: string;
  supplierInvoiceNumber?: string;
  supplierInvoiceDate?: string;
  notes?: string;
  items: { merchantProductId: string; quantityReceived: number; unitCost: number }[];
}
export interface StockReceiptResult {
  id: string;
  receiptNo: string;
  status: string;
}

export type StockTransferStatus = 'DRAFT' | 'IN_TRANSIT' | 'RECEIVED' | 'CANCELLED';

export interface StockTransferItemRequest {
  merchantProductId: string;
  quantity: number;
  notes?: string;
}

export interface StockTransferRequest {
  fromStoreId: string;
  toStoreId: string;
  transferNo: string;
  notes?: string;
  items: StockTransferItemRequest[];
}

export interface StockTransferItemResponse {
  id?: string;
  merchantProductId: string;
  productName?: string;
  sku?: string;
  quantity: number;
  notes?: string;
}

export interface StockTransferResponse {
  id: string;
  merchantId?: string;
  fromStoreId: string;
  toStoreId: string;
  transferNo: string;
  status: StockTransferStatus;
  notes?: string;
  createdByMembershipId?: string;
  dispatchedByMembershipId?: string;
  receivedByMembershipId?: string;
  dispatchedAt?: string;
  receivedAt?: string;
  createdAt: string;
  items?: StockTransferItemResponse[];
}
