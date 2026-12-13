import { RouterModule } from '@angular/router';
import { StaffAccessDialogComponent } from '../../components/staff-access-dialog/staff-access-dialog.component';
import { STAFF_INVITE_POLICY } from '../../../../../../core/authorization/permissions';
import { AuthorizationFacade } from '../../../../../../core/authorization/authorization.facade';
import { PERMISSIONS, ACTION_POLICIES } from '../../../../../../core/authorization/permissions';
import { HasPermissionDirective } from '../../../../../../core/authorization/has-permission.directive';
import {
  ChangeDetectionStrategy,
  Component,
  OnInit,
  OnDestroy,
  computed,
  inject,
  signal,
} from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule, ReactiveFormsModule, FormBuilder, FormGroup, Validators } from '@angular/forms';
import { Subscription } from 'rxjs';
import { TableModule, TableLazyLoadEvent } from 'primeng/table';
import { ButtonModule } from 'primeng/button';
import { TagModule } from 'primeng/tag';
import { SkeletonModule } from 'primeng/skeleton';
import { DialogModule } from 'primeng/dialog';
import { TooltipModule } from 'primeng/tooltip';
import { NgIcon } from '@ng-icons/core';
import { SearchBarComponent } from '../../../../../../shared/components/search-bar/search-bar.component';
import {
  StaffManagementService,
  MerchantMemberResponse,
  MemberStoreResponse,
  StoreStaffGroup,
  StaffingRequest,
  DisciplinaryAction,
  PromotionRequest,
  BusinessRole,
} from '../../../../../../core/services/merchants/staff-management.service';

