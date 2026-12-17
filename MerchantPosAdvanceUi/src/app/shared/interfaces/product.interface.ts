import type { ProductTypeCode } from './product-type.interface';

export interface Product {
  id: string | number;
  merchantId?: string | number;
  storeId?: string;
  sourceTemplateId?: string;
  name: string;
  categoryId: string | number;
  categoryName?: string;
  activityCode?: string;
  imageUrl?: string;
  taxProfileCode?: string;
  sku?: string;
  barcode?: string;
  unitCode?: string;
  baseUnit?: string;
  description?: string;
  type?: string;
  productType?: ProductTypeCode | null;
  trackInventory?: boolean;
  status?: string;
  creationSource?: string;
  createdByMembershipId?: string;
  updatedByMembershipId?: string;
  createdAt?: string;
  updatedAt?: string;
  version?: number;
  variants?: ProductVariant[];
  productKind?: ProductKind | null;
}
export type ProductKind = 'GOODS' | 'SERVICE';
export interface ProductRequest {
  initialPricing?: { baseSalePrice: number };
  name: string;
  categoryId: string | number;
  unitCode?: string;
  baseUnit?: string;
  description?: string;
  storeId?: string;
  sourceTemplateId?: string;
  imageUrl?: string;
  taxProfileCode?: string;
  sku?: string;
  barcode?: string;
  trackInventory?: boolean;
  status?: string;
  productType?: ProductTypeCode;
  productKind?: ProductKind;

}

export interface ProductVariant {
  id: string | number;
  productId: string | number;
  name: string;
  sku: string | number;
  barcode: string;
  attributes: string;
  originalPrice: number;
  sellingPrice: number;
  minStockLevel: number;
  stock: number;
  version: number;
  status: string;
  type: string;
}

export interface ProductVariantRequest {
  productId: string | number;
  sku?: string;
  barcode?: string;
  attributes: string;
  retailPrice: number;
  minStockLevel: number;
}
