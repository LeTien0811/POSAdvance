import { HttpErrorResponse } from '@angular/common/http';
import { TestBed } from '@angular/core/testing';
import { of, throwError } from 'rxjs';
import { MemberDetail, MemberDirectoryApi } from '../member-directory.api';
import { AccountStatusDialogComponent } from './account-status-dialog';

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
};

describe('AccountStatusDialogComponent (commit 4/4)', () => {
  let api: MemberDirectoryApiMock;
  let component: AccountStatusDialogComponent;

  beforeEach(() => {
    api = { list: vi.fn(), detail: vi.fn(), updateBasicInfo: vi.fn(), retryNameSync: vi.fn(), changeAccountStatus: vi.fn() };
    TestBed.configureTestingModule({
      imports: [AccountStatusDialogComponent],
      providers: [{ provide: MemberDirectoryApi, useValue: api }],
    });
    component = TestBed.createComponent(AccountStatusDialogComponent).componentInstance;
  });

  it('khóa: nạp chi tiết, chặn khi thiếu lý do, payload expectedVersion từ chi tiết', () => {
    api.detail.mockReturnValue(of(detail()));
    api.changeAccountStatus.mockReturnValue(of({
      membershipId: 'm1', outcome: 'UPDATED', status: 'INACTIVE',
      statusOrigin: 'ADMIN_LOCK', suspendedUntil: null, version: 4,
    }));
    component.request = { membershipId: 'm1', action: 'LOCK' };
    expect(component.badge()?.label).toBe('Hoạt động');
    expect(component.confirmDisabled()).toBe(true);
    component.reason.set('  vi pham  ');
    expect(component.confirmDisabled()).toBe(false);
    component.confirm();
    expect(api.changeAccountStatus).toHaveBeenCalledWith('m1', 'LOCK',
      { reason: 'vi pham', expectedVersion: 3 });
    expect(component.resultMessage()).toContain('thành công');
  });

  it('đình chỉ: mặc định +7 ngày, chặn mốc quá khứ/quá 90 ngày', () => {
    api.detail.mockReturnValue(of(detail()));
    component.request = { membershipId: 'm1', action: 'SUSPEND' };
    component.reason.set('tam dung');
    const until = component.suspendedUntil();
    expect(until).not.toBeNull();
    const days = ((until as Date).getTime() - Date.now()) / (24 * 60 * 60 * 1000);
    expect(days).toBeGreaterThan(6.9);
    expect(days).toBeLessThan(7.1);
    expect(component.confirmDisabled()).toBe(false);
    component.suspendedUntilLocal.set('2020-01-01T00:00');
    expect(component.confirmDisabled()).toBe(true);
    expect(component.untilError()).toContain('tương lai');
  });

  it('hành động từ menu lỗi thời so với chi tiết thì chặn xác nhận', () => {
    api.detail.mockReturnValue(of(detail({
      status: 'INACTIVE', statusOrigin: 'ADMIN_LOCK',
    })));
    component.request = { membershipId: 'm1', action: 'SUSPEND' };
    component.reason.set('ly do');
    expect(component.badge()?.label).toBe('Đã khóa');
    expect(component.actionStale()).toBe(true);
    expect(component.confirmDisabled()).toBe(true);
    component.selectAction('UNLOCK');
    expect(component.confirmDisabled()).toBe(false);
  });

  it('409 version nạp lại chi tiết nhưng giữ nguyên lý do', () => {
    api.detail.mockReturnValueOnce(of(detail())).mockReturnValueOnce(of(detail({ version: 9 })));
    api.changeAccountStatus.mockReturnValue(throwError(() => new HttpErrorResponse({
      status: 409, error: { status: 'MEMBER_VERSION_CONFLICT' },
    })));
    component.request = { membershipId: 'm1', action: 'LOCK' };
    component.reason.set('ly do quan trong');
    component.confirm();
    expect(component.reason()).toBe('ly do quan trong');
    expect(component.detail()?.version).toBe(9);
    expect(component.banner()).toContain('nạp lại');
  });

  it('403 hiện banner quyền, không đóng dialog', () => {
    api.detail.mockReturnValue(of(detail()));
    api.changeAccountStatus.mockReturnValue(throwError(() => new HttpErrorResponse({
      status: 403, error: { status: 'SYSTEM_PERMISSION_DENIED' },
    })));
    component.request = { membershipId: 'm1', action: 'SUSPEND' };
    component.reason.set('ly do');
    component.confirm();
    expect(component.banner()).toContain('403');
    expect(component.banner()).toContain('SYSTEM_MEMBER_SUSPEND');
    expect(component.visible()).toBe(true);
  });
});
