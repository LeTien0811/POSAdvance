import { HttpErrorResponse, HttpHeaders } from '@angular/common/http';
import { TestBed } from '@angular/core/testing';
import { Subject, of, throwError } from 'rxjs';
import { MemberDetail, MemberDirectoryApi, PasswordResetResult } from '../member-directory.api';
import {
  formatRetryAt, isValidPasswordResetReason, maskEmail, passwordResetMenuDisabled,
} from '../password-reset.util';
import { PasswordResetDialogComponent } from './password-reset-dialog';

function detail(overrides: Partial<MemberDetail> = {}): MemberDetail {
  return {
    membershipId: 'm1', subject: 's1', firstName: 'An', lastName: 'Nguyen',
    fullName: 'Nguyen An', email: 'an@example.com', phone: '0912345678',
    status: 'ACTIVE', statusOrigin: null, suspendedUntil: null, statusReason: null,
    version: 3, nameSyncedAt: null,
    nameSync: {
      status: 'NONE', nameChangeSeq: null, attemptCount: 0, lastError: null,
      updatedAt: null, newFirstName: null, newLastName: null,
    },
    ...overrides,
  };
}

type MemberDirectoryApiMock = {
  list: ReturnType<typeof vi.fn>;
  detail: ReturnType<typeof vi.fn>;
  updateBasicInfo: ReturnType<typeof vi.fn>;
  retryNameSync: ReturnType<typeof vi.fn>;
  changeAccountStatus: ReturnType<typeof vi.fn>;
  resetPassword: ReturnType<typeof vi.fn>;
};

describe('PasswordResetDialogComponent (commit 3/3)', () => {
  let api: MemberDirectoryApiMock;
  let component: PasswordResetDialogComponent;

  beforeEach(() => {
    api = { list: vi.fn(), detail: vi.fn(), updateBasicInfo: vi.fn(), retryNameSync: vi.fn(), changeAccountStatus: vi.fn(), resetPassword: vi.fn() };
    TestBed.configureTestingModule({
      imports: [PasswordResetDialogComponent],
      providers: [{ provide: MemberDirectoryApi, useValue: api }],
    });
    component = TestBed.createComponent(PasswordResetDialogComponent).componentInstance;
  });

  function open(overrides: Partial<MemberDetail> = {}): void {
    api.detail.mockReturnValue(of(detail(overrides)));
    component.request = {
      membershipId: 'm1', displayName: 'Nguyen An', email: 'an@example.com',
    };
  }

  it('lý do bắt buộc 1..500 sau trim, payload chỉ gồm lý do đã trim', () => {
    open();
    expect(component.confirmDisabled()).toBe(true);
    component.reason.set('   ');
    expect(component.confirmDisabled()).toBe(true);
    expect(isValidPasswordResetReason('x'.repeat(501))).toBe(false);
    api.resetPassword.mockReturnValue(of({
      status: 'RESET_EMAIL_SENT', maskedEmail: 'a***@example.com',
      requestedAt: '2026-12-19T01:30:00Z',
    }));
    component.reason.set('  quen mat khau  ');
    expect(component.confirmDisabled()).toBe(false);
    component.confirm();
    expect(api.resetPassword).toHaveBeenCalledWith('m1', 'quen mat khau');
  });

  it('hiện tên + email đã che; thành công phát maskedEmail và đóng dialog', () => {
    open();
    expect(component.displayName()).toBe('Nguyen An');
    expect(component.maskedEmail()).toBe('a***@example.com');
    expect(maskEmail('')).toBe('');
    const sent: PasswordResetResult[] = [];
    component.sent.subscribe(result => sent.push(result));
    api.resetPassword.mockReturnValue(of({
      status: 'RESET_EMAIL_SENT', maskedEmail: 'a***@example.com',
      requestedAt: '2026-12-19T01:30:00Z',
    }));
    component.reason.set('ly do');
    component.confirm();
    expect(sent[0]?.maskedEmail).toBe('a***@example.com');
    expect(component.visible()).toBe(false);
    expect(component.saving()).toBe(false);
  });

  it('đang gửi thì khóa submit và không đóng được dialog', () => {
    open();
    const pending = new Subject<PasswordResetResult>();
    api.resetPassword.mockReturnValue(pending.asObservable());
    component.reason.set('ly do');
    component.confirm();
    expect(component.saving()).toBe(true);
    expect(component.confirmDisabled()).toBe(true);
    component.confirm();
    expect(api.resetPassword).toHaveBeenCalledTimes(1);
    component.close();
    expect(component.visible()).toBe(true);
    pending.next({
      status: 'RESET_EMAIL_SENT', maskedEmail: 'a***@example.com',
      requestedAt: '2026-12-19T01:30:00Z',
    });
    pending.complete();
    expect(component.saving()).toBe(false);
    expect(component.visible()).toBe(false);
  });

  it('lỗi giữ nguyên lý do, dialog vẫn mở', () => {
    open();
    api.resetPassword.mockReturnValue(throwError(() => new HttpErrorResponse({
      status: 502, error: { status: 'KEYCLOAK_HTTP_502' },
    })));
    component.reason.set('ly do quan trong');
    component.confirm();
    expect(component.reason()).toBe('ly do quan trong');
    expect(component.banner()).toContain('502');
    expect(component.visible()).toBe(true);
    expect(component.saving()).toBe(false);
  });

  it('429 hiện retryAt theo giờ Asia/Ho_Chi_Minh và giữ lý do', () => {
    // 01:30 UTC = 08:30 giờ Việt Nam cùng ngày.
    expect(formatRetryAt('2026-12-19T01:30:00Z')).toBe('19/12/2026 08:30');
    open();
    api.resetPassword.mockReturnValue(throwError(() => new HttpErrorResponse({
      status: 429,
      headers: new HttpHeaders({ 'Retry-After': '900' }),
      error: {
        status: 'PASSWORD_RESET_COOLDOWN',
        details: { retryAt: '2026-12-19T01:30:00Z' },
      },
    })));
    component.reason.set('ly do');
    component.confirm();
    expect(component.banner()).toContain('19/12/2026 08:30');
    expect(component.banner()).toContain('giờ Việt Nam');
    expect(component.reason()).toBe('ly do');
  });

  it('tài khoản không ACTIVE: menu disable, dialog chặn xác nhận', () => {
    expect(passwordResetMenuDisabled(
      { status: 'ACTIVE', statusOrigin: null, suspendedUntil: null })).toBe(false);
    expect(passwordResetMenuDisabled(
      { status: 'INACTIVE', statusOrigin: 'ADMIN_LOCK', suspendedUntil: null })).toBe(true);
    expect(passwordResetMenuDisabled(
      { status: 'SUSPENDED', statusOrigin: null, suspendedUntil: null })).toBe(true);
    // Chưa biết trạng thái (danh bạ chưa trả) thì mở dialog để nạp chi tiết.
    expect(passwordResetMenuDisabled(null)).toBe(false);
    open({ status: 'SUSPENDED', suspendedUntil: '2026-12-26T00:00:00Z' });
    component.reason.set('ly do');
    expect(component.notActive()).toBe(true);
    expect(component.confirmDisabled()).toBe(true);
    component.confirm();
    expect(api.resetPassword).not.toHaveBeenCalled();
  });
});
