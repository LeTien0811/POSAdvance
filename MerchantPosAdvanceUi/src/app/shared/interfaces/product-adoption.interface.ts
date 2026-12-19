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
