import { signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Observable, Subject, of, throwError } from 'rxjs';
import { AuthorizationFacade } from '../../../../../../core/authorization/authorization.facade';
import { AuthzContextService } from '../../../../../../core/authorization/authz-context.service';
import { StoreContextService } from '../../../../../../core/services/merchants/store-context.service';
import { ApiService } from '../../../../../../core/services/systems/api.service';
import {
  BusinessRoleDefinition,
  SystemPermission,
} from '../../../../../../core/models/staff-access.model';
import { RoleManagementPage } from './role-management.page';
import {
  INCOMPLETE_PAGE_LOAD,
  RoleManagementApi,
  collectAllPages,
  permissionDisabledReasonLabel,
  roleDisabledReasonLabel,
} from './role-management.api';

function permission(partial: Partial<SystemPermission>): SystemPermission {
  return {
    permissionId: 'perm-1',
    code: 'ORDER_READ',
    resource: 'ORDER',
    action: 'READ',
    description: '',
    status: 'ACTIVE',
    permissionScope: 'STORE',
    grantable: true,
    grantClassification: 'REDELEGABLE',
    disabledReason: null,
    ...partial,
  };
}

function role(partial: Partial<BusinessRoleDefinition>): BusinessRoleDefinition {
  return {
    roleId: 'role-1',
    merchantId: 'merchant-1',
    code: 'THU_NGAN',
    name: 'Thu ngân',
    description: 'Bán hàng tại quầy',
    roleScope: 'STORE',
    status: 'ACTIVE',
    createdBy: null,
    createdAt: '2026-12-19T00:00:00',
    version: 3,
    assignedStaffCount: 0,
    editable: true,
    statusEditable: true,
    assignable: true,
    copyable: true,
    sourceKind: 'ORGANIZATION',
    ownerScope: 'MERCHANT',
    ownerId: 'merchant-1',
    ownerName: 'Cửa hàng An',
    createdScope: 'STORE',
    createdSpaceId: 'store-1',
    createdSpaceName: 'Chi nhánh 1',
    holderCount: 2,
    disabledReason: null,
    permissions: [permission({})],
    ...partial,
  };
}

