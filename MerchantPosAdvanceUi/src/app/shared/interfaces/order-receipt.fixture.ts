// Synthetic test fixture only. Never imported by production services/components.
import { OrderReceipt } from './order-receipt.interface';
export const TEST_RECEIPT: OrderReceipt = {
  orderId: 'order', orderCode: 'ORD-ORIGINAL', merchantId: 'merchant', storeId: 'store',
  storeName: 'Shop', header: 'Header', footer: 'Footer', presentationProvenance: 'CURRENT_STORE_SETTINGS',
  soldAt: '2026-11-16T09:00:00', status: 'PAID', paymentMethod: 'CASH', currencyCode: null,
  totalAmount: '32000', orderDiscount: '0', vatAmount: null, taxDisclosure: 'NOT_VERIFIED',
  warnings: ['Đơn vị tiền tệ chưa có snapshot'],
  items: [{orderItemId: 'line', name: 'Giá lúc bán', sku: 'SKU', unit: 'Cái', quantity: '2',
    unitPrice: '16000', lineTotal: '32000', allocatedDiscount: '0', vatAmount: null}],
};
