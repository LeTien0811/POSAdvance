export type ProductManagementView = 'MERCHANT' | 'STORE' | 'MATRIX';

export type ProductScope = 'MERCHANT_WIDE' | 'STORE_SPECIFIC';

export type StoreSettingStatus =
  | 'DEFAULT_ENABLED'
  | 'OVERRIDDEN_ENABLED'
  | 'OVERRIDDEN_DISABLED'
  | 'STORE_SCOPE_MISMATCH';

export type PriceVisibilityStatus =
  | 'CONFIGURED'
  | 'NOT_CONFIGURED'
  | 'HIDDEN_NO_PERMISSION';

export type StockStatus =
  | 'IN_STOCK'
  | 'OUT_OF_STOCK'
  | 'NEGATIVE_STOCK'
  | 'UNTRACKED'
  | 'NOT_INITIALIZED'
  | 'HIDDEN_NO_PERMISSION';

export type PriceSource =
  | 'STORE_SCHEDULED'
  | 'STORE_BASE'
  | 'MERCHANT_SCHEDULED'
  | 'MERCHANT_BASE'
  | 'SYSTEM_BASE';

export interface MerchantProductManagementItem {
  productId: string;
  merchantId: string;
  name: string;
  sku: string;
  barcode?: string;
  unitCode: string;
  categoryId?: string;
  categoryName?: string;
  imageUrl?: string;
  taxProfileCode?: string;
  vatClassification?: string | null;
  productKind?: 'GOODS' | 'SERVICE' | null;
  status: string;
  trackInventory: boolean;
  creationSource?: string;
  productScope: ProductScope;
  storeId?: string;
  restrictedStoreId?: string | null;
  merchantBasePrice?: number;
  priceConfigured?: boolean | null;
  priceVisibilityStatus?: PriceVisibilityStatus;
  currencyCode?: string;
  totalStockQuantity?: number;
  stockStatus: StockStatus;
  createdAt?: string;
  updatedAt?: string;
}

export interface StoreProductManagementItem {
  productId: string;
  merchantId: string;
  storeId: string;
  restrictedStoreId?: string | null;
  name: string;
  sku: string;
  barcode?: string;
  unitCode: string;
  categoryId?: string;
  categoryName?: string;
  imageUrl?: string;
  taxProfileCode?: string;
  vatClassification?: string | null;
  productKind?: 'GOODS' | 'SERVICE' | null;
  trackInventory?: boolean;
  inventoryTrackingMode?: 'UNTRACKED' | 'TRACKED' | 'BATCH' | 'LOT_TRACKED' | null;
  pickingPolicy?: 'FEFO' | 'FIFO' | null;
  productStatus: string;
  productScope: ProductScope;
  creationSource?: string;

  // Store setting
  isAvailableAtStore: boolean;
  storeSettingStatus: StoreSettingStatus;
  storeTrackingMode: string;
  storeSettingReason?: string;

  // Pricing
  merchantBasePrice?: number;
  effectiveDisplayPrice?: number;
  priceSource?: PriceSource;
  priceConfigured?: boolean | null;
  priceVisibilityStatus?: PriceVisibilityStatus;
  currencyCode?: string;

  // Inventory
  onHandQuantity?: number;
  availableQuantity?: number;
  stockStatus: StockStatus;

  // Sellability
  isSellable: boolean;
  notSellableReason?: string;
  sellingUnits?: {
    unitCode: string;
    displayName: string;
    symbol: string;
    conversionFactor: number;
    isBaseUnit: boolean;
    allowFractional: boolean;
    decimalPrecision: number;
    effectivePrice: number | null;
    currencyCode: string;
    priceConfigured: boolean;
    conversionId?: string | null;
    conversionVersion?: number | null;
  }[];

  createdAt?: string;
  updatedAt?: string;
}

export interface StoreProductMatrixItem {
  storeId: string;
  storeName: string;
  isAvailableAtStore: boolean;
  storeSettingStatus: StoreSettingStatus;
  storeTrackingMode: string;
  effectiveDisplayPrice?: number;
  priceSource?: PriceSource;
  priceConfigured?: boolean | null;
  priceVisibilityStatus?: PriceVisibilityStatus;
  onHandQuantity?: number;
  availableQuantity?: number;
  stockStatus: StockStatus;
  isSellable: boolean;
  notSellableReason?: string;
}

export interface ProductMatrixItem {
  productId: string;
  name: string;
  sku: string;
  barcode?: string;
  unitCode: string;
  categoryId?: string;
  categoryName?: string;
  imageUrl?: string;
  productScope: ProductScope;
  merchantBasePrice?: number;
  priceConfigured?: boolean | null;
  priceVisibilityStatus?: PriceVisibilityStatus;
  storeConfigurations: Record<string, StoreProductMatrixItem>;
}

export interface ProductManagementFilterParams {
  view?: ProductManagementView;
  storeId?: string;
  scope?: string;
  categoryId?: string;
  status?: string;
  keyword?: string;
  sellableOnly?: boolean;
  page?: number;
  size?: number;
  sort?: string;
}

