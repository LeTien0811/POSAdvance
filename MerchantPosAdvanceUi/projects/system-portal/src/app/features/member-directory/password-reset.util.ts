/**
 * Logic thuần đặt lại mật khẩu member (commit 3/3), tách khỏi view để
 * unit test không cần dựng component. Backend là nguồn sự thật: chỉ
 * tài khoản ACTIVE mới đặt lại được, lý do bắt buộc 1..500 sau trim,
 * thành công trả maskedEmail, cooldown/trần 429 kèm details.retryAt.
 */

import { AccountStatusSnapshot } from './account-status.util';

export const PASSWORD_RESET_LABEL = 'Đặt lại mật khẩu';
export const PASSWORD_RESET_ACTIVE_ONLY_TOOLTIP =
  'Chỉ tài khoản đang hoạt động (ACTIVE) mới đặt lại được mật khẩu.';
export const PASSWORD_RESET_REASON_MAX = 500;

/**
 * Dòng đã biết trạng thái khác ACTIVE thì menu disable kèm tooltip.
 * Chưa biết (danh bạ chưa trả trạng thái tài khoản) thì vẫn cho mở
 * dialog; dialog nạp GET chi tiết và chặn xác nhận nếu không ACTIVE.
 */
export function passwordResetMenuDisabled(
    snapshot: AccountStatusSnapshot | null | undefined): boolean {
  return snapshot != null && snapshot.status !== 'ACTIVE';
}

/** Lý do hợp lệ khi sau trim còn 1..500 ký tự. */
export function isValidPasswordResetReason(reason: string): boolean {
  const trimmed = reason.trim();
  return trimmed.length >= 1 && trimmed.length <= PASSWORD_RESET_REASON_MAX;
}

/** Che email để hiện trong dialog xác nhận: a***@example.com. */
export function maskEmail(email: string | null | undefined): string {
  if (!email) return '';
  const at = email.indexOf('@');
  if (at < 1) return '***';
  return email.charAt(0) + '***' + email.slice(at);
}

/**
 * Định dạng mốc retryAt của lỗi 429 thành dd/MM/yyyy HH:mm theo múi
 * giờ Asia/Ho_Chi_Minh, bất kể múi giờ máy người dùng. Rỗng nếu mốc
 * không parse được.
 */
export function formatRetryAt(value: string | Date | null | undefined): string {
  if (value == null) return '';
  const date = value instanceof Date ? value : new Date(value);
  if (Number.isNaN(date.getTime())) return '';
  const parts = new Intl.DateTimeFormat('en-GB', {
    timeZone: 'Asia/Ho_Chi_Minh',
    day: '2-digit', month: '2-digit', year: 'numeric',
    hour: '2-digit', minute: '2-digit', hourCycle: 'h23',
  }).formatToParts(date);
  const part = (type: string): string =>
    parts.find(p => p.type === type)?.value ?? '';
  return part('day') + '/' + part('month') + '/' + part('year')
    + ' ' + part('hour') + ':' + part('minute');
}
