import { HttpErrorResponse } from '@angular/common/http';
import { Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { type Observable, Subject, catchError, map, of, switchMap, tap } from 'rxjs';
import { TableLazyLoadEvent, TableModule } from 'primeng/table';
import { DialogModule } from 'primeng/dialog';
import { MultiSelectModule } from 'primeng/multiselect';
import {
  BusinessRoleItem,
  CatalogueLevel,
  CataloguePage,
  PermissionItem,
  SystemRolesApi,
} from './system-roles.api';

/** Tab đang xem: Permission hoặc Business Role. */
type CatalogueTab = 'PERMISSION' | 'BUSINESS_ROLE';

/**
 * Logic view trang System Roles & Permissions: hai tab Permission và
 * Business Role riêng, mỗi tab lọc theo cấp System Admin / System
 * Customer, tìm kiếm phía Backend. Modal thêm/sửa và chuyển trạng
 * thái ACTIVE/INACTIVE qua endpoint catalogue hệ thống.
 * HTML ở system-roles.page.html, CSS ở system-roles.page.css,
 * gọi API ở system-roles.api.ts.
 */
@Component({
  selector: 'app-system-roles-page',
  standalone: true,
  imports: [FormsModule, TableModule, DialogModule, MultiSelectModule],
  templateUrl: './system-roles.page.html',
  styleUrls: ['./system-roles.page.css'],
})
export class SystemRolesPageComponent {
  private readonly api = inject(SystemRolesApi);
  private readonly destroyRef = inject(DestroyRef);

  readonly tab = signal<CatalogueTab>('PERMISSION');
  readonly level = signal<CatalogueLevel>('ADMIN');
  readonly search = signal('');
  readonly loading = signal(false);
  readonly loaded = signal(false);
  readonly error = signal('');
  readonly notice = signal('');
  readonly permissions = signal<readonly PermissionItem[]>([]);
  readonly businessRoles = signal<readonly BusinessRoleItem[]>([]);
  readonly total = signal(0);
  readonly page = signal(0);
  readonly editorOpen = signal(false);
  readonly confirmOpen = signal(false);
  readonly saving = signal(false);
  readonly editingRole = signal<BusinessRoleItem | null>(null);
  readonly editingPermission = signal<PermissionItem | null>(null);
  readonly statusTarget = signal<{ code: string; nextStatus: string } | null>(null);
  readonly permissionOptions = signal<readonly PermissionItem[]>([]);
  // Chỉ cho lưu form role khi nạp trọn mọi trang permission; nạp dở
  // mà lưu sẽ gỡ mất quyền nằm ở trang chưa tải.
  readonly optionsLoaded = signal(false);
  readonly optionsError = signal('');
  readonly preservedInactiveCount = signal(0);
  // Role thay thế tùy chọn khi ngừng dùng role còn người đang giữ.
  readonly replacementOptions = signal<readonly BusinessRoleItem[]>([]);
  replacementRoleId = '';
  formCode = '';
  formName = '';
  formDescription = '';
  formScope = 'SYSTEM';
  formResource = '';
  formAction = '';
  formPermissionCodes: string[] = [];
  // Phân loại cấp quyền admin chọn tường minh; tạo mới mặc định
  // PROTECTED (fail-closed), sửa chọn sẵn giá trị hiện tại.
  formGrantClassification = 'PROTECTED';
  readonly size = signal(20);

  readonly levelLabel = computed(() =>
    this.level() === 'ADMIN' ? 'System Admin' : 'System Customer');

  /** Nhãn phạm vi cho người dùng; enum nội bộ giữ nguyên (Phase 1). */
  scopeLabel(scope?: string | null): string {
    switch (scope) {
      case 'GROUP': return 'Hệ Thống Kinh Doanh';
      case 'MERCHANT': return 'Chuỗi Kinh Doanh';
      case 'STORE': return 'Điểm Kinh Doanh';
      case 'SYSTEM': return 'Hệ thống';
      case 'BUSINESS': return 'Hệ thống kinh doanh';
      default: return scope ?? '—';
    }
  }

  constructor() { this.watchLoadRequests(); this.load(); }

  /** Đổi tab Permission/Business Role rồi tải lại danh sách. */
  selectTab(tab: CatalogueTab): void {
    if (this.tab() === tab) return;
    this.tab.set(tab);
    this.page.set(0);
    this.load();
  }

  /** Đổi cấp lọc System Admin/System Customer rồi tải lại danh sách. */
  selectLevel(level: CatalogueLevel): void {
    if (this.level() === level) return;
    this.level.set(level);
    this.page.set(0);
    this.load();
  }

  /**
   * Luồng tải danh sách: mỗi lần đổi tab/cấp/tìm kiếm phát một yêu cầu,
   * switchMap hủy request cũ chưa xong nên response về muộn không đổ
   * dữ liệu của tab/cấp cũ vào màn hình hiện tại.
   */
  private readonly loadRequests = new Subject<void>();

  /** Tải danh sách của tab + cấp hiện tại theo từ khóa tìm kiếm. */
  load(): void {
    this.loadRequests.next();
  }

  /** Đăng ký luồng tải một lần khi khởi tạo trang. */
  private watchLoadRequests(): void {
    this.loadRequests.pipe(
      tap(() => {
        this.loading.set(true);
        this.loaded.set(false);
        this.error.set('');
        this.notice.set('');
      }),
      switchMap(() => {
        // Chụp tab/cấp tại thời điểm phát request để ghi đúng danh sách.
        const tab = this.tab();
        const request: Observable<CataloguePage<PermissionItem | BusinessRoleItem>> = tab === 'PERMISSION'
          ? this.api.listPermissions(this.level(), this.search(), this.page(), this.size())
          : this.api.listBusinessRoles(this.level(), this.search(), this.page(), this.size());
        return request.pipe(
          map(page => ({ tab, page, error: null as unknown })),
          catchError(error => of({ tab, page: null, error })),
        );
      }),
      takeUntilDestroyed(this.destroyRef),
    ).subscribe(({ tab, page, error }) => {
      this.loading.set(false);
      if (error !== null || page === null) {
        this.error.set(this.describeError(error));
        return;
      }
      if (tab === 'PERMISSION') {
        this.permissions.set(page.rows as readonly PermissionItem[]);
      } else {
        this.businessRoles.set(page.rows as readonly BusinessRoleItem[]);
      }
      this.total.set(page.total);
      this.loaded.set(true);
    });
  }

  /** Tìm kiếm từ trang đầu để không kẹt ở trang vượt quá kết quả mới. */
  submitSearch(): void {
    this.page.set(0);
    this.load();
  }

  /** p-table lazy load: đổi trang/cỡ trang phía Backend như Merchant Portal. */
  onLazyLoad(event: TableLazyLoadEvent): void {
    const size = event.rows ?? this.size();
    const page = Math.floor((event.first ?? 0) / size);
    // p-table lazy tự bắn onLazyLoad khi render lần đầu; trang/cỡ trang
    // chưa đổi thì bỏ qua bất kể loaded() đã kịp true hay chưa, tránh
    // bắn đúp request mở trang. Đổi trang thật luôn khác page/size.
    // [first]="page()*size()" đồng bộ thanh phân trang khi đổi
    // tab/cấp/tìm kiếm vì các thao tác đó reset page về 0.
    if (page === this.page() && size === this.size()) return;
    this.page.set(page);
    this.size.set(size);
    this.load();
  }

  /** Mở modal tạo mới theo tab hiện tại, nạp sẵn permission để chọn cho role. */
  openCreate(): void {
    this.editingRole.set(null);
    this.editingPermission.set(null);
    this.formCode = ''; this.formName = ''; this.formDescription = '';
    this.formResource = ''; this.formAction = ''; this.formPermissionCodes = [];
    this.preservedInactiveCount.set(0);
    this.formScope = this.level() === 'ADMIN' ? 'SYSTEM' : 'MERCHANT';
    this.formGrantClassification = this.level() === 'ADMIN' ? 'SYSTEM_ONLY' : 'PROTECTED';
    this.error.set(''); this.notice.set('');
    this.loadPermissionOptions();
    this.editorOpen.set(true);
  }

  /** Mở modal sửa role, mã bất biến, chọn sẵn tập permission hiện tại. */
  openEditRole(item: BusinessRoleItem): void {
    this.editingRole.set(item);
    this.editingPermission.set(null);
    this.formCode = item.code; this.formName = item.name;
    this.formDescription = item.description ?? ''; this.formScope = item.roleScope;
    // Permission INACTIVE đang gắn được Backend giữ nguyên, không gửi
    // lại trong form; chỉ đếm để thông báo cho admin.
    this.formPermissionCodes = (item.permissions ?? [])
      .filter(p => p.status === 'ACTIVE').map(p => p.code);
    this.preservedInactiveCount.set((item.permissions ?? [])
      .filter(p => p.status !== 'ACTIVE').length);
    this.error.set(''); this.notice.set('');
    this.loadPermissionOptions();
    this.editorOpen.set(true);
  }

  /** Mở modal sửa permission, mã và scope bất biến. */
  openEditPermission(item: PermissionItem): void {
    this.editingPermission.set(item);
    this.editingRole.set(null);
    this.formCode = item.code; this.formResource = item.resource;
    this.formAction = item.action; this.formDescription = item.description ?? '';
    this.formScope = item.permissionScope;
    this.formGrantClassification = item.grantClassification
      ?? (item.permissionScope === 'SYSTEM' ? 'SYSTEM_ONLY' : 'PROTECTED');
    this.error.set(''); this.notice.set('');
    this.editorOpen.set(true);
  }

  /** Lưu modal: tạo mới hoặc sửa theo tab và item đang chọn. */
  save(): void {
    if (this.saving()) return;
    if (this.tab() === 'BUSINESS_ROLE' && !this.optionsLoaded()) {
      this.error.set('Chưa nạp trọn danh sách permission, không thể lưu role.');
      return;
    }
    this.saving.set(true);
    this.error.set('');
    const role = this.editingRole();
    const permission = this.editingPermission();
    const request: Observable<PermissionItem | BusinessRoleItem> = this.tab() === 'BUSINESS_ROLE'
      ? (role
        ? this.api.updateRole(role.roleId, {
          name: this.formName, description: this.formDescription,
          expectedVersion: role.version, permissionCodes: this.formPermissionCodes
        })
        : this.api.createRole({
          code: this.formCode, name: this.formName, description: this.formDescription,
          roleScope: this.formScope, permissionCodes: this.formPermissionCodes
        }))
      : (permission
        ? this.api.updatePermission(permission.permissionId, {
          resource: this.formResource, action: this.formAction, description: this.formDescription,
          grantClassification: this.formGrantClassification, expectedVersion: permission.version
        })
        : this.api.createPermission({
          code: this.formCode, resource: this.formResource, action: this.formAction,
          permissionScope: this.formScope, description: this.formDescription,
          grantClassification: this.formGrantClassification
        }));
    request.pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: () => {
        this.saving.set(false);
        this.editorOpen.set(false);
        this.notice.set('Backend đã xác nhận lưu catalogue.');
        this.load();
      },
      error: e => { this.saving.set(false); this.error.set(this.describeError(e)); },
    });
  }

  /** Mở xác nhận chuyển trạng thái role (xóa = INACTIVE, mở lại = ACTIVE). */
  askRoleStatus(item: BusinessRoleItem): void {
    this.editingRole.set(item);
    this.editingPermission.set(null);
    this.statusTarget.set({
      code: item.code, nextStatus: item.status === 'ACTIVE' ? 'INACTIVE' : 'ACTIVE'
    });
    this.replacementRoleId = '';
    this.replacementOptions.set([]);
    if (item.status === 'ACTIVE') this.loadReplacementOptions(item);
    this.confirmOpen.set(true);
  }

  /** Nạp mọi trang role cùng cấp để chọn thay thế: ACTIVE, cùng scope, khác role nguồn. */
  private loadReplacementOptions(source: BusinessRoleItem, page = 0,
    collected: BusinessRoleItem[] = []): void {
    this.api.listBusinessRoles(this.level(), '', page, 100)
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: result => {
          const rows = [...collected, ...result.rows];
          if (rows.length < result.total) {
            this.loadReplacementOptions(source, page + 1, rows);
            return;
          }
          this.replacementOptions.set(rows.filter(role => role.status === 'ACTIVE'
            && role.roleScope === source.roleScope && role.roleId !== source.roleId));
        },
        error: e => this.error.set(this.describeError(e)),
      });
  }

  /** Mở xác nhận chuyển trạng thái permission. */
  askPermissionStatus(item: PermissionItem): void {
    this.editingPermission.set(item);
    this.editingRole.set(null);
    this.statusTarget.set({
      code: item.code, nextStatus: item.status === 'ACTIVE' ? 'INACTIVE' : 'ACTIVE'
    });
    this.confirmOpen.set(true);
  }

  /** Xác nhận chuyển trạng thái; còn phụ thuộc Backend chặn 409 kèm số lượng. */
  confirmStatus(): void {
    const target = this.statusTarget();
    if (!target || this.saving()) return;
    this.saving.set(true);
    this.error.set('');
    const role = this.editingRole();
    const permission = this.editingPermission();
    const request: Observable<PermissionItem | BusinessRoleItem> = role
      ? this.api.changeRoleStatus(role.roleId, target.nextStatus, role.version,
        target.nextStatus === 'INACTIVE' ? this.replacementRoleId : undefined)
      : this.api.changePermissionStatus(permission!.permissionId, target.nextStatus, permission!.version);
    request.pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: () => {
        this.saving.set(false);
        this.confirmOpen.set(false);
        this.notice.set('Đã chuyển trạng thái ' + target.code + ' sang ' + target.nextStatus + '.');
        this.load();
      },
      error: e => { this.saving.set(false); this.error.set(this.describeError(e)); },
    });
  }

  /**
   * Nạp TOÀN BỘ permission cấp hiện tại theo từng trang làm lựa chọn gắn
   * vào role. Không dừng ở 100 mục đầu: thiếu lựa chọn khiến form sửa
   * âm thầm gỡ quyền nằm ngoài trang đầu khi lưu.
   */
  /** Thử nạp lại toàn bộ permission sau lỗi tải trang. */
  retryPermissionOptions(): void { this.loadPermissionOptions(); }

  private loadPermissionOptions(page = 0, collected: PermissionItem[] = []): void {
    if (page === 0) { this.optionsLoaded.set(false); this.optionsError.set(''); }
    this.api.listPermissions(this.level(), '', page, 100)
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: result => {
          const rows = [...collected, ...result.rows];
          if (rows.length < result.total) {
            this.loadPermissionOptions(page + 1, rows);
            return;
          }
          this.permissionOptions.set(rows.filter(item => item.status === 'ACTIVE'));
          this.optionsLoaded.set(true);
        },
        error: e => {
          this.optionsLoaded.set(false);
          this.optionsError.set('Không nạp trọn danh sách permission: ' + this.describeError(e));
        },
      });
  }

  private describeError(e: unknown): string {
    if (e instanceof HttpErrorResponse) {
      if (e.status === 409) return 'Xung đột dữ liệu (409): ' + (e.error?.message ?? 'kiểm tra phụ thuộc hoặc phiên bản rồi tải lại.');
      if (e.status === 400) return 'Backend từ chối dữ liệu nhập (400): ' + (e.error?.message ?? '');
      if (e.status === 403) return 'Không đủ quyền catalogue cấp hệ thống (403).';
      if (e.status === 401) return 'Phiên đăng nhập hết hạn (401).';
      if (e.status === 0) return 'Không kết nối được Backend.';
      return 'Backend trả lỗi (' + e.status + '). Kiểm tra nhật ký vận hành.';
    }
    return e instanceof Error ? e.message : 'Không xác minh được dữ liệu.';
  }
}
