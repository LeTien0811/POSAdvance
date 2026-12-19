import { signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Subject, of, throwError } from 'rxjs';
import { AuthzContextService } from '../../../../../../core/authorization/authz-context.service';
import { StoreContextService } from '../../../../../../core/services/merchants/store-context.service';
import { StaffInvitationService } from '../../../../../../core/services/merchants/staff-invitation.service';
import {
  INCOMPLETE_PAGE_LOAD, WorkingDirectoryApi, WorkingDirectoryEntry, collectAllPages,
} from './working-directory.api';
import { WorkingDirectoryPage } from './working-directory.page';

function entry(partial: Partial<WorkingDirectoryEntry>): WorkingDirectoryEntry {
  return {
    workingId: 'work-1', memberId: 'member-1', displayName: 'Nguyễn Văn An',
    email: 'an@example.com', phone: null, workingScope: 'STORE', workingSpaceId: 'store-1',
    organizationName: 'Chi nhánh 1', memberType: 'STAFF', roleId: 'role-1',
    roleName: 'Thu ngân', roleCode: 'THU_NGAN', roleScope: 'STORE',
    workingStart: '2026-01-01', workingEnd: null, workingEndLabel: 'Không thời hạn',
    timeZoneId: 'Asia/Ho_Chi_Minh', workingStatus: 'WORKING', effectiveStatus: 'WORKING',
    effectiveStatusLabel: 'Đang làm việc', overdueWarning: false, memberStatus: 'ACTIVE',
    memberStatusReason: null, memberStatusOrigin: null, suspendedUntil: null,
    membershipBadgeLabel: null, version: 3, editable: true, canRenew: false,
    canSuspend: true, canActivateMember: false, canTerminate: true,
    canChangeRole: true, disabledReason: null, ...partial,
  };
}

