import { CommonModule } from '@angular/common';
import {
  ChangeDetectionStrategy, Component, DestroyRef, computed, effect, inject, signal, untracked,
} from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { EMPTY, Observable, Subject, catchError, map, of, switchMap, tap } from 'rxjs';
import { DialogModule } from 'primeng/dialog';
import { SkeletonModule } from 'primeng/skeleton';
import { TableLazyLoadEvent, TableModule } from 'primeng/table';
import { StoreContextService } from '../../../../../../core/services/merchants/store-context.service';
import {
  WorkspaceRef, errorStatus, scopeLabel,
} from '../working-directory/working-directory.api';
import {
  RenewalView, WorkingRenewalApi, memberCanRespond, renewalErrorMessage,
  renewalStatusLabel, shortContentHash,
} from './working-renewal.api';

interface OwnLoadRequest { page: number; size: number; keepNotice: boolean; }
interface OwnSaveRequest {
  run: () => Observable<RenewalView>; success: string; renewalId: string;
}

/**
 * Hộp thư yêu cầu gia hạn của chính member (commit 5/6). Route/menu không
 * yêu cầu MEMBERSHIP_DIRECTORY hay quyền quản lý: member thường xem đơn
 * của mình, ký xác nhận đúng revision hoặc từ chối kèm lý do. Đơn người
 * khác Backend trả 404 chung, FE hiển thị một câu duy nhất
 * (anti-enumeration). Đổi workspace đóng modal, hủy fetch/lưu cũ, reset
 * trang và nạp lại; p-table lazy guard size và bỏ lần bắn đúp.
 */
