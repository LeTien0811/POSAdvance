/**
 * Kiểu dữ liệu khớp DTO Backend POS catalog (6A-3 + 6B-1-BE).
 * Frontend không tự tính giá/tồn: mọi số lấy nguyên từ Backend.
 * Giá 0 đã cấu hình là priceConfigured=true, effectivePrice=0;
 * chưa cấu hình là effectivePrice=null, priceStatus=PRICE_NOT_CONFIGURED.
 * Hàng dịch vụ/không theo dõi tồn trả số lượng null + UNTRACKED,
 * không phải tồn 0.
 */
export interface PosUnitOption {
  unitCode: string;
  displayName: string | null;
  symbol: string | null;
  barcode: string | null;
  baseUnit: boolean;
  defaultSelling: boolean;
  conversionFactor: number;
  priceConfigured: boolean;
  priceStatus: string | null;
  effectivePrice: number | null;
  currencyCode: string | null;
  priceTier: string | null;
  availableBaseQuantity: number | null;
  sellableQuantity: number | null;
  stockStatus: 'IN_STOCK' | 'OUT_OF_STOCK' | 'UNTRACKED' | string;
}

export interface PosCatalogItem {
  productId: string;
  name: string;
  sku: string | null;
  imageUrl: string | null;
  categoryId: string | null;
  categoryName: string | null;
  productKind: string | null;
  trackInventory: boolean;
  defaultUnitCode: string | null;
  units: PosUnitOption[];
}

export interface PosCatalogPage {
  content: PosCatalogItem[];
  totalElements: number;
  page: number;
  size: number;
}

export interface PosCatalogCategory {
  categoryId: string;
  code: string;
  name: string;
  sortOrder: number;
  productCount: number;
}

export interface PosScanResult {
  item: PosCatalogItem;
  scannedUnitCode: string;
  sellingEnabled: boolean;
  posVisible: boolean;
  effectiveSellable: boolean;
  sellableReason: string | null;
}

/** Đơn vị mặc định để hiện trên thẻ: defaultUnitCode, thiếu thì đơn vị đầu. */
export function defaultUnit(item: PosCatalogItem): PosUnitOption | null {
  return (
    item.units.find((unit) => unit.unitCode === item.defaultUnitCode) ??
    item.units.find((unit) => unit.defaultSelling) ??
    item.units[0] ??
    null
  );
}

export function isServiceItem(item: PosCatalogItem): boolean {
  return item.productKind === 'SERVICE' || !item.trackInventory;
}
