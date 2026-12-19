export enum PriceType {
  REGULAR = 'REGULAR',
  PROMO = 'PROMO',
}

export interface ProductPrice {
  id: string | number;
  variantId: string | number;
  retailPrice: string | number;
  priceType: PriceType | string;
  effectiveDate: string;
  endDate: string;
  isActive: boolean;
  createdAt: string;
}

export interface ProductPriceRequest {
  retailPrice: string | number;
  priceType: PriceType | string;
  effectiveDate: string;
  endDate: string;
}

export interface PricingRowDto {
  productId: string;
  productName: string;
  // Backend PricingRowDto: các trường dưới có thể null.
  sku: string | null;
  unitCode: string;
  categoryId?: string | null;
  categoryName?: string | null;
  storeId?: string | null;
  productStatus: string | null;
  merchantBasePrice?: number | null;
  storeBasePrice?: number | null;
  effectivePrice?: number | null;
  currencyCode: string | null;
  priceSource: string | null;
  hasOverride: boolean;
  priceStatus?: string;
  priceUpdatedAt?: string;
  // Đợt 4 Commit 2b: cặp sản phẩm/đơn vị, bốn tầng, cờ Backend.
  merchantId?: string | null;
  configured?: boolean;
  effectiveTier?: string | null;
  displayStatus?: string | null;
  editable?: boolean;
  schedulable?: boolean;
  disabledReason?: string | null;
  nextSchedule?: {
    scheduleId: string;
    storeId: string | null;
    price: number | null;
    startsAt: string;
    endsAt: string | null;
    status: string;
    displayStatus: string;
    version: number | null;
  } | null;
  merchantBaseVersion?: number | null;
  storeBaseVersion?: number | null;
}

export interface StorePriceCellDto {
  storeId: string;
  storeName: string | null;
  price?: number | null;
  isOverride: boolean;
  priceSource: 'STORE_OVERRIDE' | 'MERCHANT_BASE' | 'NOT_CONFIGURED' | 'NOT_APPLICABLE' | null;
  status?: string | null;
}

export interface PriceMatrixRowDto {
  productId: string;
  productName: string;
  sku: string | null;
  unitCode: string | null;
  categoryId?: string | null;
  categoryName?: string | null;
  storeId?: string | null;
  merchantBasePrice?: number | null;
  storePrices: Record<string, StorePriceCellDto> | null;
}

export type BulkAdjustmentType =
  | 'PERCENTAGE_INCREASE'
  | 'PERCENTAGE_DECREASE'
  | 'FIXED_AMOUNT_INCREASE'
  | 'FIXED_AMOUNT_DECREASE'
  | 'SET_FIXED_PRICE';

export type BulkRoundingMode = 'NONE' | 'ROUND_TO_100' | 'ROUND_TO_500' | 'ROUND_TO_1000';

export interface BulkPriceAdjustmentRequest {
  scope?: 'MERCHANT' | 'STORE';
  storeId?: string;
  adjustmentType?: BulkAdjustmentType;
  adjustmentValue?: number;
  roundingMode?: BulkRoundingMode;
  productIds?: string[];
  reason?: string;
  // Đợt 4 Commit 2b: bulk theo cặp sản phẩm/đơn vị tối đa 100.
  items?: {
    storeId: string | null;
    productId: string;
    unitCode: string;
    newPrice: number;
    expectedVersion?: number;
  }[];
}

export interface BulkPriceItemPreviewDto {
  productId: string;
  productName: string | null;
  sku: string | null;
  currentPrice?: number | null;
  newPrice?: number | null;
  diffAmount?: number | null;
  diffPercent?: number | null;
  valid: boolean;
  validationError?: string | null;
  storeId?: string | null;
  unitCode?: string | null;
}

export interface BulkPricePreviewResponse {
  totalCount: number;
  validCount: number;
  invalidCount: number;
  items: BulkPriceItemPreviewDto[];
}

export interface BulkPriceCommitResponse {
  committedCount: number;
  committedAt: string;
  status: string;
  message: string;
}

export interface PriceHistoryDetailDto {
  id: string;
  priceScope: 'SYSTEM_PRODUCT' | 'MERCHANT_PRODUCT' | 'STORE_PRODUCT' | 'SCHEDULED_PRICING';
  productId: string;
  productName: string | null;
  sku: string | null;
  storeId?: string | null;
  storeName?: string | null;
  changeType: string;
  oldPrice?: number;
  newPrice?: number;
  diffAmount?: number;
  reason?: string;
  changedByMembershipId?: string;
  changedByName?: string;
  effectiveAt?: string;
  createdAt: string;
}

export interface ScheduledPricingItem {
  id: string;
  merchantId: string | null;
  storeId?: string | null;
  merchantProductId: string | null;
  pricingMode: string | null;
  baseSalePrice: number | null;
  startsAt: string;
  endsAt: string | null;
  // Đợt 4 (V5_145): PUBLISHED cũ chuẩn hóa thành ACTIVE. EXPIRED
  // là displayStatus tính động, không phải status lưu trữ.
  status: 'DRAFT' | 'ACTIVE' | 'CANCELLED' | 'SUPERSEDED';
  productId?: string | null;
  unitCode?: string | null;
  createdByMembershipId?: string;
  createdAt: string;
  version?: number | null;
  displayStatus?: string | null;
  editable?: boolean | null;
  disabledReason?: string | null;
}

export interface MerchantBasePriceRequest {
  merchantProductId: string;
  productId?: string;
  unitCode?: string;
  baseSalePrice: number;
  currencyCode?: string;
  pricingMode?: string;
  costPricingMethod?: string;
  costPricingValue?: number;
  roundingIncrement?: number;
  expectedVersion?: number;
  reason?: string;
}

export interface StoreBasePriceRequest {
  storeId: string;
  merchantProductId: string;
  productId?: string;
  unitCode?: string;
  baseSalePrice: number;
  currencyCode?: string;
  expectedVersion?: number;
  reason?: string;
}
