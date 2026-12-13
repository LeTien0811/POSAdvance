export interface LedgerTransaction {
  id: string | number;
  merchantId: string | number;
  orderId: string | number;
  payosOrderCode: string | number;
  amount: number | null;
  paymentMethod: string | null;
  status: string | null;
  createdAt: string | Date;
}
