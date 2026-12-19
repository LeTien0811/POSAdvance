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
  sku: string;
  unitCode: string;
  categoryId?: string;
  categoryName?: string;
  storeId?: string;
  productStatus: 'ACTIVE' | 'INACTIVE';
  merchantBasePrice?: number;
  storeBasePrice?: number;
  effectivePrice?: number;
  currencyCode: string;
  priceSource: 'STORE_OVERRIDE' | 'MERCHANT_BASE' | 'SYSTEM_BASE' | 'NONE';
  hasOverride: boolean;
  priceStatus?: string;
  priceUpdatedAt?: string;
}

export interface StorePriceCellDto {
  storeId: string;
  storeName: string;
  price?: number;
  isOverride: boolean;
  priceSource: 'STORE_OVERRIDE' | 'MERCHANT_BASE' | 'NOT_CONFIGURED' | 'NOT_APPLICABLE';
  status?: string;
}

export interface PriceMatrixRowDto {
  productId: string;
  productName: string;
  sku: string;
  unitCode: string;
  categoryId?: string;
  categoryName?: string;
  storeId?: string;
  merchantBasePrice?: number;
  storePrices: Record<string, StorePriceCellDto>;
}

export type BulkAdjustmentType =
  | 'PERCENTAGE_INCREASE'
  | 'PERCENTAGE_DECREASE'
  | 'FIXED_AMOUNT_INCREASE'
  | 'FIXED_AMOUNT_DECREASE'
  | 'SET_FIXED_PRICE';

export type BulkRoundingMode = 'NONE' | 'ROUND_TO_100' | 'ROUND_TO_500' | 'ROUND_TO_1000';

export interface BulkPriceAdjustmentRequest {
  scope: 'MERCHANT' | 'STORE';
  storeId?: string;
  adjustmentType: BulkAdjustmentType;
  adjustmentValue: number;
  roundingMode?: BulkRoundingMode;
  productIds: string[];
  reason?: string;
}

export interface BulkPriceItemPreviewDto {
  productId: string;
  productName: string;
  sku: string;
  currentPrice?: number;
  newPrice?: number;
  diffAmount?: number;
  diffPercent?: number;
  valid: boolean;
  validationError?: string;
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
  productName: string;
  sku: string;
  storeId?: string;
  storeName?: string;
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
  merchantId: string;
  storeId?: string;
  merchantProductId: string;
  pricingMode: string;
  baseSalePrice: number;
  startsAt: string;
  endsAt: string;
  // Đợt 4 (V5_145): PUBLISHED cũ chuẩn hóa thành ACTIVE.
  status: 'DRAFT' | 'ACTIVE' | 'CANCELLED' | 'SUPERSEDED';
  productId?: string;
  unitCode?: string;
  createdByMembershipId?: string;
  createdAt: string;
}

export interface MerchantBasePriceRequest {
  merchantProductId: string;
  unitCode?: string;
  baseSalePrice: number;
  currencyCode?: string;
  pricingMode?: string;
  costPricingMethod?: string;
  costPricingValue?: number;
  roundingIncrement?: number;
}

export interface StoreBasePriceRequest {
  storeId: string;
  merchantProductId: string;
  unitCode?: string;
  baseSalePrice: number;
  currencyCode?: string;
}
