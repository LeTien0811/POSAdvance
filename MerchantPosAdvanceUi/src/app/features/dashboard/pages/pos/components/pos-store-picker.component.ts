import { ChangeDetectionStrategy, Component, DestroyRef, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Router } from '@angular/router';
import { DialogModule } from 'primeng/dialog';
import { Subject, debounceTime, defaultIfEmpty, finalize } from 'rxjs';
import { AuthorizationFacade } from '../../../../../core/authorization/authorization.facade';
import { WorkspaceTarget } from '../../../../../core/authorization/authorization.model';
import { PERMISSIONS } from '../../../../../core/authorization/permissions';

const PAGE_SIZE = 20;

export function readPosStorePreference(subject: string, merchant: string, membership: string): string | null {
  if (!subject || !merchant || !membership) return null;
  try { return sessionStorage.getItem(posStoreKey(subject, merchant, membership)); }
  catch { return null; }
}

export function savePosStorePreference(subject: string, merchant: string, membership: string, store: string): void {
  if (!subject || !merchant || !membership || !store) return;
  try { sessionStorage.setItem(posStoreKey(subject, merchant, membership), store); }
  catch { /* Không có lưu trữ: lần mở sau vẫn được chọn Điểm bằng máy chủ. */ }
}

function posStoreKey(subject: string, merchant: string, membership: string): string {
  return `pos-last-store:${JSON.stringify([subject, merchant, membership])}`;
}

@Component({
  selector: 'app-pos-store-picker',
  standalone: true,
  imports: [DialogModule],
  templateUrl: './pos-store-picker.component.html',
  styleUrl: './pos-store-picker.component.css',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class PosStorePickerComponent {
  private readonly auth = inject(AuthorizationFacade);
  private readonly destroyRef = inject(DestroyRef);
  private readonly router = inject(Router);
  readonly enabled = input(false);
  readonly restorePreferred = input(true);
  readonly targets = signal<readonly WorkspaceTarget[]>([]);
  readonly selected = signal('');
  readonly selectedTarget = computed(() => this.targets().find(target => target.id === this.selected()));
  readonly keyword = signal('');
  readonly page = signal(0);
  readonly pages = signal(1);
  readonly total = signal(0);
  readonly pageSize = PAGE_SIZE;
  readonly loading = signal(false);
  readonly entering = signal(false);
  readonly error = signal<string | null>(null);
  private sequence = 0;
  private readonly filterChange = new Subject<void>();

  readonly started = signal(false);

  constructor() {
    this.filterChange.pipe(debounceTime(250), takeUntilDestroyed(this.destroyRef))
      .subscribe(() => this.load(0));
    effect(() => {
      if (!this.enabled() || this.started()) return;
      this.started.set(true);
      untracked(() => this.restoreOrLoad());
    });
  }

  private restoreOrLoad(): void {
    const subject = this.auth.subjectId() ?? '';
    const membership = this.auth.membershipId() ?? '';
    const merchant = this.auth.merchantId() ?? '';
    const preferred = this.restorePreferred() ? readPosStorePreference(subject, merchant, membership) : null;
    const prior = preferred && merchant && this.auth.context.stores()
      .find(store => store.storeId === preferred);
    // Không tin ID lưu cục bộ: chỉ khôi phục Điểm thuộc snapshot
    // Chuỗi này, và activation vẫn yêu cầu server xác minh lại.
    if (prior) {
      this.enter({ type: 'STORE', id: prior.storeId, name: prior.storeName, merchantId: merchant, merchantName: null }, true);
    } else this.load(0);
  }

  filterBy(value: string): void {
    this.keyword.set(value);
    this.sequence++;
    this.selected.set('');
    this.loading.set(true);
    this.error.set(null);
    this.filterChange.next();
  }

  load(page: number): void {
    const seq = ++this.sequence;
    this.selected.set('');
    this.loading.set(true);
    this.targets.set([]);
    this.error.set(null);
    this.auth.workspaceTargets('STORE', this.keyword().trim(), page, PAGE_SIZE).pipe(
      takeUntilDestroyed(this.destroyRef),
      finalize(() => { if (seq === this.sequence) this.loading.set(false); }),
    ).subscribe({
      next: result => {
        if (seq !== this.sequence) return;
        this.targets.set(result.items.filter(target => target.type === 'STORE' && !!target.id && !!target.merchantId));
        this.page.set(page);
        this.total.set(result.totalElements);
        this.pages.set(Math.max(1, Math.ceil(result.totalElements / PAGE_SIZE)));
      },
      error: () => {
        if (seq === this.sequence) this.error.set('Không tải được Điểm Kinh Doanh. Hãy thử lại.');
      },
    });
  }

  leave(): void {
    void this.router.navigateByUrl('/dashboard/workspace');
  }

  open(event: Event): void {
    event.preventDefault();
    const target = this.targets().find(value => value.id === this.selected());
    if (target) this.enter(target);
  }

  private enter(target: WorkspaceTarget, restoring = false): void {
    if (!target.merchantId || this.entering()) return;
    this.entering.set(true);
    this.error.set(null);
    const membershipId = this.auth.membershipId();
    const selector = target.merchantId === this.auth.merchantId() && membershipId
      ? { membershipId, membershipDomain: this.auth.membershipDomain() }
      : undefined;
    this.auth.activateWorkspace(target.merchantId, target.id, selector).pipe(
      defaultIfEmpty(null),
      takeUntilDestroyed(this.destroyRef),
      finalize(() => this.entering.set(false)),
    ).subscribe({
      next: snapshot => {
        if (!snapshot || snapshot.storeId !== target.id || snapshot.merchantId !== target.merchantId) {
          if (restoring) this.load(0);
          else this.error.set('Không xác minh được Điểm này. Chọn Điểm khác hoặc thử lại.');
          return;
        }
        // Nếu quyền POS không có, màn chính hiển thị từ chối và không gọi API POS.
        if (this.auth.canAtStore(PERMISSIONS.ORDER.POS_OPERATION, target.id)) {
          savePosStorePreference(this.auth.subjectId() ?? '', target.merchantId!, this.auth.membershipId() ?? '', target.id);
        }
      },
      error: () => {
        if (restoring) this.load(0);
        else this.error.set('Không xác minh được Điểm này. Chọn Điểm khác hoặc thử lại.');
      },
    });
  }
}
