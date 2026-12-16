import { OrderResponse } from '../interfaces/order.interface';

export type BadgeTone = 'neutral' | 'warning' | 'success' | 'error' | 'info';

export interface StatusBadge {
  code: string;
  label: string;
  tone: BadgeTone;
}

export interface OrderLifecycleBreakdown {
  order: StatusBadge;
  payment: StatusBadge;
  fulfillment: StatusBadge | null;
  returnInfo: StatusBadge | null;
  /** True khi đơn đã PAID nhưng phần xuất kho (inventoryFulfillmentStatus) vẫn đang chờ hoặc bị chặn. */
  hasIncompleteFulfillmentWarning: boolean;
}

export function badgeClasses(tone: BadgeTone): string {
  switch (tone) {
    case 'success':
      return 'bg-alertSuccess-0 text-alertSuccess-200 border border-alertSuccess-100';
    case 'warning':
      return 'bg-alertWarning-0 text-alertWarning-200 border border-alertWarning-100';
    case 'error':
      return 'bg-alertError-0 text-alertError-200 border border-alertError-100';
    case 'info':
      return 'bg-alertInfo-0 text-alertInfo-200 border border-alertInfo-100';
    default:
      return 'bg-greyScale-50 text-greyScale-700 border border-greyScale-200';
  }
}

export function describeOrderStatus(status?: string | null): StatusBadge {
  switch (status) {
    case 'DRAFT':
      return { code: 'DRAFT', label: 'Bản nháp', tone: 'neutral' };
    case 'PENDING':
    case 'PENDING_PAYMENT':
    case 'AWAITING_PAYMENT':
      return { code: status, label: 'Chờ thanh toán', tone: 'warning' };
    case 'PAID':
      return { code: 'PAID', label: 'Đã ghi nhận tiền', tone: 'info' };
    case 'FULFILLED':
      return { code: 'FULFILLED', label: 'Đã xuất hàng', tone: 'info' };
    case 'COMPLETED':
      return { code: 'COMPLETED', label: 'Hoàn thành', tone: 'success' };
    case 'CANCELLED':
    case 'FAILED':
    case 'EXPIRED':
      return { code: status, label: status === 'CANCELLED' ? 'Đã hủy' : status === 'EXPIRED' ? 'Hết hạn' : 'Thất bại', tone: 'error' };
    default:
      return { code: status || 'UNKNOWN', label: status || 'Chưa xác định', tone: 'neutral' };
  }
}

export function describePaymentState(status?: string | null, paymentMethod?: string | null): StatusBadge {
  const methodSuffix = paymentMethod ? ` (${paymentMethod})` : '';
  if (status === 'PAID' || status === 'FULFILLED' || status === 'COMPLETED') {
    return { code: 'PAID', label: `Đã thu tiền${methodSuffix}`, tone: 'success' };
  }
  if (status === 'CANCELLED' || status === 'FAILED' || status === 'EXPIRED') {
    return { code: 'NOT_COLLECTED', label: `Chưa thu${methodSuffix}`, tone: 'error' };
  }
  return { code: 'UNPAID', label: `Chưa thanh toán${methodSuffix}`, tone: 'warning' };
}

export function describeFulfillmentState(
  fulfillmentStatus?: string | null,
  fulfillmentMode?: string | null,
): StatusBadge | null {
  if (!fulfillmentStatus) return null;
  switch (fulfillmentStatus) {
    case 'NO_PHYSICAL_STOCK_REQUIRED':
      return {
        code: fulfillmentStatus,
        label: 'Không cần xuất kho (Dịch vụ / Phi vật lý)',
        tone: 'info',
      };
    case 'PENDING_COMMIT':
      return { code: fulfillmentStatus, label: 'Chờ xác nhận xuất kho', tone: 'warning' };
    case 'COMMITTED':
      return { code: fulfillmentStatus, label: 'Đã xuất / Giữ kho', tone: 'success' };
    case 'BLOCKED':
      return { code: fulfillmentStatus, label: 'Nghẽn xuất kho — Cần đối soát', tone: 'error' };
    case 'RELEASED':
      return { code: fulfillmentStatus, label: 'Đã hoàn giữ tồn kho', tone: 'neutral' };
    default:
      return {
        code: fulfillmentStatus,
        label: fulfillmentMode ? `${fulfillmentStatus} (${fulfillmentMode})` : fulfillmentStatus,
        tone: 'neutral',
      };
  }
}

export function decomposeOrderLifecycle(
  order: Pick<
    OrderResponse,
    'status' | 'paymentMethod' | 'inventoryFulfillmentStatus' | 'inventoryFulfillmentMode' | 'returnStatus'
  > | null | undefined,
): OrderLifecycleBreakdown | null {
  if (!order) return null;
  const orderBadge = describeOrderStatus(order.status);
  const payment = describePaymentState(order.status, order.paymentMethod);
  const fulfillment = describeFulfillmentState(
    order.inventoryFulfillmentStatus,
    order.inventoryFulfillmentMode,
  );
  const returnInfo =
    order.returnStatus && order.returnStatus !== 'NONE'
      ? { code: order.returnStatus, label: `Đổi trả: ${order.returnStatus}`, tone: 'warning' as BadgeTone }
      : null;

  const hasIncompleteFulfillmentWarning =
    order.status === 'PAID' &&
    (order.inventoryFulfillmentStatus === 'PENDING_COMMIT' ||
      order.inventoryFulfillmentStatus === 'BLOCKED');

  return {
    order: orderBadge,
    payment,
    fulfillment,
    returnInfo,
    hasIncompleteFulfillmentWarning,
  };
}
