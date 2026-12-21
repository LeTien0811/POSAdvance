import { ChangeDetectionStrategy, Component, DestroyRef, computed, effect, inject, signal, untracked } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router } from '@angular/router';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Subscription, timeout } from 'rxjs';
import { AuthorizationFacade } from '../../../../core/authorization/authorization.facade';
import { PERMISSIONS } from '../../../../core/authorization/permissions';
import { WorkspaceRequestContext } from '../../../../core/services/merchants/workspace-request-context.service';
import { ApiService } from '../../../../core/services/systems/api.service';
import { policyForRoute } from '../../../../layouts/dashboard_layout/models/dashboard.navigation';

type Status = 'ACTIVE' | 'SUSPENDED';
type StatusFilter = 'ALL' | Status;
interface ChainMerchant {
  merchantId: string; displayName: string; taxCode: string | null; status: Status; canManageStatus: boolean;
}
interface StatusResult { merchantId: string; status: Status; }
const CHAIN = '/dashboard/chain-management';
const STORES = '/dashboard/stores/list';

@Component({
  standalone: true,
  imports: [FormsModule],
  templateUrl: './chain-management.page.html',
  styleUrl: './chain-management.page.css',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ChainManagementPage {
  private readonly auth = inject(AuthorizationFacade);
  private readonly workspace = inject(WorkspaceRequestContext);
  private readonly api = inject(ApiService);
  private readonly router = inject(Router);
  private readonly destroy = inject(DestroyRef);
  private operations = new Subscription();
  private activation?: Subscription;
  private groupKey: string | null = null;
  private revision = 0;
  private readonly scope = computed(() => {
    const group = this.workspace.contextId();
    if (!group || this.workspace.contextType() !== 'GROUP' ||
      !this.auth.ready() || !this.auth.canAccess(policyForRoute(CHAIN, 'GROUP'))) return null;
    return JSON.stringify([group, this.auth.subjectId(), this.auth.membershipId()]);
  });

  readonly allowed = computed(() => this.scope() !== null);
  readonly rows = signal<readonly ChainMerchant[]>([]);
  readonly filter = signal<StatusFilter>('ALL');
  readonly filteredRows = computed(() => this.rows().filter(row => this.filter() === 'ALL' || this.filter() === row.status));
  readonly loading = signal(false);
  readonly loadError = signal(false);
  readonly saving = signal(false);
  readonly switching = signal('');
  readonly operationError = signal('');
  readonly statusError = signal('');
  readonly notice = signal('');
  readonly target = signal<ChainMerchant | null>(null);
  readonly reason = signal('');
  readonly canManage = computed(() => this.allowed() && this.auth.can(PERMISSIONS.MERCHANT.MANAGEMENT));

  constructor() {
    effect(() => {
      const key = this.scope();
      untracked(() => {
        if (this.groupKey !== key) this.reset();
        this.groupKey = key;
        if (key) this.refresh();
      });
    });
    const changes = this.workspace.changed.subscribe(() => this.reset());
    this.destroy.onDestroy(() => { changes.unsubscribe(); this.activation?.unsubscribe(); this.reset(); });
  }

  private reset(): void {
    this.revision++;
    this.operations.unsubscribe();
    this.operations = new Subscription();
    this.rows.set([]); this.filter.set('ALL'); this.loading.set(false); this.loadError.set(false);
    this.notice.set(''); this.operationError.set(''); this.statusError.set(''); this.target.set(null);
    this.reason.set(''); this.saving.set(false);
  }

  refresh(): void {
    const key = this.scope();
    if (!key || this.loading() || this.saving()) return;
    const revision = this.revision;
    const current = () => this.scope() === key && revision === this.revision;
    this.loading.set(true); this.loadError.set(false);
    this.operations.add(this.api.get<ChainMerchant[]>('/api/v1/merchants/manage').pipe(timeout(20000)).subscribe({
      next: rows => {
        if (!current()) return;
        this.loading.set(false);
        if (!Array.isArray(rows)) { this.loadError.set(true); this.rows.set([]); return; }
        this.rows.set(rows);
      },
      error: () => { if (current()) { this.loading.set(false); this.loadError.set(true); this.rows.set([]); } },
    }));
  }

  label(status: Status): string {
    return status === 'ACTIVE' ? 'Đang hoạt động' : status === 'SUSPENDED' ? 'Tạm ngưng' : 'Chưa rõ';
  }

  editable(row: ChainMerchant): boolean {
    return this.canManage() && row.canManageStatus === true && (row.status === 'ACTIVE' || row.status === 'SUSPENDED');
  }

  change(row: ChainMerchant): void {
    if (!this.editable(row) || this.saving() || this.switching()) return;
    this.reason.set(''); this.notice.set(''); this.operationError.set(''); this.statusError.set('');
    this.target.set(row);
  }

  close(): void {
    if (!this.saving()) { this.target.set(null); this.reason.set(''); this.statusError.set(''); }
  }

  save(): void {
    const row = this.target(), reason = this.reason().trim(), key = this.scope();
    if (!row || !key || !this.editable(row) || !reason || reason.length > 1000 || this.saving() || this.switching()) return;
    const status: Status = row.status === 'ACTIVE' ? 'SUSPENDED' : 'ACTIVE';
    const revision = this.revision;
    const current = () => this.scope() === key && revision === this.revision;
    this.statusError.set(''); this.saving.set(true);
    this.operations.add(this.api.patch<StatusResult>(`/api/v1/merchants/${encodeURIComponent(row.merchantId)}/status`,
      {status, reason}).pipe(timeout(20000)).subscribe({
      next: result => {
        if (!current()) return;
        this.saving.set(false);
        if (result?.merchantId !== row.merchantId || result.status !== status) {
          this.statusError.set('Chưa xác nhận được thay đổi. Hãy tải lại danh sách.'); return;
        }
        this.rows.update(rows => rows.map(item => item.merchantId === row.merchantId ? {...item, status} : item));
        this.close();
        this.notice.set(status === 'ACTIVE' ? 'Đã khôi phục Chuỗi kinh doanh.' : 'Đã tạm ngưng Chuỗi kinh doanh.');
        this.refresh();
      },
      error: error => {
        if (!current()) return;
        this.saving.set(false);
        this.statusError.set(error.status === 403
          ? 'Không được phép thay đổi trạng thái của Chuỗi này. Chỉ cấp đã tạm ngưng mới được khôi phục.'
          : error.status === 409 ? 'Trạng thái không còn phù hợp. Hãy tải lại danh sách rồi thử lại.'
            : 'Chưa xác nhận được thay đổi. Hãy tải lại danh sách trước khi thử lại.');
      },
    }));
  }

  openStores(row: ChainMerchant): void {
    if (!this.allowed() || row.status !== 'ACTIVE' || this.switching() || this.target()) return;
    this.operationError.set('');
    this.switching.set(row.merchantId);
    this.activation = this.auth.activateWorkspace(row.merchantId).pipe(takeUntilDestroyed(this.destroy)).subscribe({
      next: snapshot => {
        this.switching.set('');
        const context = snapshot?.workingContext;
        if (snapshot?.merchantId === row.merchantId && context?.contextType === 'MERCHANT'
          && context.merchantId === row.merchantId && this.auth.canAccess(policyForRoute(STORES, 'MERCHANT'))) {
          void this.router.navigateByUrl(STORES);
        } else if (snapshot?.merchantId === row.merchantId && context?.contextType === 'MERCHANT'
          && context.merchantId === row.merchantId) {
          // A verified workspace switch may succeed without granting STORE_DIRECTORY.
          void this.router.navigateByUrl(this.auth.landingRoute());
        } else this.operationError.set('Không thể mở Điểm kinh doanh trong Chuỗi đã chọn. Hãy kiểm tra quyền hoặc thử lại.');
      },
      error: () => {
        this.switching.set('');
        this.operationError.set('Không thể xác minh không gian làm việc của Chuỗi đã chọn.');
      },
    });
  }
}