@Component({
  selector: 'app-working-renewal-page',
  standalone: true,
  imports: [CommonModule, FormsModule, TableModule, DialogModule, SkeletonModule],
  templateUrl: './working-renewal.page.html',
  styleUrls: ['./working-renewal.page.css'],
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class WorkingRenewalPage {
  private readonly api = inject(WorkingRenewalApi);
  private readonly store = inject(StoreContextService);
  private readonly destroyRef = inject(DestroyRef);

  readonly scopeLabel = scopeLabel;
  readonly renewalStatusLabel = renewalStatusLabel;
  readonly shortContentHash = shortContentHash;
  readonly memberCanRespond = memberCanRespond;

  /** Không gian làm việc hiện tại từ một computed contextType + id. */
  readonly workspace = computed<WorkspaceRef | null>(() => {
    const type = this.store.contextType();
    if (type !== 'GROUP' && type !== 'MERCHANT' && type !== 'STORE') return null;
    const id = type === 'GROUP' ? this.store.groupId()
      : type === 'MERCHANT' ? this.store.merchantId() : this.store.currentStoreId();
    return id ? { type, id } : null;
  });
  readonly workspaceKey = computed(() => {
    const workspace = this.workspace();
    return workspace ? `${workspace.type}:${workspace.id}` : null;
  });

  readonly rows = signal<readonly RenewalView[]>([]);
  readonly total = signal(0);
  readonly page = signal(0);
  readonly size = signal(20);
  readonly loading = signal(false);
  readonly error = signal<string | null>(null);
  readonly notice = signal<string | null>(null);

  readonly detail = signal<RenewalView | null>(null);
  readonly detailOpen = signal(false);
  readonly detailLoading = signal(false);
  readonly detailError = signal<string | null>(null);
  readonly saving = signal(false);
  readonly confirmed = signal(false);
  readonly rejectReason = signal('');

  private readonly loadRequests = new Subject<OwnLoadRequest | null>();
  private readonly detailRequests = new Subject<string | null>();
  private readonly saveRequests = new Subject<OwnSaveRequest | null>();

  constructor() {
    this.watchLoad();
    this.watchDetail();
    this.watchSave();
    // Đổi workspace: hủy fetch/lưu của context cũ, đóng modal, reset.
    effect(() => {
      const key = this.workspaceKey();
      untracked(() => this.resetForWorkspace(key));
    });
  }

  private resetForWorkspace(key: string | null): void {
    this.loadRequests.next(null);
    this.detailRequests.next(null);
    this.saveRequests.next(null);
    this.rows.set([]);
    this.total.set(0);
    this.page.set(0);
    this.error.set(null);
    this.notice.set(null);
    this.loading.set(false);
    this.saving.set(false);
    this.closeDetail();
    if (key) this.load();
  }

  /** Nạp đơn của mình; keepNotice giữ banner sau ký/từ chối qua nạp lại. */
  load(options?: { keepNotice?: boolean }): void {
    this.loadRequests.next({
      page: this.page(), size: this.size(), keepNotice: !!options?.keepNotice,
    });
  }

  private watchLoad(): void {
    this.loadRequests.pipe(
      tap((request) => {
        if (!request) return;
        this.loading.set(true);
        this.error.set(null);
        if (!request.keepNotice) this.notice.set(null);
      }),
      switchMap((request) => {
        if (!request) return EMPTY;
        return this.api.own(request.page, request.size).pipe(
          map((result) => ({ result })),
          catchError((error) => of({ error })),
        );
      }),
      takeUntilDestroyed(this.destroyRef),
    ).subscribe((outcome) => {
      this.loading.set(false);
      if ('error' in outcome) {
        this.rows.set([]);
        this.total.set(0);
        this.error.set(renewalErrorMessage(outcome.error,
          'Không thể tải yêu cầu gia hạn của bạn. Vui lòng thử lại.'));
        return;
      }
      this.rows.set(outcome.result.rows);
      this.total.set(outcome.result.total);
    });
  }

  /** p-table lazy: guard size và bỏ lần bắn đúp khi trang/cỡ không đổi. */
  onLazyLoad(event: TableLazyLoadEvent): void {
    const size = event.rows ?? this.size();
    if (size <= 0) return;
    const page = Math.floor((event.first ?? 0) / size);
    if (page === this.page() && size === this.size()) return;
    this.page.set(page);
    this.size.set(size);
    this.load();
  }

  openDetail(renewal: RenewalView): void {
    this.detail.set(null);
    this.detailError.set(null);
    this.confirmed.set(false);
    this.rejectReason.set('');
    this.detailOpen.set(true);
    this.detailLoading.set(true);
    this.detailRequests.next(renewal.renewalId);
  }

  closeDetail(): void {
    this.detailRequests.next(null);
    this.detailOpen.set(false);
    this.detail.set(null);
    this.detailLoading.set(false);
    this.detailError.set(null);
    this.confirmed.set(false);
    this.rejectReason.set('');
  }

  private watchDetail(): void {
    this.detailRequests.pipe(
      switchMap((renewalId) => {
        if (!renewalId) return EMPTY;
        return this.api.ownDetail(renewalId).pipe(
          map((detail) => ({ detail })),
          catchError((error) => of({ error })),
        );
      }),
      takeUntilDestroyed(this.destroyRef),
    ).subscribe((outcome) => {
      this.detailLoading.set(false);
      if ('error' in outcome) {
        // 404 hiển thị chung: không lộ đơn có tồn tại hay thuộc người khác.
        this.detailError.set(errorStatus(outcome.error) === 404
          ? 'Không tìm thấy đơn gia hạn.'
          : renewalErrorMessage(outcome.error, 'Không thể tải chi tiết đơn gia hạn. Vui lòng thử lại.'));
        return;
      }
      this.detail.set(outcome.detail);
    });
  }

  /** Ký xác nhận: bắt buộc tick xác nhận đúng kỳ mới của revision này. */
  sign(): void {
    const detail = this.detail();
    if (!detail || !memberCanRespond(detail.status) || this.saving()) return;
    if (!this.confirmed()) {
      this.detailError.set('Hãy tick xác nhận bạn đồng ý kỳ làm việc mới trước khi ký.');
      return;
    }
    this.saveRequests.next({
      renewalId: detail.renewalId,
      run: () => this.api.sign(detail.renewalId, detail.version, detail.contentHash),
      success: 'Đã ký xác nhận gia hạn. Đơn đang chờ quản lý duyệt.',
    });
  }

  /** Từ chối kèm lý do bắt buộc. */
  reject(): void {
    const detail = this.detail();
    if (!detail || !memberCanRespond(detail.status) || this.saving()) return;
    if (!this.rejectReason().trim()) {
      this.detailError.set('Hãy nhập lý do từ chối gia hạn.');
      return;
    }
    const reason = this.rejectReason().trim();
    this.saveRequests.next({
      renewalId: detail.renewalId,
      run: () => this.api.reject(detail.renewalId, detail.version, reason),
      success: 'Đã từ chối yêu cầu gia hạn.',
    });
  }

  private watchSave(): void {
    this.saveRequests.pipe(
      tap((request) => {
        if (!request) return;
        this.saving.set(true);
        this.detailError.set(null);
      }),
      switchMap((request) => {
        if (!request) return EMPTY;
        return request.run().pipe(
          map((renewal) => ({ request, renewal })),
          catchError((error) => of({ request, error })),
        );
      }),
      takeUntilDestroyed(this.destroyRef),
    ).subscribe((outcome) => {
      this.saving.set(false);
      if ('error' in outcome) {
        // 409 giữ form (tick/lý do), nạp lại revision mới nhất để ký lại.
        this.detailError.set(renewalErrorMessage(outcome.error,
          'Không thể xử lý đơn gia hạn. Vui lòng thử lại.'));
        if (errorStatus(outcome.error) === 409) {
          this.detailLoading.set(true);
          this.detailRequests.next(outcome.request.renewalId);
        }
        return;
      }
      this.detail.set(outcome.renewal);
      this.confirmed.set(false);
      this.notice.set(outcome.request.success);
      this.load({ keepNotice: true });
    });
  }

  formatDate(value?: string | null): string {
    if (!value) return '—';
    const parts = value.slice(0, 10).split('-');
    return parts.length === 3 ? `${parts[2]}/${parts[1]}/${parts[0]}` : value;
  }
}
