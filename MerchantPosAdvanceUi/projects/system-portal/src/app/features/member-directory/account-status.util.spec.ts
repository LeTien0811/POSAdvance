import {
  accountStatusBadge, defaultSuspendedUntil, formatDateTime, isAdminLocked,
  parseDateTimeLocalValue, suspendedUntilError, toDateTimeLocalValue,
  validAccountStatusActions,
} from './account-status.util';

describe('account-status.util (commit 4/4)', () => {
  it('badge Hoạt động / Đã khóa / Đình chỉ tới dd/MM/yyyy HH:mm', () => {
    expect(accountStatusBadge({ status: 'ACTIVE', statusOrigin: null, suspendedUntil: null }))
      .toEqual({ label: 'Hoạt động', cssClass: 'badge-active' });
    expect(accountStatusBadge(
      { status: 'INACTIVE', statusOrigin: 'ADMIN_LOCK', suspendedUntil: null })?.label)
      .toBe('Đã khóa');
    const until = new Date(2026, 11, 26, 9, 5).toISOString();
    expect(accountStatusBadge(
      { status: 'SUSPENDED', statusOrigin: null, suspendedUntil: until })?.label)
      .toBe('Đình chỉ tới 26/12/2026 09:05');
    // INACTIVE vòng đời thường không phải khóa admin.
    expect(accountStatusBadge(
      { status: 'INACTIVE', statusOrigin: 'LIFECYCLE', suspendedUntil: null })?.label)
      .toBe('Không hoạt động');
    expect(accountStatusBadge(null)).toBeNull();
  });

  it('hành động hợp lệ theo máy trạng thái Backend', () => {
    expect(validAccountStatusActions(
      { status: 'ACTIVE', statusOrigin: null, suspendedUntil: null }))
      .toEqual(['LOCK', 'SUSPEND']);
    expect(validAccountStatusActions(
      { status: 'INACTIVE', statusOrigin: 'ADMIN_LOCK', suspendedUntil: null }))
      .toEqual(['UNLOCK']);
    expect(validAccountStatusActions(
      { status: 'INACTIVE', statusOrigin: 'LIFECYCLE', suspendedUntil: null }))
      .toEqual(['LOCK']);
    expect(validAccountStatusActions(
      { status: 'SUSPENDED', statusOrigin: null, suspendedUntil: '2026-12-26T00:00:00Z' }))
      .toEqual(['UNSUSPEND', 'SUSPEND', 'LOCK']);
    expect(isAdminLocked(
      { status: 'INACTIVE', statusOrigin: 'ADMIN_LOCK', suspendedUntil: null })).toBe(true);
  });

  it('mốc đình chỉ mặc định +7 ngày, chặn quá khứ và quá 90 ngày', () => {
    const now = new Date(2026, 11, 19, 4, 0);
    expect(defaultSuspendedUntil(now).getTime() - now.getTime())
      .toBe(7 * 24 * 60 * 60 * 1000);
    expect(suspendedUntilError(null, now)).not.toBe('');
    expect(suspendedUntilError(new Date(now.getTime() - 1000), now)).toContain('tương lai');
    expect(suspendedUntilError(
      new Date(now.getTime() + 91 * 24 * 60 * 60 * 1000), now)).toContain('90');
    expect(suspendedUntilError(defaultSuspendedUntil(now), now)).toBe('');
  });

  it('datetime-local round-trip và format', () => {
    const date = new Date(2026, 0, 2, 3, 4);
    expect(toDateTimeLocalValue(date)).toBe('2026-01-02T03:04');
    expect(parseDateTimeLocalValue('2026-01-02T03:04')?.getTime()).toBe(date.getTime());
    expect(parseDateTimeLocalValue('')).toBeNull();
    expect(formatDateTime('khong-phai-ngay')).toBe('');
  });
});
