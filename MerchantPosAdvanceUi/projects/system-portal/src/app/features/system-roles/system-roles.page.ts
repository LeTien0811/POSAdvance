import { HttpErrorResponse } from '@angular/common/http';
import { Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { Subject, catchError, map, of, switchMap, tap } from 'rxjs';
import { TableLazyLoadEvent, TableModule } from 'primeng/table';
import {
  BusinessRoleItem,
  CatalogueLevel,
  PermissionItem,
  SystemRolesApi,
} from './system-roles.api';

/** Tab đang xem: Permission hoặc Business Role. */
type CatalogueTab = 'PERMISSION' | 'BUSINESS_ROLE';

/**
 * Logic view trang System Roles & Permissions: hai tab Permission và
 * Business Role riêng, mỗi tab lọc theo cấp System Admin / System
 * Customer, tìm kiếm phía Backend. Nút Sửa/Xóa mới là giao diện,
 * chưa thực hiện chức năng thêm/sửa/xóa.
 * HTML ở system-roles.page.html, CSS ở system-roles.page.css,
 * gọi API ở system-roles.api.ts.
 */
@Component({
  selector: 'app-system-roles-page',
  standalone: true,
  imports: [FormsModule, TableModule],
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
  readonly size = signal(20);

  readonly levelLabel = computed(() =>
    this.level() === 'ADMIN' ? 'System Admin' : 'System Customer');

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
        const request = tab === 'PERMISSION'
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
    if (page === this.page() && size === this.size() && this.loaded()) return;
    this.page.set(page);
    this.size.set(size);
    this.load();
  }

  /** Nút Sửa/Xóa: giao diện chờ chức năng, chưa gọi API ghi. */
  pendingAction(action: string, code: string): void {
    this.notice.set(`Chức năng ${action} "${code}" chưa được thực hiện ở giai đoạn này.`);
  }

  private describeError(e: unknown): string {
    if (e instanceof HttpErrorResponse) {
      if (e.status === 403) return 'Không đủ quyền xem catalogue cấp hệ thống (403).';
      if (e.status === 401) return 'Phiên đăng nhập hết hạn (401).';
      if (e.status === 0) return 'Không kết nối được Backend.';
      return 'Backend trả lỗi (' + e.status + '). Kiểm tra nhật ký vận hành.';
    }
    return e instanceof Error ? e.message : 'Không xác minh được dữ liệu.';
  }
}