describe('WorkingDirectoryPage (danh bạ kỳ + mời theo WorkingContext)', () => {
  let component: WorkingDirectoryPage;
  let fixture: ComponentFixture<WorkingDirectoryPage>;
  const codes = signal<ReadonlySet<string>>(new Set([
    'STAFF_READ', 'STAFF_MANAGE', 'ROLE_ASSIGN', 'MEMBERSHIP_INVITATION',
  ]));
  const contextType = signal<'GROUP' | 'MERCHANT' | 'STORE' | 'UNRESOLVED'>('MERCHANT');
  const groupId = signal<string | null>(null);
  const merchantId = signal<string | null>('merchant-1');
  const currentStoreId = signal<string | null>(null);
  const workingContext = signal<any>({
    contextType: 'MERCHANT', groupId: null, merchantId: 'merchant-1', storeId: null,
    breadcrumb: [{ type: 'MERCHANT', id: 'merchant-1', name: 'Cửa hàng An' }],
    allowedContextTypes: ['MERCHANT', 'STORE'], roleCodes: [], permissions: [],
  });
  const api = {
    directory: vi.fn(), detail: vi.fn(), roleCandidates: vi.fn(), changeRole: vi.fn(),
    updateTerm: vi.fn(), suspendMember: vi.fn(), activateMember: vi.fn(), terminate: vi.fn(),
    targets: vi.fn(), inviteCandidates: vi.fn(), createInvitation: vi.fn(),
  };
  const invitations = { list: vi.fn(), reissue: vi.fn(), revoke: vi.fn() };

  beforeEach(async () => {
    codes.set(new Set(['STAFF_READ', 'STAFF_MANAGE', 'ROLE_ASSIGN', 'MEMBERSHIP_INVITATION']));
    contextType.set('MERCHANT');
    groupId.set(null);
    merchantId.set('merchant-1');
    currentStoreId.set(null);
    vi.clearAllMocks();
    api.directory.mockReturnValue(of({ rows: [entry({})], total: 1 }));
    api.targets.mockReturnValue(of({
      rows: [{ type: 'STORE', id: 'store-1', name: 'Chi nhánh 1',
        merchantId: 'merchant-1', merchantName: 'Cửa hàng An' }],
      total: 1,
    }));
    api.detail.mockReturnValue(of({ entry: entry({}), history: [], liveRenewal: null }));
    api.roleCandidates.mockReturnValue(of([
      { roleId: 'role-2', name: 'Quản lý cửa hàng', roleScope: 'STORE', version: 1,
        assignable: true, disabledReason: null },
      { roleId: 'role-3', name: 'Chủ sở hữu', roleScope: 'STORE', version: 1,
        assignable: false, disabledReason: 'ROLE_PROTECTED' },
    ]));
    api.suspendMember.mockReturnValue(of({}));
    api.changeRole.mockReturnValue(of({}));
    invitations.list.mockReturnValue(of({ content: [], totalElements: 0 }));

    await TestBed.configureTestingModule({
      imports: [WorkingDirectoryPage],
      providers: [
        { provide: WorkingDirectoryApi, useValue: api },
        { provide: StaffInvitationService, useValue: invitations },
        {
          provide: AuthzContextService,
          useValue: {
            can: (code: string) => codes().has(code),
            canAny: (list: readonly string[]) => list.some((code) => codes().has(code)),
            canAll: (list: readonly string[]) => list.every((code) => codes().has(code)),
          },
        },
        {
          provide: StoreContextService,
          useValue: { contextType, groupId, merchantId, currentStoreId, workingContext },
        },
      ],
    }).compileComponents();
    fixture = TestBed.createComponent(WorkingDirectoryPage);
    component = fixture.componentInstance;
    fixture.detectChanges();
  });

  it('nạp danh bạ theo một computed contextType+id, tên chính mã phụ, Không thời hạn', () => {
    expect(component.workspace()).toEqual({ type: 'MERCHANT', id: 'merchant-1' });
    expect(api.directory).toHaveBeenCalledWith(
      { type: 'MERCHANT', id: 'merchant-1' },
      expect.objectContaining({ page: 0, size: 20 }),
    );
    const text = fixture.nativeElement.textContent as string;
    expect(text).toContain('Nguyễn Văn An');
    expect(text).toContain('Thu ngân');
    expect(text).toContain('THU_NGAN');
    expect(text).toContain('Không thời hạn');
    expect(text).toContain('Đang làm việc');
  });

  it('đổi workspace đóng modal, hủy fetch chi tiết cũ và reset filter/trang', () => {
    const pending = new Subject<any>();
    api.detail.mockReturnValue(pending.asObservable());
    component.levelFilter.set('STORE');
    component.page.set(2);
    component.openDetail(entry({}));
    expect(component.detailOpen()).toBe(true);

    merchantId.set('merchant-2');
    fixture.detectChanges();

    expect(component.detailOpen()).toBe(false);
    expect(component.detail()).toBeNull();
    expect(component.levelFilter()).toBe('');
    expect(component.page()).toBe(0);
    expect(component.saving()).toBe(false);
    // Fetch của context cũ về muộn không ghi đè dữ liệu context mới.
    pending.next({ entry: entry({ displayName: 'Người cũ' }), history: [], liveRenewal: null });
    expect(component.detail()).toBeNull();
  });

  it('keepNotice: banner sau lưu không bị lần nạp lại danh bạ xóa', () => {
    component.openDetail(entry({}));
    fixture.detectChanges();
    component.actionReason.set('Vi phạm quy định');
    component.runMemberAction('SUSPEND');
    expect(api.suspendMember).toHaveBeenCalledWith('work-1', 'Vi phạm quy định', 3);
    expect(component.notice()).toBe('Đã đình chỉ thành viên.');
    expect(component.detailOpen()).toBe(false);
    // load({ keepNotice: true }) đã chạy trong luồng lưu; nạp thường mới xóa.
    expect(component.notice()).toBe('Đã đình chỉ thành viên.');
    component.load();
    expect(component.notice()).toBeNull();
  });

  it('p-table lazy không bắn đúp và guard size<=0', () => {
    const calls = api.directory.mock.calls.length;
    component.onLazyLoad({ first: 0, rows: 20 } as any);
    component.onLazyLoad({ first: 0, rows: 0 } as any);
    expect(api.directory.mock.calls.length).toBe(calls);
    component.onLazyLoad({ first: 20, rows: 20 } as any);
    expect(component.page()).toBe(1);
    expect(api.directory).toHaveBeenLastCalledWith(
      expect.anything(), expect.objectContaining({ page: 1, size: 20 }));
  });

  it('cờ canChangeRole quyết định nạp candidates và chặn role không gán được', () => {
    component.openDetail(entry({ canChangeRole: false, disabledReason: 'Không tự thao tác trên kỳ làm việc của chính mình.' }));
    expect(api.roleCandidates).not.toHaveBeenCalled();
    component.closeDetail();

    component.openDetail(entry({ canChangeRole: true }));
    expect(api.roleCandidates).toHaveBeenCalledWith(
      { type: 'MERCHANT', id: 'merchant-1' }, 'work-1');
    fixture.detectChanges();
    component.actionReason.set('Thăng chức');
    component.selectedRoleId.set('role-3');
    component.saveRole();
    expect(api.changeRole).not.toHaveBeenCalled();
    component.selectedRoleId.set('role-2');
    component.saveRole();
    expect(api.changeRole).toHaveBeenCalledWith('work-1', 'role-2', 'Thăng chức', 3);
  });

  it('xung đột 409 giữ form/lý do và nạp lại chi tiết', () => {
    api.suspendMember.mockReturnValue(throwError(() => ({ status: 409, error: { code: 'WORKING_VERSION_CONFLICT' } })));
    component.openDetail(entry({}));
    fixture.detectChanges();
    const detailCalls = api.detail.mock.calls.length;
    component.actionReason.set('Lý do giữ nguyên');
    component.runMemberAction('SUSPEND');
    expect(component.actionReason()).toBe('Lý do giữ nguyên');
    expect(component.detailOpen()).toBe(true);
    expect(api.detail.mock.calls.length).toBeGreaterThan(detailCalls);
    expect(component.detailError()).toContain('nạp lại');
  });

  it('nạp đa trang dừng khi trang rỗng bất thường, khử trùng và đủ tổng thì dừng', () => {
    const pages = [
      { rows: [{ id: 'a' }, { id: 'a' }], total: 5 },
      { rows: [] as { id: string }[], total: 5 },
    ];
    let calls = 0;
    let failure: unknown = null;
    collectAllPages(() => of(pages[calls++]), (row) => row.id)
      .subscribe({ error: (error) => { failure = error; } });
    expect(calls).toBe(2);
    expect(failure).toBeInstanceOf(Error);
    expect((failure as Error).message).toBe(INCOMPLETE_PAGE_LOAD);

    let done: { id: string }[] = [];
    collectAllPages(
      (page) => of(page === 0
        ? { rows: [{ id: 'a' }, { id: 'b' }], total: 3 }
        : { rows: [{ id: 'b' }, { id: 'c' }], total: 3 }),
      (row) => row.id,
    ).subscribe((rows) => { done = rows; });
    expect(done.map((row) => row.id)).toEqual(['a', 'b', 'c']);
  });
});
