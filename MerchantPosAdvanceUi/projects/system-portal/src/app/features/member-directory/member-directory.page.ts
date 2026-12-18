import { HttpErrorResponse } from '@angular/common/http';
import { Component, DestroyRef, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { Subject, catchError, map, of, switchMap, tap } from 'rxjs';
import { TableLazyLoadEvent, TableModule } from 'primeng/table';
import { MemberDirectoryApi, MemberDirectoryItem } from './member-directory.api';
import { BasicInfoDialogComponent } from './basic-info-dialog/basic-info-dialog';

/**
 * Logic view thư mục member phẳng: lọc cấp Group/Merchant/Store,
 * trạng thái, tìm kiếm và sắp xếp phía Backend, phân trang lazy.
 * HTML/CSS/API tách file riêng như các feature System Portal khác.
 */
@Component({
  selector: 'app-member-directory-page',
  standalone: true,
  imports: [FormsModule, TableModule, BasicInfoDialogComponent],
  templateUrl: './member-directory.page.html',
  styleUrls: ['./member-directory.page.css'],
})
export class MemberDirectoryPageComponent {
  private readonly api = inject(MemberDirectoryApi);
  private readonly destroyRef = inject(DestroyRef);

  readonly level = signal('ALL');
  readonly status = signal('');
  readonly sort = signal('group');
  readonly direction = signal('asc');
  searchText = '';
  readonly rows = signal<readonly MemberDirectoryItem[]>([]);
  readonly total = signal(0);
  readonly page = signal(0);
  readonly size = signal(20);
  readonly loading = signal(false);
  readonly loaded = signal(false);
  readonly error = signal('');
  /** memberId danh bạ chính là membershipId cho endpoint chi tiết MB-03. */
  readonly editingMemberId = signal<string | null>(null);

  private readonly loadRequests = new Subject<void>();

  constructor() {
    this.watchLoadRequests();
    this.load();
  }

  load(): void {
    this.loadRequests.next();
  }

  /** Đổi bộ lọc/sắp xếp thì về trang đầu và hủy request cũ bằng switchMap. */
  applyFilters(): void {
    this.page.set(0);
    this.load();
  }

  private watchLoadRequests(): void {
    this.loadRequests.pipe(
      tap(() => {
        this.loading.set(true);
        this.error.set('');
      }),
      switchMap(() => this.api.list(this.level(), this.searchText, this.status(),
        this.sort(), this.direction(), this.page(), this.size()).pipe(
        map(page => ({ page, error: null as unknown })),
        catchError(error => of({ page: null, error })),
      )),
      takeUntilDestroyed(this.destroyRef),
    ).subscribe(({ page, error }) => {
      this.loading.set(false);
      if (error !== null || page === null) {
        this.error.set(this.describeError(error));
        return;
      }
      this.rows.set(page.rows);
      this.total.set(page.total);
      this.loaded.set(true);
    });
  }

  /** Guard chống bắn đúp: event render đầu page/size chưa đổi thì bỏ qua. */
  onLazyLoad(event: TableLazyLoadEvent): void {
    const size = event.rows ?? this.size();
    const page = Math.floor((event.first ?? 0) / size);
    if (page === this.page() && size === this.size()) return;
    this.page.set(page);
    this.size.set(size);
    this.load();
  }

  private describeError(error: unknown): string {
    if (error instanceof HttpErrorResponse) {
      if (error.status === 403) return 'Không đủ quyền xem thư mục member hệ thống (403).';
      if (error.status === 401) return 'Phiên đăng nhập hết hạn (401).';
      if (error.status === 0) return 'Không kết nối được Backend.';
      return 'Backend trả lỗi (' + error.status + ').';
    }
    return 'Không xác minh được dữ liệu.';
  }
}
