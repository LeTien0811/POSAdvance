import { OrderResponse } from '../../../../../../shared/interfaces/order.interface';
import { listOrderLifecycle, listPaymentMethod } from './orders-list.page';

function order(status: string, paymentMethod: string, totalAmount = 110000): OrderResponse {
  return { id: 'qa', orderCode: 'ORD-QA', createdAt: '', status, paymentMethod, totalAmount };
}

describe('Order list payment labels', () => {
  it('dịch COMPLETED và không báo đã thu cho đơn ghi nợ', () => {
    const lifecycle = listOrderLifecycle(order('COMPLETED', 'DEBT'));
    expect(lifecycle.order.label).toBe('Hoàn thành');
    expect(lifecycle.payment.label).toBe('Có ghi nợ');
    expect(listPaymentMethod('DEBT')).toBe('Ghi nợ');
  });

  it('không suy đơn đã thu hết từ phương thức đầu trong đơn kết hợp', () => {
    expect(listOrderLifecycle(order('COMPLETED', 'CASH')).payment.label).toBe('Chưa có chi tiết thu tiền');
    expect(listPaymentMethod('MANUAL_TRANSFER')).toBe('Chuyển khoản');
  });

  it('tách đơn bằng 0, đã ghi nhận và chờ thanh toán', () => {
    expect(listOrderLifecycle(order('COMPLETED', 'CASH', 0)).payment.label).toBe('Không phát sinh khoản thu');
    expect(listOrderLifecycle(order('PAID', 'CASH')).payment.label).toBe('Đã ghi nhận thanh toán');
    expect(listOrderLifecycle(order('AWAITING_PAYMENT', 'CASH')).payment.label).toBe('Chờ thanh toán');
    expect(listOrderLifecycle(order('UNEXPECTED', 'X')).order.label).toBe('Chưa xác định');
  });
});
