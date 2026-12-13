export type ProductOnboardingStatus = 'NOT_STARTED' | 'IN_PROGRESS' | 'SKIPPED' | 'COMPLETED';

export type ProductExperienceType =
  | 'SETUP_PRODUCT'
  | 'CREATED_PRODUCT'
  | 'EDITED_PRODUCT'
  | 'NO_PRODUCT'
  | 'CREATED_AND_USE_TEMPLATE';

export type MerchantProductCreationSource = 'MANUAL' | 'TEMPLATE_COPIED' | 'TEMPLATE_EDITED';

export type ProductPriceInitializationMode = 'COPY_SYSTEM_PRICE' | 'CUSTOM_PRICE';

export interface OnboardingStatusResponse {
  merchantId: string;
  onboardingStatus: ProductOnboardingStatus;
  experienceType: ProductExperienceType;
  totalProductCount: number;
  manualProductCount: number;
  adoptedTemplateCount: number;
  canAdoptMoreTemplates: boolean;
  updatedAt?: string;
}

export interface TemplateWithPriceResponse {
  templateId: string;
  templateCode: string;
  name: string;
  categoryId: string;
  categoryName: string;
  imageUrl?: string;
  defaultTaxProfileCode?: string;
  status: string;
  hasSystemPrice: boolean;
  systemBaseSalePrice?: number;
  currencyCode: string;
  systemPriceVersion?: number;
  eligibleForOneClick: boolean;
}

export interface TemplateCustomizationOverride {
  name?: string;
  sku?: string;
  barcode?: string;
  unitCode?: string;
  imageUrl?: string;
  taxProfileCode?: string;
  trackInventory?: boolean;
  customSalePrice?: number;
}

export interface AdoptTemplateItemRequest {
  clientItemId: string;
  templateId: string;
  expectedSystemPriceVersion?: number;
  priceMode: ProductPriceInitializationMode;
  overrides?: TemplateCustomizationOverride;
}

export interface AdoptTemplatesRequest {
  items: AdoptTemplateItemRequest[];
  idempotencyKey?: string;
}

export interface AdoptedProductItemResponse {
  clientItemId: string;
  merchantProductId: string;
  sourceTemplateId: string;
  name: string;
  sku: string;
  creationSource: MerchantProductCreationSource;
  priceInitialized: boolean;
  baseSalePrice: number;
  currencyCode: string;
  readiness: string;
}

export interface AdoptTemplatesResponse {
  createdCount: number;
  priceInitializedCount: number;
  onboardingStatus: ProductOnboardingStatus;
  experienceType: ProductExperienceType;
  products: AdoptedProductItemResponse[];
  message: string;
}