describe('RoleManagementPage (customer role theo WorkingContext)', () => {
  let component: RoleManagementPage;
  let fixture: ComponentFixture<RoleManagementPage>;
  const codes = signal<ReadonlySet<string>>(
    new Set(['MEMBER_ROLE_READ', 'MEMBER_ROLE_MANAGE', 'ROLE_AUDIT_READ']),
  );
  const contextType = signal<'GROUP' | 'MERCHANT' | 'STORE' | 'UNRESOLVED'>('STORE');
  const groupId = signal<string | null>(null);
  const merchantId = signal<string | null>('merchant-1');
  const currentStoreId = signal<string | null>('store-1');
  const workingContext = signal<any>({
    contextType: 'STORE',
    groupId: null,
    merchantId: 'merchant-1',
    storeId: 'store-1',
    breadcrumb: [
      { type: 'MERCHANT', id: 'merchant-1', name: 'Cửa hàng An' },
      { type: 'STORE', id: 'store-1', name: 'Chi nhánh 1' },
    ],
    allowedContextTypes: ['MERCHANT', 'STORE'],
    roleCodes: [],
    permissions: [],
  });
  const api = {
    listRoles: vi.fn(),
    allPermissionOptions: vi.fn(),
    replacementCandidates: vi.fn(),
    create: vi.fn(),
    update: vi.fn(),
    changeStatus: vi.fn(),
    history: vi.fn(),
  };

  beforeEach(async () => {
    codes.set(new Set(['MEMBER_ROLE_READ', 'MEMBER_ROLE_MANAGE', 'ROLE_AUDIT_READ']));
    contextType.set('STORE');
    groupId.set(null);
    merchantId.set('merchant-1');
    currentStoreId.set('store-1');
    workingContext.set({
      contextType: 'STORE',
      groupId: null,
      merchantId: 'merchant-1',
      storeId: 'store-1',
      breadcrumb: [
        { type: 'MERCHANT', id: 'merchant-1', name: 'Cửa hàng An' },
        { type: 'STORE', id: 'store-1', name: 'Chi nhánh 1' },
      ],
      allowedContextTypes: ['MERCHANT', 'STORE'],
      roleCodes: [],
      permissions: [],
    });
    vi.clearAllMocks();
    api.listRoles.mockReturnValue(of({ rows: [role({})], total: 1 }));
    api.allPermissionOptions.mockReturnValue(of([permission({})]));
    api.replacementCandidates.mockReturnValue(
      of([role({ roleId: 'role-2', code: 'THU_NGAN_2', name: 'Thu ngân ca tối' })]),
    );
    api.create.mockReturnValue(of(role({ roleId: 'role-new' })));
    api.update.mockReturnValue(of(role({ updatedInPlace: true })));
    api.changeStatus.mockReturnValue(of(role({ status: 'INACTIVE' })));
    api.history.mockReturnValue(of({ rows: [], total: 0 }));

    await TestBed.configureTestingModule({
      imports: [RoleManagementPage],
      providers: [
        { provide: RoleManagementApi, useValue: api },
        {
          provide: AuthzContextService,
          useValue: {
            can: (code: string) => codes().has(code),
            canAny: (list: readonly string[]) => list.some((code) => codes().has(code)),
          },
        },
        {
          provide: StoreContextService,
          useValue: { contextType, groupId, merchantId, currentStoreId, workingContext },
        },
        { provide: AuthorizationFacade, useValue: { refresh: vi.fn(() => of(null)) } },
      ],
    }).compileComponents();
    fixture = TestBed.createComponent(RoleManagementPage);
    component = fixture.componentInstance;
    fixture.detectChanges();
  });

  it('nhãn phạm vi/trạng thái dùng thuật ngữ Owner, không hiện enum', () => {
    expect(component.scopeLabel('GROUP')).toBe('Hệ Thống Kinh Doanh');
    expect(component.scopeLabel('MERCHANT')).toBe('Chuỗi Kinh Doanh');
    expect(component.scopeLabel('STORE')).toBe('Điểm Kinh Doanh');
    expect(component.statusLabel('ACTIVE')).toBe('Đang hoạt động');
    expect(component.statusLabel('INACTIVE')).toBe('Đã ngưng');
  });

  it('nạp tab tổ chức theo contextType+id, breadcrumb WorkingContext, tên chính mã phụ', () => {
    expect(component.workspace()).toEqual({ type: 'STORE', id: 'store-1' });
    expect(component.breadcrumb()).toEqual(['Cửa hàng An', 'Chi nhánh 1']);
    expect(component.allowedScopes()).toEqual(['STORE']);
    expect(api.listRoles).toHaveBeenCalledWith(
      expect.objectContaining({ source: 'ORGANIZATION', page: 0, size: 20 }),
    );
    const text = fixture.nativeElement.textContent as string;
    expect(text).toContain('Thu ngân');
    expect(text).toContain('THU_NGAN');
    expect(text).toContain('Chi nhánh 1');
  });

  it('đổi tab role mẫu + bộ lọc scope/trạng thái reset trang và lọc phía server', () => {
    component.page.set(2);
    component.selectTab('SYSTEM_TEMPLATE');
    expect(component.page()).toBe(0);
    expect(api.listRoles).toHaveBeenLastCalledWith(
      expect.objectContaining({ source: 'SYSTEM_TEMPLATE', page: 0 }),
    );
    component.onScopeFilter('STORE');
    expect(api.listRoles).toHaveBeenLastCalledWith(
      expect.objectContaining({ roleScope: 'STORE' }),
    );
    component.onStatusFilter('INACTIVE');
    expect(api.listRoles).toHaveBeenLastCalledWith(
      expect.objectContaining({ status: 'INACTIVE' }),
    );
    component.search('  thu ngân  ');
    expect(api.listRoles).toHaveBeenLastCalledWith(
      expect.objectContaining({ keyword: 'thu ngân', page: 0 }),
    );
  });

  it('p-table lazy guard size<=0 và bỏ qua lần bắn đầu trùng trang/cỡ trang', () => {
    const calls = api.listRoles.mock.calls.length;
    component.onLazyLoad({ first: 0, rows: 0 } as any);
    component.onLazyLoad({ first: 0, rows: 20 } as any);
    expect(api.listRoles.mock.calls.length).toBe(calls);
    component.onLazyLoad({ first: 20, rows: 20 } as any);
    expect(component.page()).toBe(1);
    expect(api.listRoles).toHaveBeenLastCalledWith(expect.objectContaining({ page: 1 }));
  });

  it('sao chép: quyền PROTECTED/capability bỏ chọn sẵn, vô hiệu hóa kèm lý do, banner bản sao giữ sau load', () => {
    const protectedPerm = permission({
      permissionId: 'perm-protected',
      code: 'MEMBER_ROLE_MANAGE',
      resource: 'MEMBER_ROLE',
      action: 'MANAGE',
      permissionScope: 'BUSINESS',
      grantable: false,
      grantClassification: 'PROTECTED',
      disabledReason: 'PERMISSION_PROTECTED_OWNER_ONLY',
    });
    const capabilityPerm = permission({
      permissionId: 'perm-capability',
      code: 'ACCOUNTING_REPORT',
      resource: 'ACCOUNTING',
      action: 'REPORT',
      grantable: false,
      requiredCapability: 'ACCOUNTING',
      disabledReason: 'CAPABILITY_NOT_SELECTED:ACCOUNTING',
    });
    const template = role({
      roleId: 'template-1',
      code: 'PRESET_CASHIER',
      name: 'Thu ngân mẫu',
      sourceKind: 'SYSTEM_TEMPLATE',
      editable: false,
      statusEditable: false,
      disabledReason: 'SYSTEM_TEMPLATE_COPY_ONLY',
      permissions: [permission({}), protectedPerm, capabilityPerm],
    });
    // Catalog non-Owner ẩn PROTECTED; form vẫn phải hiện quyền hiện hữu.
    api.allPermissionOptions.mockReturnValue(of([permission({}), capabilityPerm]));
    api.update.mockReturnValue(
      of(role({ roleId: 'copy-1', code: 'CUSTOM_ABC', name: 'Thu ngân mẫu (bản sao)', copiedToNewRole: true })),
    );

    component.openCopy(template);
    expect(component.selectedIds()).toEqual(['perm-1']);
    expect(component.catalog().map((p) => p.permissionId)).toContain('perm-protected');
    expect(component.permissionReason(protectedPerm)).toContain('chủ sở hữu');
    expect(component.permissionReason(capabilityPerm)).toContain('Kế toán');
    expect(component.canSave()).toBe(true);

    component.save();
    expect(api.update).toHaveBeenCalledWith(
      'template-1',
      expect.objectContaining({ version: 3 }),
    );
    expect(component.editorOpen()).toBe(false);
    expect(component.notice()).toContain('chưa được chuyển sang bản sao');
    // load() sau lưu không được xóa banner.
    expect(api.listRoles).toHaveBeenCalled();
    expect(component.notice()).toContain('CUSTOM_ABC');
  });

  it('sửa metadata giữ nguyên tập quyền bảo toàn vẫn lưu được; đổi tập quyền cảnh báo tạo bản sao', () => {
    const protectedPerm = permission({
      permissionId: 'perm-protected',
      code: 'MEMBER_ROLE_MANAGE',
      resource: 'MEMBER_ROLE',
      action: 'MANAGE',
      permissionScope: 'BUSINESS',
      grantable: false,
      grantClassification: 'PROTECTED',
      disabledReason: 'PERMISSION_PROTECTED_OWNER_ONLY',
    });
    api.allPermissionOptions.mockReturnValue(of([permission({}), protectedPerm]));
    component.openEdit(role({ permissions: [protectedPerm] }));
    expect(component.permissionSetChanged()).toBe(false);
    expect(component.canSave()).toBe(true);
    component.togglePermission(permission({}), true);
    expect(component.permissionSetChanged()).toBe(true);
  });

  it('nạp permission thiếu/lỗi khóa lưu và thử nạp lại được', () => {
    api.allPermissionOptions
      .mockReturnValueOnce(throwError(() => new Error(INCOMPLETE_PAGE_LOAD)))
      .mockReturnValue(of([permission({})]));
    component.openCreate();
    component.code.set('THU_NGAN_SANG');
    component.name.set('Thu ngân sáng');
    component.description.set('Ca sáng');
    component.selectedIds.set(['perm-1']);
    expect(component.optionsLoaded()).toBe(false);
    expect(component.optionsError()).toBeTruthy();
    expect(component.canSave()).toBe(false);
    component.retryPermissionOptions();
    expect(component.optionsLoaded()).toBe(true);
    expect(component.canSave()).toBe(true);
  });

  it('ngừng dùng role còn người giữ bắt chọn thay thế; trim mã thay thế, rỗng thành undefined', () => {
    component.askStatus(role({ holderCount: 2 }));
    expect(component.replacementLoaded()).toBe(true);
    expect(component.canConfirmStatus()).toBe(false);
    component.replacementRoleId.set('  role-2  ');
    expect(component.canConfirmStatus()).toBe(true);
    component.confirmStatus();
    expect(api.changeStatus).toHaveBeenCalledWith('role-1', 3, 'INACTIVE', 'role-2');
    expect(component.notice()).toContain('Đã ngừng dùng');

    component.askStatus(role({ roleId: 'role-9', holderCount: 0 }));
    expect(component.canConfirmStatus()).toBe(true);
    component.confirmStatus();
    expect(api.changeStatus).toHaveBeenLastCalledWith('role-9', 3, 'INACTIVE', undefined);
  });

  it('nạp role thay thế lỗi khóa xác nhận khi còn người giữ và thử lại được', () => {
    api.replacementCandidates
      .mockReturnValueOnce(throwError(() => new Error(INCOMPLETE_PAGE_LOAD)))
      .mockReturnValue(of([role({ roleId: 'role-2' })]));
    component.askStatus(role({ holderCount: 1 }));
    component.replacementRoleId.set('role-2');
    expect(component.replacementLoaded()).toBe(false);
    expect(component.canConfirmStatus()).toBe(false);
    component.retryReplacementOptions();
    expect(component.replacementLoaded()).toBe(true);
    expect(component.canConfirmStatus()).toBe(true);
  });

  it('lịch sử chỉ mở khi có ROLE_AUDIT_READ', () => {
    codes.set(new Set(['MEMBER_ROLE_READ']));
    component.openHistory(role({}));
    expect(component.historyOpen()).toBe(false);
    codes.set(new Set(['MEMBER_ROLE_READ', 'ROLE_AUDIT_READ']));
    component.openHistory(role({}));
    expect(component.historyOpen()).toBe(true);
    expect(api.history).toHaveBeenCalledWith('role-1', 0, 20);
  });

  it('đổi workspace đóng modal, hủy nạp đa trang cũ, reset bộ lọc và không kẹt saving', () => {
    const pendingOptions = new Subject<SystemPermission[]>();
    api.allPermissionOptions.mockReturnValue(pendingOptions.asObservable());
    component.openCreate();
    component.confirmOpen.set(true);
    component.historyOpen.set(true);
    component.saving.set(true);
    component.keyword.set('cũ');
    component.page.set(3);
    expect(component.editorOpen()).toBe(true);

    currentStoreId.set('store-2');
    workingContext.set({
      ...workingContext(),
      storeId: 'store-2',
      breadcrumb: [{ type: 'STORE', id: 'store-2', name: 'Chi nhánh 2' }],
    });
    TestBed.flushEffects();
    fixture.detectChanges();

    expect(component.editorOpen()).toBe(false);
    expect(component.confirmOpen()).toBe(false);
    expect(component.historyOpen()).toBe(false);
    expect(component.saving()).toBe(false);
    expect(component.keyword()).toBe('');
    expect(component.page()).toBe(0);
    expect(component.tab()).toBe('ORGANIZATION');
    // Response đa trang của context cũ về muộn không ghi đè state mới.
    pendingOptions.next([permission({ permissionId: 'perm-old' })]);
    expect(component.catalog()).toEqual([]);
    expect(component.optionsLoaded()).toBe(false);
  });

  it('chỉ có READ thì không hiện thao tác ghi và không mở được form tạo', () => {
    codes.set(new Set(['MEMBER_ROLE_READ']));
    fixture.detectChanges();
    expect(component.canRead()).toBe(true);
    expect(component.canManage()).toBe(false);
    component.openCreate();
    expect(component.editorOpen()).toBe(false);
    component.openCopy(role({}));
    expect(component.editorOpen()).toBe(false);
  });

  // ---- Commit 5: ma trận context/quyền chuyển đổi/lỗi 409 ----

  it('context GROUP tạo được role GROUP/MERCHANT/STORE, MERCHANT chỉ MERCHANT/STORE', () => {
    contextType.set('GROUP');
    groupId.set('group-1');
    merchantId.set(null);
    currentStoreId.set(null);
    workingContext.set({
      contextType: 'GROUP',
      groupId: 'group-1',
      merchantId: null,
      storeId: null,
      breadcrumb: [{ type: 'GROUP', id: 'group-1', name: 'Hệ thống kinh doanh' }],
      allowedContextTypes: ['GROUP', 'MERCHANT', 'STORE'],
      roleCodes: [],
      permissions: [],
    });
    TestBed.flushEffects();
    fixture.detectChanges();
    expect(component.workspace()).toEqual({ type: 'GROUP', id: 'group-1' });
    expect(component.allowedScopes()).toEqual(['GROUP', 'MERCHANT', 'STORE']);
    component.openCreate();
    expect(component.formScope()).toBe('GROUP');
    component.changeFormScope('STORE');
    expect(component.formScope()).toBe('STORE');
    expect(api.allPermissionOptions).toHaveBeenLastCalledWith('STORE');
    component.closeEditor();

    contextType.set('MERCHANT');
    merchantId.set('merchant-1');
    workingContext.set({
      ...workingContext(),
      contextType: 'MERCHANT',
      merchantId: 'merchant-1',
      breadcrumb: [{ type: 'MERCHANT', id: 'merchant-1', name: 'Cửa hàng An' }],
    });
    TestBed.flushEffects();
    fixture.detectChanges();
    expect(component.workspace()).toEqual({ type: 'MERCHANT', id: 'merchant-1' });
    expect(component.allowedScopes()).toEqual(['MERCHANT', 'STORE']);
  });

  it('quyền cũ ROLE_DIRECTORY/ROLE_MANAGEMENT vẫn đọc/ghi trong chuyển đổi', () => {
    codes.set(new Set(['ROLE_DIRECTORY', 'ROLE_MANAGEMENT']));
    fixture.detectChanges();
    expect(component.canRead()).toBe(true);
    expect(component.canManage()).toBe(true);
    component.openCreate();
    expect(component.editorOpen()).toBe(true);
    component.closeEditor();

    // MEMBER_ROLE_MANAGE tự gồm READ như Backend EffectivePermissions.
    codes.set(new Set(['MEMBER_ROLE_MANAGE']));
    fixture.detectChanges();
    expect(component.canRead()).toBe(true);
    expect(component.canManage()).toBe(true);

    codes.set(new Set());
    fixture.detectChanges();
    expect(component.canRead()).toBe(false);
    expect(component.canManage()).toBe(false);
  });

  it('role dùng chung ngoài stewardship chỉ xem/sao chép theo cờ Backend', () => {
    const shared = role({
      editable: false,
      statusEditable: false,
      copyable: true,
      disabledReason: 'ROLE_STEWARDSHIP_DENIED',
    });
    component.openEdit(shared);
    expect(component.editorOpen()).toBe(false);
    component.askStatus(shared);
    expect(component.confirmOpen()).toBe(false);
    expect(component.roleDisabledReasonLabel(shared.disabledReason)).toContain('cấp sở hữu');
    component.openCopy(shared);
    expect(component.editorOpen()).toBe(true);
    expect(component.editorMode()).toBe('copy');
  });

  it('kích hoạt lại role INACTIVE không đòi role thay thế', () => {
    api.changeStatus.mockReturnValue(of(role({ status: 'ACTIVE' })));
    component.askStatus(role({ status: 'INACTIVE', holderCount: 0 }));
    expect(component.nextStatus()).toBe('ACTIVE');
    expect(component.canConfirmStatus()).toBe(true);
    component.confirmStatus();
    expect(api.changeStatus).toHaveBeenCalledWith('role-1', 3, 'ACTIVE', undefined);
    expect(component.notice()).toContain('Đã kích hoạt lại');
    expect(component.saving()).toBe(false);
  });

  it('tạo trùng mã 409 hiện lỗi tiếng Việt, giữ form và nhả saving', () => {
    api.create.mockReturnValue(
      throwError(() => ({ error: { code: 'ROLE_CODE_ALREADY_EXISTS' } })),
    );
    component.openCreate();
    component.code.set('THU_NGAN');
    component.name.set('Thu ngân');
    component.description.set('Bán hàng');
    component.selectedIds.set(['perm-1']);
    component.save();
    expect(component.editorError()).toContain('Mã vai trò đã tồn tại');
    expect(component.editorOpen()).toBe(true);
    expect(component.saving()).toBe(false);
  });

  it('sửa đồng thời 409 version conflict hiện lỗi tải lại, giữ form', () => {
    api.update.mockReturnValue(
      throwError(() => ({ error: { code: 'ROLE_VERSION_CONFLICT' } })),
    );
    component.openEdit(role({}));
    component.name.set('Tên bị ghi đè');
    component.save();
    expect(component.editorError()).toContain('người khác thay đổi');
    expect(component.editorOpen()).toBe(true);
    expect(component.saving()).toBe(false);
  });

  it('ngừng dùng còn dependency 409 hướng dẫn chuyển cấp sở hữu', () => {
    api.changeStatus.mockReturnValue(
      throwError(() => ({ error: { code: 'ROLE_RETIREMENT_DEPENDENCIES_EXIST' } })),
    );
    component.askStatus(role({ holderCount: 0 }));
    component.confirmStatus();
    expect(component.statusError()).toContain('cấp sở hữu');
    expect(component.confirmOpen()).toBe(true);
    expect(component.saving()).toBe(false);
  });
});

