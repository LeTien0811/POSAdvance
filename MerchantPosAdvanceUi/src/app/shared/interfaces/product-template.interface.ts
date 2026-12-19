/** Mẫu sản phẩm một bảng (Đợt 3B): đọc GET /api/v1/products/templates,
 * nhận mẫu POST /api/v1/products/adopt; endpoint mẫu cũ đã gỡ phần ghi
 * ở Commit 5, chỉ còn GET đọc tương thích phía Backend. */
export interface ProductTemplate {
  templateId: string;
  templateCode: string;
  name: string;
  categoryId: string | null;
  defaultTaxProfileCode: string | null;
  imageUrl: string | null;
  status: string;
  businessActivityCode?: string | null;
}

/** Tham số adopt: giá/VAT/đơn vị Merchant khai rõ, mẫu không chứa giá. */
export interface AdoptProductTemplateRequest {
  categoryId?: string;
  sku?: string;
  barcode?: string;
  unitCode?: string;
  trackInventory?: boolean;
  vatClassification: string; // RATE_0/RATE_5/RATE_8/RATE_10/KCT/KKKNT
  initialPrice: number;
  priceTaxBasis?: string;
  currencyCode?: string;
  productKind?: string;
  productType?: string;
  businessActivityCode?: string | null;
}

export const VAT_OPTIONS = [
  { label: 'VAT 0%', value: 'RATE_0' },
  { label: 'VAT 5%', value: 'RATE_5' },
  { label: 'VAT 8%', value: 'RATE_8' },
  { label: 'VAT 10%', value: 'RATE_10' },
  { label: 'Không chịu thuế (KCT)', value: 'KCT' },
  { label: 'Không kê khai, không tính thuế (KKKNT)', value: 'KKKNT' },
];
