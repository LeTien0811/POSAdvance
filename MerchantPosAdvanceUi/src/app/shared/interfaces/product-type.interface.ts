/** Danh sách cố định Product Type (ARCH-01B), khớp enum backend ProductType. */
export const PRODUCT_TYPES = [
  { code: 'MERCHANDISE', labelVi: 'Hàng hóa' },
  { code: 'RAW_MATERIAL', labelVi: 'Nguyên vật liệu' },
  { code: 'TOOL_SUPPLY', labelVi: 'Công cụ dụng cụ' },
  { code: 'FINISHED_GOODS', labelVi: 'Thành phẩm' },
  { code: 'SERVICE', labelVi: 'Dịch vụ' },
  { code: 'OTHER', labelVi: 'Khác' },
] as const;
export type ProductTypeCode = (typeof PRODUCT_TYPES)[number]['code'];
export interface StoreSellingSetting {
  storeId: string;
  merchantProductId: string;
  sellingEnabled: boolean;
}