describe('collectAllPages + nhãn lý do + replacement trim ở API', () => {
  it('nạp đa trang khử trùng theo id và dừng khi đủ tổng', () => {
    const pages = [
      { rows: [{ id: 'a' }, { id: 'b' }], total: 3 },
      { rows: [{ id: 'b' }, { id: 'c' }], total: 3 },
    ];
    let result: { id: string }[] = [];
    collectAllPages((page) => of(pages[page]), (item) => item.id).subscribe(
      (rows) => (result = rows),
    );
    expect(result.map((row) => row.id)).toEqual(['a', 'b', 'c']);
  });

  it('trang rỗng bất thường khi chưa đủ tổng là nạp thiếu, không lặp vô hạn', () => {
    const pages = [
      { rows: [{ id: 'a' }], total: 3 },
      { rows: [] as { id: string }[], total: 3 },
    ];
    let error: unknown = null;
    collectAllPages((page) => of(pages[page]), (item) => item.id).subscribe({
      error: (e) => (error = e),
    });
    expect((error as Error).message).toBe(INCOMPLETE_PAGE_LOAD);
  });

  it('nhãn tiếng Việt cho lý do vô hiệu hóa role/permission', () => {
    expect(roleDisabledReasonLabel('ROLE_STEWARDSHIP_DENIED')).toContain('cấp sở hữu');
    expect(roleDisabledReasonLabel('SYSTEM_TEMPLATE_COPY_ONLY')).toContain('sao chép');
    expect(permissionDisabledReasonLabel('PERMISSION_PROTECTED_OWNER_ONLY')).toContain(
      'chủ sở hữu',
    );
    expect(permissionDisabledReasonLabel('CAPABILITY_NOT_SELECTED:ACCOUNTING')).toContain(
      'Kế toán',
    );
    expect(permissionDisabledReasonLabel(null)).toBeNull();
  });

  it('changeStatus trim replacementRoleId và bỏ tham số khi rỗng', () => {
    const patch = vi.fn((url: string) => of({ url }));
    TestBed.configureTestingModule({
      providers: [
        RoleManagementApi,
        { provide: ApiService, useValue: { patch, get: vi.fn(), post: vi.fn(), put: vi.fn() } },
      ],
    });
    const api = TestBed.inject(RoleManagementApi);
    api.changeStatus('role-1', 3, 'INACTIVE', '   ').subscribe();
    expect(patch.mock.calls[0][0]).not.toContain('replacementRoleId');
    api.changeStatus('role-1', 3, 'INACTIVE', '  role-2  ').subscribe();
    expect(patch.mock.calls[1][0]).toContain('replacementRoleId=role-2');
    const observable: Observable<unknown> = api.changeStatus('role-1', 3, 'ACTIVE');
    observable.subscribe();
    expect(patch.mock.calls[2][0]).toContain('status=ACTIVE');
  });
});
