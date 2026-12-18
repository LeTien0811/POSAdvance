import { RouterModule } from '@angular/router';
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
  effect,
  untracked,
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
  StaffDirectoryEntry,
  StoreStaffGroup,
  StaffingRequest,
  DisciplinaryAction,
  PromotionRequest,
  BusinessRole,
} from '../../../../../../core/services/merchants/staff-management.service';

@Component({
  selector: 'app-staff-directory-page',
  standalone: true,
  imports: [RouterModule, HasPermissionDirective,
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

  private readonly staffService = inject(StaffManagementService);

  private readonly fb = inject(FormBuilder);

  private loadSubscription?: Subscription;

  readonly activeTab = signal<'DIRECTORY' | 'REQUESTS' | 'DISCIPLINE_PROMOTION'>('DIRECTORY');
  readonly isLoading = signal<boolean>(false);
  readonly errorMessage = signal<string | null>(null);

  // Search & Filter State
  readonly searchKeyword = signal<string>('');
  readonly selectedStoreFilter = signal<string>('ALL');
  // Bộ lọc phạm vi: ALL/GROUP/MERCHANT/STORE, backend ép scope actor.
  readonly levelFilter = signal<'ALL' | 'GROUP' | 'MERCHANT' | 'STORE'>('ALL');

  // Phân trang theo Spring Pageable.
  readonly members = signal<StaffDirectoryEntry[]>([]);
  readonly totalRecords = signal<number>(0);
  readonly page = signal<number>(0);
  readonly pageSize = signal<number>(10);

  // Sub-tabs & Supporting Data Signals
  readonly staffGroups = signal<StoreStaffGroup[]>([]);
  readonly staffingRequests = signal<StaffingRequest[]>([]);
  readonly disciplinaryActions = signal<DisciplinaryAction[]>([]);
  readonly promotionRequests = signal<PromotionRequest[]>([]);

  // Member Detail Modal
  readonly selectedMember = signal<StaffDirectoryEntry | null>(null);
  readonly showDetailModal = signal<boolean>(false);

  // Modal: Tạo Yêu cầu Nhân sự mới
  readonly showRequestModal = signal<boolean>(false);
  readonly isSubmitting = signal<boolean>(false);
  requestForm!: FormGroup;

  // KPIs
  readonly totalStaffCount = computed(() => this.totalRecords());

  readonly activeStaffCount = computed(
    () => this.members().filter((m) => m.work.status === 'WORKING').length,
  );

  readonly pendingRequestsCount = computed(
    () => this.staffingRequests().filter((r) => r.status === 'PENDING').length,
  );

  readonly availableStores = computed(() => this.authorization.context.stores());
  readonly storeScope = computed(() => this.authorization.membershipScope() === 'STORE');

  constructor() {
    effect(() => {
      const merchantId = this.authorization.context.merchantId();
      const groupId = this.authorization.context.groupId();
      const storeId = this.authorization.context.currentStoreId();
      const identity = this.authorization.membershipId();
      untracked(() => {
        this.loadSubscription?.unsubscribe();
        this.members.set([]);
        this.totalRecords.set(0);
        this.selectedStoreFilter.set('ALL');
        this.closeMemberDetail();
        this.page.set(0);
        // Ở GROUP merchantId null là đúng; backend ép scope theo header
        // X-Context GROUP và mở cây con Merchant/Store trực thuộc.
        if ((merchantId || groupId) && identity && (!this.storeScope() || storeId)) this.loadMemberships();
      });
    });
  }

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

  loadMemberships(): void {
    this.loadSubscription?.unsubscribe();
    const storeId = this.storeScope() ? this.authorization.context.currentStoreId()
      : this.selectedStoreFilter() === 'ALL' ? null : this.selectedStoreFilter();
    const spaceId = this.storeScope() ? storeId : storeId ?? this.authorization.context.merchantId() ?? this.authorization.context.groupId();
    if (!spaceId || !this.authorization.membershipId()) {
      this.isLoading.set(false);
      return;
    }
    this.isLoading.set(true);
    this.errorMessage.set(null);
    this.loadSubscription = this.staffService.getDirectory({
      scope: storeId ? 'STORE' : this.levelFilter(),
      spaceId,
      keyword: this.searchKeyword(),
      page: this.page(),
      size: this.pageSize(),
    }).subscribe({
      next: result => {
        this.members.set(result.items);
        this.totalRecords.set(result.totalElements);
        this.isLoading.set(false);
      },
      error: error => {
        this.members.set([]);
        this.totalRecords.set(0);
        this.errorMessage.set(error?.status === 403
          ? 'Bạn không có quyền xem danh bạ trong phạm vi này.'
          : 'Không thể tải danh bạ nhân sự. Vui lòng thử lại.');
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
   * Thay đổi bộ lọc cơ sở / chi nhánh
   */
  onLevelChange(level: 'ALL' | 'GROUP' | 'MERCHANT' | 'STORE'): void {
    this.levelFilter.set(level);
    this.page.set(0);
    this.loadMemberships();
  }

  onStoreChange(storeId: string): void {
    this.selectedStoreFilter.set(storeId);
    this.page.set(0);
    this.loadMemberships();
  }

  /**
   * Xem chi tiết nhân viên và các cửa hàng phân công
   */
  openMemberDetail(member: StaffDirectoryEntry): void {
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
  getMemberFullName(member: StaffDirectoryEntry): string {
    return member.displayName || 'Nhân sự';
  }

  storeName(storeId: string): string {
    return this.availableStores().find(store => store.storeId === storeId)?.storeName ?? storeId;
  }

  getMemberInitial(member: StaffDirectoryEntry): string {
    return this.getMemberFullName(member).charAt(0).toUpperCase();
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
