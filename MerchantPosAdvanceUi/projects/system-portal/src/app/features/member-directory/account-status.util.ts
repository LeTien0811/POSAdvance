/**
 * Logic thuần trạng thái tài khoản member (commit 4/4), tách khỏi view
 * để unit test không cần dựng component. Nguồn sự thật là Backend:
 * status ACTIVE/INACTIVE/SUSPENDED, statusOrigin ADMIN_LOCK/LIFECYCLE,
 * suspendedUntil ISO. Khóa = INACTIVE + ADMIN_LOCK; INACTIVE vòng đời
 * thường (LIFECYCLE) không phải khóa admin và không mở qua luồng này.
 */

import { formatDateTime } from '../../core/date-time.util';

export { formatDateTime };

export type AccountStatusAction = 'LOCK' | 'UNLOCK' | 'SUSPEND' | 'UNSUSPEND';

export interface AccountStatusSnapshot {
  readonly status: string;
  readonly statusOrigin: string | null;
  readonly suspendedUntil: string | null;
}

export const ACCOUNT_STATUS_ACTION_LABEL: Readonly<Record<AccountStatusAction, string>> = {
  LOCK: 'Khóa tài khoản',
  UNLOCK: 'Mở khóa tài khoản',
  SUSPEND: 'Đình chỉ tài khoản',
  UNSUSPEND: 'Gỡ đình chỉ',
};

export const MAX_SUSPEND_DAYS = 90;
export const DEFAULT_SUSPEND_DAYS = 7;

export function isAdminLocked(snapshot: AccountStatusSnapshot): boolean {
  return snapshot.status === 'INACTIVE' && snapshot.statusOrigin === 'ADMIN_LOCK';
}


export interface AccountStatusBadge {
  readonly label: string;
  readonly cssClass: string;
}

/** Badge trạng thái tài khoản; null khi chưa biết trạng thái (danh bạ chưa trả). */
export function accountStatusBadge(
    snapshot: AccountStatusSnapshot | null | undefined): AccountStatusBadge | null {
  if (!snapshot || !snapshot.status) return null;
  if (snapshot.status === 'ACTIVE') {
    return { label: 'Hoạt động', cssClass: 'badge-active' };
  }
  if (snapshot.status === 'SUSPENDED') {
    const until = formatDateTime(snapshot.suspendedUntil);
    return {
      label: until ? 'Đình chỉ tới ' + until : 'Đình chỉ',
      cssClass: 'badge-suspended',
    };
  }
  if (isAdminLocked(snapshot)) {
    return { label: 'Đã khóa', cssClass: 'badge-locked' };
  }
  if (snapshot.status === 'INACTIVE') {
    return { label: 'Không hoạt động', cssClass: 'badge-inactive' };
  }
  return { label: snapshot.status, cssClass: 'badge-inactive' };
}

/**
 * Hành động hợp lệ theo máy trạng thái Backend (MemberAccountStatusEngine):
 * ACTIVE khóa/đình chỉ; đã khóa admin chỉ mở khóa; INACTIVE vòng đời chỉ
 * nâng mức khóa; SUSPENDED gỡ đình chỉ, gia hạn đình chỉ hoặc nâng khóa.
 */
export function validAccountStatusActions(
    snapshot: AccountStatusSnapshot): readonly AccountStatusAction[] {
  if (snapshot.status === 'ACTIVE') return ['LOCK', 'SUSPEND'];
  if (snapshot.status === 'SUSPENDED') return ['UNSUSPEND', 'SUSPEND', 'LOCK'];
  if (isAdminLocked(snapshot)) return ['UNLOCK'];
  if (snapshot.status === 'INACTIVE') return ['LOCK'];
  return [];
}

export function isValidAccountStatusAction(
    snapshot: AccountStatusSnapshot, action: AccountStatusAction): boolean {
  return validAccountStatusActions(snapshot).includes(action);
}

/** Mốc đình chỉ mặc định gợi ý +7 ngày từ thời điểm mở dialog. */
export function defaultSuspendedUntil(now: Date): Date {
  return new Date(now.getTime() + DEFAULT_SUSPEND_DAYS * 24 * 60 * 60 * 1000);
}

/** Kiểm tra mốc kết thúc đình chỉ: bắt buộc, tương lai, tối đa 90 ngày. */
export function suspendedUntilError(until: Date | null, now: Date): string {
  if (until === null || Number.isNaN(until.getTime())) {
    return 'Chọn ngày giờ kết thúc đình chỉ.';
  }
  if (until.getTime() <= now.getTime()) {
    return 'Mốc kết thúc đình chỉ phải ở tương lai.';
  }
  if (until.getTime() > now.getTime() + MAX_SUSPEND_DAYS * 24 * 60 * 60 * 1000) {
    return 'Đình chỉ tối đa ' + MAX_SUSPEND_DAYS + ' ngày; vô thời hạn hãy dùng Khóa.';
  }
  return '';
}

/** Giá trị cho input datetime-local (giờ địa phương, không kèm múi giờ). */
export function toDateTimeLocalValue(date: Date): string {
  const pad = (part: number): string => String(part).padStart(2, '0');
  return date.getFullYear() + '-' + pad(date.getMonth() + 1) + '-' + pad(date.getDate())
    + 'T' + pad(date.getHours()) + ':' + pad(date.getMinutes());
}

/** Parse giá trị datetime-local thành Date địa phương; null nếu rỗng/sai. */
export function parseDateTimeLocalValue(value: string): Date | null {
  if (!value) return null;
  const date = new Date(value);
  return Number.isNaN(date.getTime()) ? null : date;
}
