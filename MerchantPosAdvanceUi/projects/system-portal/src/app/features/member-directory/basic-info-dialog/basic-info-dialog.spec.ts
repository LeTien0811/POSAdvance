import { HttpErrorResponse } from '@angular/common/http';
import { TestBed } from '@angular/core/testing';
import { of, throwError } from 'rxjs';
import { MemberDetail, MemberDirectoryApi } from '../member-directory.api';
import { BasicInfoDialogComponent } from './basic-info-dialog';

function detail(overrides: Partial<MemberDetail> = {}): MemberDetail {
  return {
    membershipId: 'm1', subject: 's1', firstName: 'An', lastName: 'Nguyen',
    fullName: 'Nguyen An', email: 'an@example.com', phone: '0912345678',
    status: 'ACTIVE', statusOrigin: null, suspendedUntil: null,
    statusReason: null, version: 3, nameSyncedAt: null,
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

describe('BasicInfoDialogComponent (MB-04)', () => {
  let api: MemberDirectoryApiMock;
  let component: BasicInfoDialogComponent;

  beforeEach(() => {
    api = { list: vi.fn(), detail: vi.fn(), updateBasicInfo: vi.fn(), retryNameSync: vi.fn(), changeAccountStatus: vi.fn() };
    TestBed.configureTestingModule({
      imports: [BasicInfoDialogComponent],
      providers: [{ provide: MemberDirectoryApi, useValue: api }],
    });
    component = TestBed.createComponent(BasicInfoDialogComponent).componentInstance;
  });

  it('nạp chi tiết, chặn lưu khi thiếu lý do, payload đủ trường', () => {
    api.detail.mockReturnValue(of(detail()));
    api.updateBasicInfo.mockReturnValue(of({
      membershipId: 'm1', version: 4, phoneStatus: 'UPDATED',
      nameSyncStatus: 'PENDING', nameChangeSeq: 1,
    }));
    component.membershipId = 'm1';
    expect(component.saveDisabled()).toBe(true);
    component.reason.set('  sua so  ');
    component.phone.set('+84 912 345 679');
    expect(component.saveDisabled()).toBe(false);
    component.save();
    expect(api.updateBasicInfo).toHaveBeenCalledWith('m1', {
      firstName: 'An', lastName: 'Nguyen', phone: '0912345679',
      expectedVersion: 3, reason: 'sua so',
    });
    expect(component.resultMessage()).toContain('đang đồng bộ');
    expect(component.resultMessage()).not.toContain('đã đổi tên');
  });

  it('PENDING khóa toàn bộ form', () => {
    api.detail.mockReturnValue(of(detail({
      nameSync: {
        status: 'PENDING', nameChangeSeq: 1, attemptCount: 1, lastError: null,
        updatedAt: null, newFirstName: 'Binh', newLastName: 'Tran',
      },
    })));
    component.membershipId = 'm1';
    component.reason.set('ly do');
    expect(component.formLocked()).toBe(true);
    expect(component.saveDisabled()).toBe(true);
  });

  it('FAILED sửa tên khác tên đích thì khóa Retry', () => {
    api.detail.mockReturnValue(of(detail({
      nameSync: {
        status: 'FAILED', nameChangeSeq: 2, attemptCount: 5, lastError: 'loi',
        updatedAt: null, newFirstName: 'Binh', newLastName: 'Tran',
      },
    })));
    component.membershipId = 'm1';
    component.reason.set('thu lai');
    expect(component.retryDisabled()).toBe(false);
    component.firstName.set('Cuong');
    expect(component.retryDisabled()).toBe(true);
  });

  it('409 version nạp lại hồ sơ nhưng giữ nguyên reason', () => {
    api.detail.mockReturnValueOnce(of(detail())).mockReturnValueOnce(of(detail({ version: 9, phone: '0987654321' })));
    api.updateBasicInfo.mockReturnValue(throwError(() => new HttpErrorResponse({
      status: 409, error: { status: 'MEMBER_VERSION_CONFLICT' },
    })));
    component.membershipId = 'm1';
    component.reason.set('ly do quan trong');
    component.save();
    expect(component.reason()).toBe('ly do quan trong');
    expect(component.detail()?.version).toBe(9);
    expect(component.banner()).toContain('nạp lại');
  });
});
