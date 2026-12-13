export interface Inventory {
  id: string | number;
  merchantId: string | number;
  variantId: string | number;
  batchName: string;
  quantity: number;
  importPrice: number | string;
  status: string;
  createdAt: string;
  version: string | number;
}

export interface InventoryDTO {
  variantId: string | number;
  boxes: number;
  quantityPerBox: number;
  pricePerBox: number | string;
  batchName: string;
}
