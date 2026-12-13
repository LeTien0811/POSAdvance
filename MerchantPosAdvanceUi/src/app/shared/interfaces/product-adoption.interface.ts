import { ProductTrackingMode } from './lot-management.interface';

export interface ProductAdoptionRequest {
  sourceProductId: string;
  targetStoreId: string;
  localBasePrice: number;
  trackingMode: ProductTrackingMode;
  initialStockQty?: number;
  lowStockThreshold?: number;
  isSellableImmediately?: boolean;
}

export interface ProductAdoptionPreviewDto {
  sourceProductId: string;
  productName: string;
  sku: string;
  barcode?: string;
  unitCode: string;
  categoryName?: string;
  merchantBasePrice?: number;
  recommendedStorePrice?: number;
  taxProfileCode?: string;
  isLotTrackedByDefault?: boolean;
}

export interface PriceSyncDiffDto {
  productId: string;
  productName: string;
  sku: string;
  storeId: string;
  storeName: string;
  currentStorePrice: number;
  sourceMerchantPrice: number;
  priceDifference: number;
  percentageDiff: number;
  lastSyncedAt?: string;
  hasPendingUpdate: boolean;
}

export interface PriceApprovalRequest {
  productId: string;
  storeId: string;
  action: 'APPROVE' | 'REJECT';
  overridePrice?: number;
  notes?: string;
}
