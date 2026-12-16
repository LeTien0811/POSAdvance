import { decomposeOrderLifecycle } from './order-status-presentation';

describe('order-status-presentation', () => {
  it('trả về null khi đơn hàng không tồn tại', () => {
    expect(decomposeOrderLifecycle(null)).toBeNull();
    expect(decomposeOrderLifecycle(undefined)).toBeNull();
  });

  it('phân tách đúng trạng thái đơn AWAITING_PAYMENT', () => {
    const result = decomposeOrderLifecycle({
      status: 'AWAITING_PAYMENT',
      paymentMethod: 'CASH',
      inventoryFulfillmentStatus: 'PENDING_COMMIT',
      inventoryFulfillmentMode: 'RESERVATION',
      returnStatus: 'NONE',
    });

    expect(result).not.toBeNull();
    expect(result?.order.code).toBe('AWAITING_PAYMENT');
    expect(result?.order.tone).toBe('warning');
    expect(result?.payment.code).toBe('UNPAID');
    expect(result?.payment.label).toContain('CASH');
    expect(result?.fulfillment?.code).toBe('PENDING_COMMIT');
    expect(result?.returnInfo).toBeNull();
    expect(result?.hasIncompleteFulfillmentWarning).toBe(false);
  });

  it('bật cảnh báo hasIncompleteFulfillmentWarning khi đơn PAID nhưng tồn kho vẫn PENDING_COMMIT', () => {
    const result = decomposeOrderLifecycle({
      status: 'PAID',
      paymentMethod: 'CASH',
      inventoryFulfillmentStatus: 'PENDING_COMMIT',
      inventoryFulfillmentMode: 'RESERVATION',
      returnStatus: 'NONE',
    });

    expect(result?.order.code).toBe('PAID');
    expect(result?.payment.code).toBe('PAID');
    expect(result?.payment.tone).toBe('success');
    expect(result?.fulfillment?.tone).toBe('warning');
    expect(result?.hasIncompleteFulfillmentWarning).toBe(true);
  });

  it('bật cảnh báo hasIncompleteFulfillmentWarning khi đơn PAID nhưng tồn kho BLOCKED', () => {
    const result = decomposeOrderLifecycle({
      status: 'PAID',
      paymentMethod: 'MANUAL_TRANSFER',
      inventoryFulfillmentStatus: 'BLOCKED',
      inventoryFulfillmentMode: 'RESERVATION',
      returnStatus: 'PARTIAL_RETURN',
    });

    expect(result?.fulfillment?.tone).toBe('error');
    expect(result?.returnInfo?.label).toContain('PARTIAL_RETURN');
    expect(result?.hasIncompleteFulfillmentWarning).toBe(true);
  });

  it('xử lý đơn dịch vụ hoặc phi vật lý (NO_PHYSICAL_STOCK_REQUIRED) không cảnh báo nghẽn kho', () => {
    const result = decomposeOrderLifecycle({
      status: 'PAID',
      paymentMethod: 'CASH',
      inventoryFulfillmentStatus: 'NO_PHYSICAL_STOCK_REQUIRED',
      inventoryFulfillmentMode: 'NON_STOCK',
    });

    expect(result?.fulfillment?.code).toBe('NO_PHYSICAL_STOCK_REQUIRED');
    expect(result?.fulfillment?.label).toContain('Dịch vụ');
    expect(result?.fulfillment?.tone).toBe('info');
    expect(result?.hasIncompleteFulfillmentWarning).toBe(false);
  });

  it('phân tách đúng trạng thái đơn CANCELLED đã hoàn giữ tồn kho', () => {
    const result = decomposeOrderLifecycle({
      status: 'CANCELLED',
      paymentMethod: 'CASH',
      inventoryFulfillmentStatus: 'RELEASED',
    });

    expect(result?.order.code).toBe('CANCELLED');
    expect(result?.order.tone).toBe('error');
    expect(result?.payment.code).toBe('NOT_COLLECTED');
    expect(result?.fulfillment?.code).toBe('RELEASED');
    expect(result?.hasIncompleteFulfillmentWarning).toBe(false);
  });
});
