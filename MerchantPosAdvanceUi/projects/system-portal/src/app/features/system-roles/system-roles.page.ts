import { HttpErrorResponse } from '@angular/common/http';
import { Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { finalize } from 'rxjs';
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
  imports: [FormsModule],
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

  readonly levelLabel = computed(() =>
    this.level() === 'ADMIN' ? 'System Admin' : 'System Customer');

  constructor() { this.load(); }

  /** Đổi tab Permission/Business Role rồi tải lại danh sách. */
  selectTab(tab: CatalogueTab): void {
    if (this.tab() === tab) return;
    this.tab.set(tab);
    this.load();
  }

  /** Đổi cấp lọc System Admin/System Customer rồi tải lại danh sách. */
  selectLevel(level: CatalogueLevel): void {
    if (this.level() === level) return;
    this.level.set(level);
    this.load();
  }

  /** Tải danh sách của tab + cấp hiện tại theo từ khóa tìm kiếm. */
  load(): void {
    if (this.loading()) return;
    this.loading.set(true);
    this.loaded.set(false);
    this.error.set('');
    this.notice.set('');
    const request = this.tab() === 'PERMISSION'
      ? this.api.listPermissions(this.level(), this.search())
      : this.api.listBusinessRoles(this.level(), this.search());
    request.pipe(takeUntilDestroyed(this.destroyRef), finalize(() => this.loading.set(false)))
      .subscribe({
        next: page => {
          if (this.tab() === 'PERMISSION') {
            this.permissions.set(page.rows as readonly PermissionItem[]);
          } else {
            this.businessRoles.set(page.rows as readonly BusinessRoleItem[]);
          }
          this.total.set(page.total);
          this.loaded.set(true);
        },
        error: e => this.error.set(this.describeError(e)),
      });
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
