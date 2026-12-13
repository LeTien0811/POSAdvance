export type LotStatus = 'ACTIVE' | 'QUARANTINE' | 'BLOCKED' | 'EXPIRED';

export type PickingPolicy = 'FIFO' | 'FEFO';

export type ProductTrackingMode = 'UNTRACKED' | 'QUANTITY_TRACKED' | 'LOT_TRACKED';

export interface StockLot {
  id: string;
  lotNumber: string;
  productId: string;
  productName: string;
  sku: string;
  storeId: string;
  storeName?: string;
  onHandQty: number;
  availableQty: number;
  reservedQty: number;
  expiryDate?: string;
  mfgDate?: string;
  status: LotStatus;
  unitCost?: number | null;
  createdAt?: string;
  updatedAt?: string;
}

export interface StoreLotPriority {
  id: string;
  storeId: string;
  productId: string;
  productName?: string;
  lotId: string;
  lotNumber: string;
  rank: number;
  pickingPolicy: PickingPolicy;
  effectiveFrom?: string;
  effectiveTo?: string;
  status: 'ACTIVE' | 'INACTIVE';
  expiryDate?: string;
  availableQty?: number;
}

export interface LotAllocationItem {
  lotId: string;
  lotNumber: string;
  allocatedQty: number;
  availableQty: number;
  expiryDate?: string;
  mfgDate?: string;
  rank?: number;
}

export interface LotAllocationPreview {
  productId: string;
  productName?: string;
  storeId: string;
  requestedQty: number;
  totalAllocatedQty: number;
  remainingShortageQty: number;
  pickingPolicy: PickingPolicy;
  allocatedLots: LotAllocationItem[];
  isFullyAllocated: boolean;
  notes?: string;
}

export interface LotStatusChangeRequest {
  lotId: string;
  newStatus: LotStatus;
  reason?: string;
}

export interface LotPriorityUpdateRequest {
  priorityId: string;
  rank: number;
  pickingPolicy: PickingPolicy;
  status: 'ACTIVE' | 'INACTIVE';
  effectiveFrom?: string;
  effectiveTo?: string;
}
