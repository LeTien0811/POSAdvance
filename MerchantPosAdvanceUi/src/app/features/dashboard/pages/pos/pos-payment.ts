import { PosPayment, PosPaymentMethod } from './pos-cart.types';

export interface PaymentInput { method: PosPaymentMethod; amount: string; reference: string }
export const PAYMENT_LABEL: Readonly<Record<PosPaymentMethod, string>> = {
  CASH: 'Tiền mặt',
  MANUAL_TRANSFER: 'Chuyển khoản thủ công',
  DEBT: 'Ghi nợ',
};

/** Scale 2; chỉ đổi sang JSON number sau khi chứng minh giữ nguyên số xu. */
export function minorUnits(raw: number | string): bigint | null {
  const matched = /^(\d{1,14})(?:[.,](\d{1,2}))?$/.exec(String(raw).trim());
  if (!matched) return null;
  const cents = BigInt(matched[1]) * 100n + BigInt((matched[2] ?? '').padEnd(2, '0'));
  return cents <= 1_000_000_000_000_000n ? cents : null;
}

export function minorText(value: bigint): string {
  return `${value / 100n}.${String(value % 100n).padStart(2, '0')}`;
}

export function validatePosPayments(
  total: number,
  rows: readonly PaymentInput[],
  customerId: string | null,
): { payments: PosPayment[] } | { error: string } {
  const payable = minorUnits(total);
  if (payable === null) return { error: 'Không xác minh được tổng tiền của giỏ đã chốt.' };
  if (payable === 0n) return rows.length === 0
    ? { payments: [] } : { error: 'Đơn bằng 0 không cần phần thanh toán.' };
  if (!rows.length || rows.length > 2 || new Set(rows.map(row => row.method)).size !== rows.length) {
    return { error: 'Chọn tối đa hai phương thức khác nhau.' };
  }
  let due = 0n;
  const payments: PosPayment[] = [];
  for (const row of rows) {
    if (!Object.hasOwn(PAYMENT_LABEL, row.method)) return { error: 'Phương thức không hợp lệ.' };
    const amount = minorUnits(row.amount);
    if (amount === null || amount <= 0n) return { error: 'Số tiền phải dương và có tối đa hai chữ số thập phân.' };
    if (row.method === 'DEBT' && !customerId) {
      return { error: 'Hủy chốt rồi gắn khách trước khi ghi nợ.' };
    }
    if (row.method === 'MANUAL_TRANSFER' && row.reference.trim().length > 255) {
      return { error: 'Mã giao dịch chuyển khoản tối đa 255 ký tự.' };
    }
    due += amount;
    const wire = Number(minorText(amount));
    if (minorUnits(wire) !== amount) return { error: 'Số tiền vượt độ chính xác được hỗ trợ.' };
    const reference = row.method === 'MANUAL_TRANSFER' ? row.reference.trim() : '';
    payments.push({ method: row.method, amount: wire, ...(reference ? { reference } : {}) });
  }
  return due === payable ? { payments } : { error: 'Tổng các phần thanh toán phải đúng bằng tổng của giỏ đã chốt.' };
}
