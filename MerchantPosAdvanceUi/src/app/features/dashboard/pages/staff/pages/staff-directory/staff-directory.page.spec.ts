import { provideRouter } from '@angular/router';
import { AuthorizationFacade } from '../../../../../../core/authorization/authorization.facade';
import { presentationAuthorization } from '../../../../../../core/authorization/authorization.test-fixture';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { of, Subject } from 'rxjs';
import { signal } from '@angular/core';
import { StaffDirectoryPage } from './staff-directory.page';
import { StaffManagementService } from '../../../../../../core/services/merchants/staff-management.service';
const member = {
  work: { workingId: 'work-1', memberId: 'member-1', workingSpaceId: 'merchant-1',
    scope: 'MERCHANT' as const, memberType: 'STAFF', roleId: 'role-1', workingStart: '2026-01-01',
    status: 'WORKING' },
  memberStatus: 'ACTIVE',
  displayName: 'Nguyễn Văn An',
};
const directory = { items: [member], totalElements: 1, page: 0, size: 10, totalPages: 1 };
import { provideHttpClient } from '@angular/common/http';
import { provideIcons } from '@ng-icons/core';
import { heroPlusCircleMini } from '@ng-icons/heroicons/mini';

describe('StaffDirectoryPage', () => {
  let component: StaffDirectoryPage;
  let fixture: ComponentFixture<StaffDirectoryPage>;
  let mockStaffService: Partial<StaffManagementService>;

  const merchantId = signal<string | null>('merchant-1');
  const groupId = signal<string | null>('group-1');
  const currentStoreId = signal<string | null>(null);
  const contextType = signal<'GROUP' | 'MERCHANT' | 'STORE'>('MERCHANT');
  const membershipId = signal('actor');
  const membershipScope = signal('GROUP');

  beforeEach(async () => {
    contextType.set('MERCHANT');
    membershipId.set('actor');
    merchantId.set('merchant-1');
    groupId.set('group-1');
    currentStoreId.set(null);
    membershipScope.set('GROUP');
    mockStaffService = {
      getDirectory: vi.fn().mockReturnValue(of(directory)),
      getStoreStaffGroups: vi.fn().mockReturnValue(of([])),
      getStaffingRequests: vi.fn().mockReturnValue(of([])),
    };

    await TestBed.configureTestingModule({
      imports: [StaffDirectoryPage],
      providers: [provideRouter([]),
        { provide: AuthorizationFacade, useValue: { ...presentationAuthorization, membershipId, membershipScope,
          context: { contextType, merchantId, groupId, currentStoreId, stores: signal([]) } } },
        provideHttpClient(),
        provideIcons({ heroPlusCircleMini }),
        { provide: StaffManagementService, useValue: mockStaffService },
      ],
    }).compileComponents();

    fixture = TestBed.createComponent(StaffDirectoryPage);
    component = fixture.componentInstance;
    fixture.detectChanges();
  });

  it('khởi tạo component thành công và tải danh sách nhân viên', () => {
    expect(component).toBeTruthy();
    expect(mockStaffService.getDirectory).toHaveBeenCalled();
    expect(component.members().length).toBe(1);
    expect(component.totalRecords()).toBe(1);
  });

  it('xử lý tìm kiếm từ khóa onSearch và reset về trang đầu', () => {
    component.onSearch('Trần Thị Mai');
    expect(component.searchKeyword()).toBe('Trần Thị Mai');
    expect(component.page()).toBe(0);
    expect(mockStaffService.getDirectory).toHaveBeenCalledWith(
      expect.objectContaining({
        keyword: 'Trần Thị Mai',
        page: 0,
      }),
    );
  });

  it('xử lý sự kiện Lazy Load khi phân trang onLazyLoad', () => {
    component.onLazyLoad({
      first: 10,
      rows: 10,
    });

    expect(component.page()).toBe(1);
    expect(component.pageSize()).toBe(10);
    expect(mockStaffService.getDirectory).toHaveBeenCalledWith(
      expect.objectContaining({
        page: 1,
        size: 10,
      }),
    );
  });

  it('tra cứu Store trên server trước khi phân trang', () => {
    component.onStoreChange('store-1');
    expect(mockStaffService.getDirectory).toHaveBeenLastCalledWith(
      expect.objectContaining({ scope: 'STORE', spaceId: 'store-1', page: 0 }),
    );
  });

  it('hủy request cũ và xóa dữ liệu khi đổi Merchant', () => {
    const stale = new Subject<typeof directory>();
    const next = new Subject<typeof directory>();
    vi.mocked(mockStaffService.getDirectory!).mockReturnValueOnce(stale).mockReturnValueOnce(next);
    component.loadMemberships();
    merchantId.set('merchant-2');
    fixture.detectChanges();
    expect(component.members()).toEqual([]);
    stale.next(directory);
    expect(component.members()).toEqual([]);
    expect(mockStaffService.getDirectory).toHaveBeenLastCalledWith(
      expect.objectContaining({ scope: 'ALL', contextType: 'MERCHANT', spaceId: 'merchant-2' }),
    );
  });

  it('ở GROUP merchantId null vẫn tải danh bạ theo cây con của Group', () => {
    vi.mocked(mockStaffService.getDirectory!).mockClear();
    membershipId.set('');
    contextType.set('GROUP');
    merchantId.set(null);
    fixture.detectChanges();
    expect(mockStaffService.getDirectory).toHaveBeenCalledWith(
      expect.objectContaining({ scope: 'ALL', contextType: 'GROUP', spaceId: 'group-1', page: 0 }),
    );
    expect(component.totalRecords()).toBe(1);
  });

  it('mở và đóng modal chi tiết nhân sự', () => {
    component.openMemberDetail(member);
    expect(component.showDetailModal()).toBe(true);
    expect(component.selectedMember()).toBe(member);

    component.closeMemberDetail();
    expect(component.showDetailModal()).toBe(false);
    expect(component.selectedMember()).toBeNull();
  });
});

