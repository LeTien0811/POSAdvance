import { provideRouter } from '@angular/router';
import { AuthorizationFacade } from '../../../../../../core/authorization/authorization.facade';
import { presentationAuthorization } from '../../../../../../core/authorization/authorization.test-fixture';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { of } from 'rxjs';
import { StaffDirectoryPage } from './staff-directory.page';
import { StaffManagementService } from '../../../../../../core/services/merchants/staff-management.service';
import { DEMO_MERCHANT_MEMBERS } from '../../mocks/staff.fixtures';
import { provideHttpClient } from '@angular/common/http';
import { provideIcons } from '@ng-icons/core';
import { heroPlusCircleMini } from '@ng-icons/heroicons/mini';

describe('StaffDirectoryPage', () => {
  let component: StaffDirectoryPage;
  let fixture: ComponentFixture<StaffDirectoryPage>;
  let mockStaffService: Partial<StaffManagementService>;

  beforeEach(async () => {
    mockStaffService = {
      getMerchantMemberships: vi.fn().mockReturnValue(
        of({
          items: DEMO_MERCHANT_MEMBERS.slice(0, 5),
          totalElements: DEMO_MERCHANT_MEMBERS.length,
          page: 0,
          size: 5,
          totalPages: 3,
        }),
      ),
      getStoreStaffGroups: vi.fn().mockReturnValue(of([])),
      getStaffingRequests: vi.fn().mockReturnValue(of([])),
    };

    await TestBed.configureTestingModule({
      imports: [StaffDirectoryPage],
      providers: [provideRouter([]),
        { provide: AuthorizationFacade, useValue: presentationAuthorization },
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
    expect(mockStaffService.getMerchantMemberships).toHaveBeenCalled();
    expect(component.members().length).toBe(5);
    expect(component.totalRecords()).toBe(DEMO_MERCHANT_MEMBERS.length);
  });

  it('xử lý tìm kiếm từ khóa onSearch và reset về trang đầu', () => {
    component.onSearch('Trần Thị Mai');
    expect(component.searchKeyword()).toBe('Trần Thị Mai');
    expect(component.page()).toBe(0);
    expect(mockStaffService.getMerchantMemberships).toHaveBeenCalledWith(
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
      sortField: 'joinedAt',
      sortOrder: -1,
    });

    expect(component.page()).toBe(1);
    expect(component.pageSize()).toBe(10);
    expect(component.sortField()).toBe('joinedAt');
    expect(component.sortOrder()).toBe('desc');
    expect(mockStaffService.getMerchantMemberships).toHaveBeenCalledWith(
      expect.objectContaining({
        page: 1,
        size: 10,
        sort: 'joinedAt,desc',
      }),
    );
  });

  it('lọc theo loại hình vai trò onMembershipTypeChange', () => {
    component.onMembershipTypeChange('STORE_MANAGER');
    expect(component.selectedMembershipType()).toBe('STORE_MANAGER');
    expect(component.page()).toBe(0);
    expect(mockStaffService.getMerchantMemberships).toHaveBeenCalledWith(
      expect.objectContaining({
        membershipType: 'STORE_MANAGER',
        page: 0,
      }),
    );
  });

  it('lọc theo trạng thái onStatusChange', () => {
    component.onStatusChange('ACTIVE');
    expect(component.selectedStatus()).toBe('ACTIVE');
    expect(component.page()).toBe(0);
    expect(mockStaffService.getMerchantMemberships).toHaveBeenCalledWith(
      expect.objectContaining({
        status: 'ACTIVE',
        page: 0,
      }),
    );
  });

  it('mở và đóng modal chi tiết nhân sự', () => {
    const member = DEMO_MERCHANT_MEMBERS[0];
    component.openMemberDetail(member);
    expect(component.showDetailModal()).toBe(true);
    expect(component.selectedMember()).toBe(member);

    component.closeMemberDetail();
    expect(component.showDetailModal()).toBe(false);
    expect(component.selectedMember()).toBeNull();
  });
});

