import { signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Subject, of, throwError } from 'rxjs';
import { StoreContextService } from '../../../../../../core/services/merchants/store-context.service';
import {
  RenewalView, WorkingRenewalApi, memberCanRespond, renewalActions,
  renewalErrorMessage, shortContentHash,
} from './working-renewal.api';
import { WorkingRenewalPage } from './working-renewal.page';

function renewal(partial: Partial<RenewalView>): RenewalView {
  return {
    renewalId: 'renewal-1', workingId: 'work-1', memberId: 'member-1',
    workingScope: 'STORE', workingSpaceId: 'store-1', roleId: 'role-1',
    workingStart: '2026-07-01', workingEnd: '2027-01-01',
    timeZoneId: 'Asia/Ho_Chi_Minh', description: 'Gia hạn hợp đồng',
    status: 'PENDING_SIGNATURE', revision: 2, contentHash: 'abcdef0123456789',
    signedAt: null, decidedAt: null, decidedBy: null, decisionReason: null,
    newWorkingId: null, previousRenewalId: null, version: 4,
    cancelledBy: null, cancellationReason: null, cancelledAt: null, ...partial,
  };
}

describe('WorkingRenewalPage (hộp thư gia hạn của member)', () => {
  let component: WorkingRenewalPage;
  let fixture: ComponentFixture<WorkingRenewalPage>;
  const contextType = signal<'GROUP' | 'MERCHANT' | 'STORE' | 'UNRESOLVED'>('STORE');
  const groupId = signal<string | null>(null);
  const merchantId = signal<string | null>('merchant-1');
  const currentStoreId = signal<string | null>('store-1');
  const workingContext = signal<any>(null);
  const api = {
    own: vi.fn(), ownDetail: vi.fn(), sign: vi.fn(), reject: vi.fn(),
    managed: vi.fn(), detail: vi.fn(), create: vi.fn(), edit: vi.fn(),
    submit: vi.fn(), returnToDraft: vi.fn(), approve: vi.fn(),
    managerReject: vi.fn(), cancel: vi.fn(),
  };

  beforeEach(async () => {
    contextType.set('STORE');
    currentStoreId.set('store-1');
    vi.clearAllMocks();
    api.own.mockReturnValue(of({ rows: [renewal({})], total: 1 }));
    api.ownDetail.mockReturnValue(of(renewal({})));
    api.sign.mockReturnValue(of(renewal({ status: 'PENDING_APPROVAL', signedAt: '2026-06-01T00:00:00Z' })));
    api.reject.mockReturnValue(of(renewal({ status: 'REJECTED' })));

    await TestBed.configureTestingModule({
      imports: [WorkingRenewalPage],
      providers: [
        { provide: WorkingRenewalApi, useValue: api },
        {
          provide: StoreContextService,
          useValue: { contextType, groupId, merchantId, currentStoreId, workingContext },
        },
      ],
    }).compileComponents();
    fixture = TestBed.createComponent(WorkingRenewalPage);
    component = fixture.componentInstance;
    fixture.detectChanges();
  });

  it('member thường xem đơn của mình, nhãn trạng thái và revision thân thiện', () => {
    expect(api.own).toHaveBeenCalledWith(0, 20);
    const text = fixture.nativeElement.textContent as string;
    expect(text).toContain('Chờ thành viên xác nhận');
    expect(text).toContain('Cần bạn xác nhận');
    expect(text).toContain('#2');
    expect(shortContentHash('abcdef0123456789')).toBe('abcdef0123…');
  });

  it('ký xác nhận bắt buộc tick, gửi đúng version + contentHash, keepNotice', () => {
    component.openDetail(renewal({}));
    fixture.detectChanges();
    component.sign();
    expect(api.sign).not.toHaveBeenCalled();
    expect(component.detailError()).toContain('tick xác nhận');

    component.confirmed.set(true);
    component.sign();
    expect(api.sign).toHaveBeenCalledWith('renewal-1', 4, 'abcdef0123456789');
    expect(component.detail()?.status).toBe('PENDING_APPROVAL');
    expect(component.notice()).toContain('Đã ký xác nhận');
    // load({ keepNotice: true }) sau ký không xóa banner; nạp thường mới xóa.
    expect(component.notice()).toContain('Đã ký xác nhận');
    component.load();
    expect(component.notice()).toBeNull();
  });

  it('từ chối bắt buộc lý do', () => {
    component.openDetail(renewal({}));
    fixture.detectChanges();
    component.reject();
    expect(api.reject).not.toHaveBeenCalled();
    component.rejectReason.set('Chưa muốn gia hạn');
    component.reject();
    expect(api.reject).toHaveBeenCalledWith('renewal-1', 4, 'Chưa muốn gia hạn');
    expect(component.detail()?.status).toBe('REJECTED');
  });

  it('404 hiển thị chung một câu, không lộ đơn người khác (anti-enumeration)', () => {
    api.ownDetail.mockReturnValue(throwError(() => ({
      status: 404, error: { code: 'RENEWAL_NOT_FOUND', message: 'Không tìm thấy đơn gia hạn.' },
    })));
    component.openDetail(renewal({ renewalId: 'renewal-cua-nguoi-khac' }));
    expect(component.detailError()).toBe('Không tìm thấy đơn gia hạn.');
    expect(renewalErrorMessage({ status: 404 }, 'x')).toBe('Không tìm thấy đơn gia hạn.');
  });

  it('409 khi ký giữ tick/lý do và nạp lại revision mới nhất', () => {
    api.sign.mockReturnValue(throwError(() => ({ status: 409, error: { code: 'RENEWAL_STATE_OR_REVISION_CHANGED' } })));
    component.openDetail(renewal({}));
    fixture.detectChanges();
    const detailCalls = api.ownDetail.mock.calls.length;
    component.confirmed.set(true);
    component.rejectReason.set('Lý do giữ nguyên');
    component.sign();
    expect(component.confirmed()).toBe(true);
    expect(component.rejectReason()).toBe('Lý do giữ nguyên');
    expect(api.ownDetail.mock.calls.length).toBeGreaterThan(detailCalls);
    expect(component.detailError()).toContain('vẫn được giữ');
  });

  it('đổi workspace đóng modal, hủy fetch cũ, reset trang và không kẹt saving', () => {
    const pending = new Subject<any>();
    api.ownDetail.mockReturnValue(pending.asObservable());
    component.page.set(2);
    component.openDetail(renewal({}));
    expect(component.detailOpen()).toBe(true);

    currentStoreId.set('store-2');
    fixture.detectChanges();

    expect(component.detailOpen()).toBe(false);
    expect(component.detail()).toBeNull();
    expect(component.page()).toBe(0);
    expect(component.saving()).toBe(false);
    pending.next(renewal({ revision: 99 }));
    expect(component.detail()).toBeNull();
  });

  it('p-table lazy không bắn đúp và guard size<=0', () => {
    const calls = api.own.mock.calls.length;
    component.onLazyLoad({ first: 0, rows: 20 } as any);
    component.onLazyLoad({ first: 0, rows: 0 } as any);
    expect(api.own.mock.calls.length).toBe(calls);
    component.onLazyLoad({ first: 20, rows: 20 } as any);
    expect(component.page()).toBe(1);
    expect(api.own).toHaveBeenLastCalledWith(1, 20);
  });

  it('ma trận thao tác theo trạng thái + quyền quản lý, hủy được APPROVED (DEC-04)', () => {
    expect(renewalActions('DRAFT', true)).toEqual({
      edit: true, submit: true, returnToDraft: false,
      approve: false, managerReject: false, cancel: true,
    });
    expect(renewalActions('PENDING_SIGNATURE', true).returnToDraft).toBe(true);
    expect(renewalActions('PENDING_APPROVAL', true)).toEqual({
      edit: true, submit: false, returnToDraft: false,
      approve: true, managerReject: true, cancel: true,
    });
    expect(renewalActions('APPROVED', true).cancel).toBe(true);
    expect(renewalActions('APPLIED', true).cancel).toBe(false);
    expect(renewalActions('PENDING_APPROVAL', false).approve).toBe(false);
    expect(memberCanRespond('PENDING_SIGNATURE')).toBe(true);
    expect(memberCanRespond('PENDING_APPROVAL')).toBe(false);
    expect(renewalErrorMessage(
      { status: 403, error: { code: 'RENEWAL_SELF_APPROVAL_DENIED' } }, 'x'))
      .toContain('không tự duyệt');
  });
});