@Component({
  selector: 'app-staff-directory-page',
  standalone: true,
  imports: [StaffAccessDialogComponent, RouterModule, HasPermissionDirective,
    CommonModule,
    FormsModule,
    ReactiveFormsModule,
    TableModule,
    ButtonModule,
    TagModule,
    SkeletonModule,
    DialogModule,
    TooltipModule,
    NgIcon,
    SearchBarComponent,
  ],
  templateUrl: './staff-directory.page.html',
  styleUrls: ['./staff-directory.page.scss'],
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class StaffDirectoryPage implements OnInit, OnDestroy {
  readonly authorization = inject(AuthorizationFacade);

  get permissions() { return PERMISSIONS; }

  get actions() { return ACTION_POLICIES; }

  get invitePolicy() { return STAFF_INVITE_POLICY; }

  readonly accessTarget = signal<MerchantMemberResponse | null>(null);

  private readonly staffService = inject(StaffManagementService);

  private readonly fb = inject(FormBuilder);

  private loadSubscription?: Subscription;

  readonly activeTab = signal<'DIRECTORY' | 'REQUESTS' | 'DISCIPLINE_PROMOTION'>('DIRECTORY');
  readonly isLoading = signal<boolean>(false);
  readonly errorMessage = signal<string | null>(null);

  // Search & Filter State
  readonly searchKeyword = signal<string>('');
  readonly selectedMembershipType = signal<string>('ALL');
  readonly selectedStatus = signal<string>('ALL');
  readonly selectedStoreFilter = signal<string>('ALL');

  // Server-side Pagination & Sort State (theo Backend Spring Pageable)
  readonly members = signal<MerchantMemberResponse[]>([]);
  readonly totalRecords = signal<number>(0);
  readonly page = signal<number>(0);
  readonly pageSize = signal<number>(10);
  readonly sortField = signal<string>('joinedAt');
  readonly sortOrder = signal<'asc' | 'desc'>('asc');

  // Sub-tabs & Supporting Data Signals
  readonly staffGroups = signal<StoreStaffGroup[]>([]);
  readonly staffingRequests = signal<StaffingRequest[]>([]);
  readonly disciplinaryActions = signal<DisciplinaryAction[]>([]);
  readonly promotionRequests = signal<PromotionRequest[]>([]);

  // Member Detail Modal
  readonly selectedMember = signal<MerchantMemberResponse | null>(null);
  readonly showDetailModal = signal<boolean>(false);

  // Modal: Tạo Yêu cầu Nhân sự mới
  readonly showRequestModal = signal<boolean>(false);
  readonly isSubmitting = signal<boolean>(false);
  requestForm!: FormGroup;

  // KPIs
  readonly totalStaffCount = computed(() => this.totalRecords());

  readonly activeStaffCount = computed(
    () => this.members().filter((m) => m.status === 'ACTIVE').length,
  );

  readonly pendingRequestsCount = computed(
    () => this.staffingRequests().filter((r) => r.status === 'PENDING').length,
  );

  // Dynamic Store List derived from current members / fixtures for filtering
  readonly availableStores = computed(() => {
    const storesMap = new Map<string, string>();
    for (const member of this.members()) {
      if (member.stores && member.stores.length > 0) {
        for (const store of member.stores) {
          storesMap.set(store.storeId, store.storeName);
        }
      }
    }
    return Array.from(storesMap.entries()).map(([id, name]) => ({ id, name }));
  });

  // Filtered Requests for Tab 2 p-table
  readonly filteredStaffingRequests = computed(() => {
    let list = this.staffingRequests();
    const q = this.searchKeyword().trim().toLowerCase();
    if (q) {
      list = list.filter(
        (r) =>
          r.requestId.toLowerCase().includes(q) ||
          r.storeName.toLowerCase().includes(q) ||
          r.requestedBy.toLowerCase().includes(q) ||
          r.reason.toLowerCase().includes(q),
      );
    }
    return list;
  });

  ngOnInit(): void {
    this.initForm();
    // Ghi chú: Dữ liệu bảng sẽ được nạp tự động qua sự kiện onLazyLoad của p-table khi component mount
  }

  ngOnDestroy(): void {
    this.loadSubscription?.unsubscribe();
  }

  /**
   * Tải danh sách thành viên từ Backend theo tiêu chuẩn phân trang Spring Boot:
   * GET /api/v1/memberships?keyword=...&membershipType=...&status=...&page=...&size=...&sort=...
   */
  loadMemberships(): void {
    this.isLoading.set(true);
    this.errorMessage.set(null);

    const sortParam = `${this.sortField()},${this.sortOrder()}`;
    const params = {
      keyword: this.searchKeyword() || undefined,
      membershipType: this.selectedMembershipType() !== 'ALL' ? this.selectedMembershipType() : undefined,
      status: this.selectedStatus() !== 'ALL' ? this.selectedStatus() : undefined,
      page: this.page(),
      size: this.pageSize(),
      sort: sortParam,
    };

    this.loadSubscription?.unsubscribe();

    this.loadSubscription = this.staffService.getMerchantMemberships(params).subscribe({
      next: (result) => {
        let items = result?.items ?? [];
        if (this.selectedStoreFilter() !== 'ALL') items = items.filter(m => m.stores?.some(s => s.storeId === this.selectedStoreFilter()));
        this.members.set(items);
        this.totalRecords.set(result?.totalElements ?? 0);
        this.isLoading.set(false);
      },
      error: () => {
        this.members.set([]); this.totalRecords.set(0);
        this.errorMessage.set('Không thể tải danh sách nhân viên. Vui lòng thử lại.');
        this.isLoading.set(false);
      },
    });
  }

  /**
   * Xử lý sự kiện Lazy Load của PrimeNG p-table khi đổi trang hoặc chuyển số lượng bản ghi
   */
  onLazyLoad(event: TableLazyLoadEvent): void {
    const rows = event.rows && event.rows > 0 ? event.rows : 10;
    const first = event.first !== undefined && event.first !== null ? event.first : 0;
    const newPage = Math.floor(first / rows);

    this.page.set(newPage);
    this.pageSize.set(rows);

    if (event.sortField) {
      const field = typeof event.sortField === 'string' ? event.sortField : 'joinedAt';
      this.sortField.set(field);
      this.sortOrder.set(event.sortOrder === -1 ? 'desc' : 'asc');
    }

    this.loadMemberships();
  }

  /**
   * Xử lý tìm kiếm theo từ khóa (họ tên, email, SĐT, cơ sở)
   */
  onSearch(query: string): void {
    this.searchKeyword.set(query.trim());
    this.page.set(0);
    this.loadMemberships();
  }

  /**
   * Thay đổi bộ lọc loại hình thành viên / vai trò
   */
  onMembershipTypeChange(type: string): void {
    this.selectedMembershipType.set(type);
    this.page.set(0);
    this.loadMemberships();
  }

  /**
   * Thay đổi bộ lọc trạng thái hoạt động
   */
  onStatusChange(status: string): void {
    this.selectedStatus.set(status);
    this.page.set(0);
    this.loadMemberships();
  }

  /**
   * Thay đổi bộ lọc cơ sở / chi nhánh
   */
  onStoreChange(storeId: string): void {
    this.selectedStoreFilter.set(storeId);
    this.page.set(0);
    this.loadMemberships();
  }

  /**
   * Xem chi tiết nhân viên và các cửa hàng phân công
   */
  openMemberDetail(member: MerchantMemberResponse): void {
    this.selectedMember.set(member);
    this.showDetailModal.set(true);
  }

  closeMemberDetail(): void {
    this.showDetailModal.set(false);
    this.selectedMember.set(null);
  }

  /**
   * Helper lấy họ tên đầy đủ theo văn hóa tiếng Việt (Họ + Tên)
   */
  getMemberFullName(member: MerchantMemberResponse): string {
    const parts = [member.lastName, member.firstName].filter(Boolean);
    return parts.length > 0 ? parts.join(' ') : member.email || 'Nhân sự';
  }

  /**
   * Helper lấy chữ cái đầu đại diện avatar
   */
  getMemberInitial(member: MerchantMemberResponse): string {
    const name = member.firstName || member.lastName || member.email || 'U';
    return name.trim().charAt(0).toUpperCase();
  }

  /**
   * Helper định dạng nhãn chức vụ / vai trò
   */
  getRoleBadgeLabel(role: string): string {
    switch (role) {
      case 'STORE_MANAGER':
        return 'Quản lý cửa hàng';
      case 'CASHIER':
        return 'Thu ngân';
      case 'INVENTORY_STAFF':
        return 'Nhân viên kho';
      case 'ACCOUNTANT':
        return 'Kế toán viên';
      case 'STAFF':
        return 'Nhân viên';
      case 'OWNER':
        return 'Chủ Merchant';
      default:
        return role || 'Chưa phân quyền';
    }
  }

  /**
   * Helper gán class hiển thị cho trạng thái thành viên
   */
  getStatusBadgeClass(status: string): string {
    switch (status) {
      case 'ACTIVE':
        return 'bg-emerald-50 text-emerald-700 border-emerald-100';
      case 'SUSPENDED':
        return 'bg-amber-50 text-amber-700 border-amber-100';
      case 'TERMINATED':
        return 'bg-rose-50 text-rose-700 border-rose-100';
      default:
        return 'bg-greyScale-100 text-greyScale-700 border-greyScale-200';
    }
  }

  /**
   * Helper lấy nhãn tiếng Việt cho trạng thái thành viên
   */
  getStatusLabel(status: string): string {
    switch (status) {
      case 'ACTIVE':
        return 'Đang làm việc';
      case 'SUSPENDED':
        return 'Tạm nghỉ';
      case 'TERMINATED':
        return 'Đã nghỉ việc';
      default:
        return status || 'Không rõ';
    }
  }

  private initForm(): void {
    this.requestForm = this.fb.group({
      storeName: ['Chi nhánh Thủ Đức', Validators.required],
      requestType: ['NEW_HIRE', Validators.required],
      requestedRole: ['CASHIER', Validators.required],
      quantity: [1, [Validators.required, Validators.min(1), Validators.max(10)]],
      reason: ['', [Validators.required, Validators.minLength(10)]],
    });
  }

  openRequestModal(): void {
    if (!this.authorization.canAccess(this.actions.UNIMPLEMENTED)) return;
    this.requestForm.reset({
      storeName: 'Chi nhánh Thủ Đức',
      requestType: 'NEW_HIRE',
      requestedRole: 'CASHIER',
      quantity: 1,
      reason: '',
    });
    this.showRequestModal.set(true);
  }

  closeRequestModal(): void {
    this.showRequestModal.set(false);
  }

  submitStaffingRequest(): void {
    if (!this.authorization.canAccess(this.actions.UNIMPLEMENTED)) return;
    if (this.requestForm.invalid) {
      this.requestForm.markAllAsTouched();
      return;
    }

    this.isSubmitting.set(true);
    const formVal = this.requestForm.value;

    const newReq: StaffingRequest = {
      requestId: `REQ-2026-${String(Date.now()).slice(-3)}`,
      storeId: 'store-02',
      storeName: formVal.storeName,
      requestedBy: 'Quản lý cơ sở',
      requestedRole: formVal.requestedRole as BusinessRole,
      quantity: formVal.quantity,
      reason: formVal.reason,
      requestType: formVal.requestType,
      status: 'PENDING',
      createdAt: new Date().toISOString().replace('T', ' ').slice(0, 16),
    };

    this.staffService.createStaffingRequest(newReq).subscribe({
      next: (created) => {
        this.staffingRequests.update((prev) => [created || newReq, ...prev]);
        this.isSubmitting.set(false);
        this.closeRequestModal();
      },
      error: () => {
        this.staffingRequests.update((prev) => [newReq, ...prev]);
        this.isSubmitting.set(false);
        this.closeRequestModal();
      },
    });
  }

  handleReviewRequest(requestId: string, action: 'APPROVED' | 'REJECTED'): void {
    if (!this.authorization.canAccess(this.actions.UNIMPLEMENTED)) return;
    this.staffService.reviewStaffingRequest(requestId, action).subscribe({
      next: () => {
        this.updateRequestStatusLocally(requestId, action);
      },
      error: () => {
        this.updateRequestStatusLocally(requestId, action);
      },
    });
  }

  private updateRequestStatusLocally(requestId: string, status: 'APPROVED' | 'REJECTED'): void {
    this.staffingRequests.update((list) =>
      list.map((r) =>
        r.requestId === requestId
          ? {
              ...r,
              status,
              reviewedBy: 'Chủ Merchant',
              reviewedAt: new Date().toISOString().replace('T', ' ').slice(0, 16),
            }
          : r,
      ),
    );
  }
}
