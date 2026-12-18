import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  EventEmitter,
  Output,
  computed,
  inject,
  signal,
} from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { Router } from '@angular/router';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Subject, catchError, debounceTime, finalize, forkJoin, of, switchMap } from 'rxjs';
import { SkeletonModule } from 'primeng/skeleton';
import { AuthService, MerchantWorkspace } from '../../../../core/services/merchants/auth.service';
import { AuthorizationFacade } from '../../../../core/authorization/authorization.facade';
import { WorkspaceAuthorization, WorkspaceTarget } from '../../../../core/authorization/authorization.model';
import { AppModalComponent } from '../../../../shared/components/app-modal/app-modal.component';

/** Khóa định danh composite cho mỗi Workspace nhằm phân biệt trường hợp trùng merchantId nhưng khác domain/membership. */
export function workspaceCompositeKey(
  workspace: Pick<MerchantWorkspace, 'merchantId' | 'membershipId' | 'membershipDomain' | 'storeId'>,
): string {
  return `${workspace.merchantId}|${workspace.membershipDomain ?? ''}|${workspace.membershipId}|${workspace.storeId ?? ''}`;
}

function normalizeSearch(value: string): string {
  return value
    .normalize('NFD')
    .replace(/[\u0300-\u036f]/g, '')
    .replace(/đ/g, 'd')
    .replace(/Đ/g, 'D')
    .toLowerCase()
    .trim();
}

interface PendingSwitch {
  choice: MerchantWorkspace;
  storeId?: string;
}

@Component({
  selector: 'app-sidebar-workspace-switcher',
  standalone: true,
  imports: [CommonModule, FormsModule, SkeletonModule, AppModalComponent],
  templateUrl: './sidebar-workspace-switcher.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class SidebarWorkspaceSwitcherComponent {
  readonly auth = inject(AuthService);
  readonly authorization = inject(AuthorizationFacade);
  private readonly router = inject(Router);
  private readonly destroyRef = inject(DestroyRef);

  @Output() switched = new EventEmitter<void>();

  readonly expanded = signal(false);
  readonly query = signal('');
  readonly expandedKeys = signal<Record<string, boolean>>({});
  readonly directoryByKey = signal<Record<string, WorkspaceAuthorization>>({});
  readonly loadingKey = signal<string | null>(null);
  readonly switching = signal(false);
  readonly error = signal<string | null>(null);
  readonly pending = signal<PendingSwitch | null>(null);
  // WC-03: kết quả tìm đích từ workspace-targets.
  readonly targetResults = signal<WorkspaceTarget[]>([]);
  readonly merchantTargetResults = signal<WorkspaceTarget[]>([]);
  readonly targetLoading = signal(false);
  private readonly targetSearch = new Subject<string>();

  private directoryRequestGen = 0;

  readonly activeKey = computed(() => {
    const active = this.auth.activeWorkspace();
    return active ? workspaceCompositeKey(active) : '';
  });

  /** Xác định xem có nhiều Workspace dùng chung merchantId hay không để hiển thị nhãn phân biệt domain. */
  readonly duplicateMerchantIds = computed(() => {
    const counts = new Map<string, number>();
    for (const choice of this.auth.merchantChoices()) {
      counts.set(choice.merchantId, (counts.get(choice.merchantId) ?? 0) + 1);
    }
    const duplicates = new Set<string>();
    counts.forEach((count, id) => {
      if (count > 1) duplicates.add(id);
    });
    return duplicates;
  });

  /** Nhân viên chỉ có 1 Workspace và 1 Store cố định (không được xem Merchant scope) không phải chọn lại. */
  readonly isSingleFixedStore = computed(
    () =>
      !this.auth.groupInfo?.() &&
      this.auth.merchantChoices().length <= 1 &&
      !this.authorization.context.merchantViewAllowed() &&
      this.authorization.context.stores().length <= 1,
  );

  readonly filteredChoices = computed(() => {
    const q = normalizeSearch(this.query());
    const dir = this.directoryByKey();
    const activeStores = this.authorization.context.stores();
    const activeKey = this.activeKey();

    return this.auth.merchantChoices().filter((choice) => {
      if (!q) return true;
      if (normalizeSearch(choice.displayName).includes(q)) return true;
      const key = workspaceCompositeKey(choice);
      const stores = key === activeKey ? activeStores : (dir[key]?.stores ?? []);
      return stores.some((store) => normalizeSearch(store.storeName).includes(q));
    });
  });

  /** WC-03 UAT: hiện tìm kiếm theo allowedContextTypes backend trả,
      không theo merchantViewAllowed/stores (GROUP_OWNER ở cấp GROUP có
      merchantViewAllowed=false, stores=[] nhưng vẫn chuyển được). */
  readonly canSearchTargets = computed(() => {
    const allowed = this.authorization.context.workingContext()?.allowedContextTypes;
    if (allowed) return allowed.includes('MERCHANT') || allowed.includes('STORE');
    return this.auth.merchantChoices().length > 1 || this.authorization.context.stores().length > 2;
  });

  readonly currentLocationLabel = computed(() => {
    if (this.authorization.context.contextType() === 'GROUP') {
      return this.auth.groupInfo()?.name || 'Tổng quan hệ thống kinh doanh';
    }
    if (this.authorization.context.isMerchantScope()) {
      return this.auth.merchantName() || 'Toàn bộ đơn vị kinh doanh';
    }
    return this.authorization.context.currentStoreName();
  });

  readonly currentScopeLabel = computed(() => {
    if (this.authorization.context.contextType() === 'GROUP') return 'Hệ thống kinh doanh';
    if (this.authorization.context.isMerchantScope()) return 'Toàn bộ đơn vị kinh doanh';
    return this.authorization.context.contextType() === 'STORE' ? 'Điểm kinh doanh' : 'Chưa xác minh phạm vi';
  });

  workspaceKey(choice: MerchantWorkspace): string {
    return workspaceCompositeKey(choice);
  }

  constructor() {
    // WC-03: tìm kiếm đích debounce + switchMap, kết quả cũ không ghi đè mới.
    this.targetSearch.pipe(
      debounceTime(300),
      switchMap((keyword) => {
        this.targetLoading.set(true);
        // Tìm cả Merchant lẫn Store qua workspace-targets, không chỉ danh
        // sách merchantChoices cũ (có thể đã thu hẹp theo đích đang chọn).
        const empty = { items: [] as WorkspaceTarget[], page: 0, size: 20, totalElements: 0 };
        // Actor cấp STORE gọi type=MERCHANT bị BE 403; chỉ gọi khi
        // allowedContextTypes cho phép, catchError từng nhánh để một
        // nhánh lỗi không làm mất danh sách nhánh còn lại.
        const allowed = this.authorization.context.workingContext()?.allowedContextTypes
          ?? (this.authorization.context.merchantViewAllowed() ? ['MERCHANT'] : []);
        return forkJoin({
          stores: this.authorization.workspaceTargets('STORE', keyword, 0, 20).pipe(catchError(() => of(empty))),
          merchants: allowed.includes('MERCHANT')
            ? this.authorization.workspaceTargets('MERCHANT', keyword, 0, 20).pipe(catchError(() => of(empty)))
            : of(empty),
        }).pipe(finalize(() => this.targetLoading.set(false)));
      }),
      takeUntilDestroyed(this.destroyRef),
    ).subscribe({
      next: (result) => {
        this.targetResults.set(result?.stores?.items ?? []);
        this.merchantTargetResults.set(result?.merchants?.items ?? []);
      },
      error: () => { this.targetResults.set([]); this.merchantTargetResults.set([]); },
    });
  }

  onQueryChange(value: string): void {
    this.query.set(value);
    // Kể cả keyword rỗng cũng tải trang đầu workspace-targets.
    this.targetSearch.next(value.trim());
  }

  chooseTarget(target: WorkspaceTarget): void {
    if (this.switching()) return;
    if (target.type === 'MERCHANT') {
      const merchantChoice = this.auth.merchantChoices().find((c) => c.merchantId === target.id);
      if (merchantChoice) { this.chooseMerchantScope(merchantChoice); return; }
      this.switching.set(true);
      this.error.set(null);
      this.authorization.activateWorkspace(target.id)
        .pipe(finalize(() => this.switching.set(false)), takeUntilDestroyed(this.destroyRef))
        .subscribe({
          next: (snapshot) => {
            if (!snapshot) { this.error.set('Quyền truy cập đã thay đổi hoặc không thể xác minh. Hãy chọn lại.'); return; }
            this.expanded.set(false);
            this.switched.emit();
            void this.router.navigateByUrl(this.authorization.landingRoute());
          },
          error: () => this.error.set('Không thể chuyển không gian làm việc. Vui lòng thử lại.'),
        });
      return;
    }
    if (target.type !== 'STORE') return;
    const choice = this.auth.merchantChoices().find((c) => c.merchantId === target.merchantId);
    if (choice) {
      this.chooseStore(choice, target.id);
      return;
    }
    if (!target.merchantId) return;
    this.switching.set(true);
    this.error.set(null);
    this.authorization.activateWorkspace(target.merchantId, target.id)
      .pipe(finalize(() => this.switching.set(false)), takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (snapshot) => {
          if (!snapshot) { this.error.set('Quyền truy cập đã thay đổi hoặc không thể xác minh. Hãy chọn lại.'); return; }
          this.expanded.set(false);
          this.switched.emit();
          void this.router.navigateByUrl(this.authorization.landingRoute());
        },
        error: () => this.error.set('Không thể chuyển không gian làm việc. Vui lòng thử lại.'),
      });
  }

  togglePanel(): void {
    if (this.isSingleFixedStore()) return;
    this.error.set(null);
    const next = !this.expanded();
    this.expanded.set(next);
    if (next) {
      // Mở dropdown là kích hoạt workspace-targets ngay, không chờ gõ.
      if (this.canSearchTargets()) this.targetSearch.next(this.query().trim());
      const currentKey = this.activeKey();
      if (currentKey) {
        this.expandedKeys.update((state) => ({ ...state, [currentKey]: true }));
      }
    }
  }

  isChoiceActive(choice: MerchantWorkspace): boolean {
    return this.activeKey() === workspaceCompositeKey(choice);
  }

  isChoiceMerchantScopeActive(choice: MerchantWorkspace): boolean {
    return this.isChoiceActive(choice) && this.authorization.context.isMerchantScope();
  }

  isStoreActive(choice: MerchantWorkspace, storeId: string): boolean {
    return this.isChoiceActive(choice) && this.authorization.context.currentStoreId() === storeId;
  }

  isNodeExpanded(choice: MerchantWorkspace): boolean {
    return !!this.expandedKeys()[workspaceCompositeKey(choice)];
  }

  storesFor(choice: MerchantWorkspace): ReadonlyArray<{ storeId: string; storeName: string }> {
    const key = workspaceCompositeKey(choice);
    if (key === this.activeKey()) {
      return this.authorization.context.stores();
    }
    return this.directoryByKey()[key]?.stores ?? [];
  }

  merchantViewAllowedFor(choice: MerchantWorkspace): boolean {
    const key = workspaceCompositeKey(choice);
    if (key === this.activeKey()) {
      return this.authorization.context.merchantViewAllowed();
    }
    const cached = this.directoryByKey()[key];
    return cached ? cached.merchantViewAllowed === true : false;
  }

  toggleMerchantStores(choice: MerchantWorkspace): void {
    const key = workspaceCompositeKey(choice);
    const currentlyExpanded = !!this.expandedKeys()[key];
    if (currentlyExpanded) {
      this.expandedKeys.update((state) => ({ ...state, [key]: false }));
      return;
    }

    this.expandedKeys.update((state) => ({ ...state, [key]: true }));
    if (key === this.activeKey() || this.directoryByKey()[key]) {
      return;
    }

    if (this.switching()) return;
    const reqGen = ++this.directoryRequestGen;
    this.loadingKey.set(key);
    this.error.set(null);

    this.authorization
      .directoryContext(choice.merchantId, {
        membershipId: choice.membershipId,
        membershipDomain: choice.membershipDomain ?? null,
      })
      .pipe(
        finalize(() => {
          if (reqGen === this.directoryRequestGen) {
            this.loadingKey.set(null);
          }
        }),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: (value) => {
          if (reqGen !== this.directoryRequestGen) return;
          // Stores rỗng là hợp lệ (Merchant chưa có điểm kinh doanh,
          // hoặc GROUP_OWNER xem từ cấp GROUP): không báo lỗi đỏ.
          // Chỉ chặn khi có dữ liệu store nhưng thuộc merchant khác.
          if (!Array.isArray(value.stores)
            || (value.stores.length > 0 && value.merchantId !== choice.merchantId)) {
            this.error.set('Không thể xác minh danh sách điểm kinh doanh.');
            return;
          }
          this.directoryByKey.update((current) => ({
            ...current,
            [key]: { ...value, merchantId: choice.merchantId, membershipId: choice.membershipId },
          }));
        },
        error: () => {
          if (reqGen !== this.directoryRequestGen) return;
          this.directoryByKey.update((current) => {
            const next = { ...current };
            delete next[key];
            return next;
          });
          this.error.set('Không thể tải danh sách điểm kinh doanh. Vui lòng thử lại.');
        },
      });
  }

  chooseMerchantScope(choice: MerchantWorkspace): void {
    if (this.switching()) return;
    if (this.isChoiceMerchantScopeActive(choice)) {
      this.expanded.set(false);
      return;
    }

    if (this.isChoiceActive(choice)) {
      if (!this.authorization.context.merchantViewAllowed()) return;
      this.activateTarget({ choice });
      return;
    }

    this.requestWorkspaceSwitch({ choice });
  }

  chooseStore(choice: MerchantWorkspace, storeId: string): void {
    if (this.switching()) return;
    if (this.isStoreActive(choice, storeId)) {
      this.expanded.set(false);
      return;
    }

    if (this.isChoiceActive(choice)) {
      if (this.authorization.context.stores().some(store => store.storeId === storeId)) {
        this.activateTarget({ choice, storeId });
      }
      return;
    }

    this.requestWorkspaceSwitch({ choice, storeId });
  }

  enterGroupWorkspace(): void {
    if (this.switching()) return;
    this.switching.set(true);
    this.error.set(null);
    // B01: chờ authoritative Group snapshot rồi mới navigate; không invalidate/navigate đua guard.
    this.authorization
      .activateGroupWorkspace()
      .pipe(
        finalize(() => this.switching.set(false)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: (snapshot) => {
          if (!snapshot) {
            this.error.set('Quyền truy cập đã thay đổi hoặc không thể xác minh. Hãy chọn lại.');
            return;
          }
          this.expanded.set(false);
          this.switched.emit();
          void this.router.navigateByUrl('/dashboard/workspace');
        },
        error: () => {
          this.error.set('Không thể chuyển không gian làm việc. Vui lòng thử lại.');
        },
      });
  }

  confirmSwitch(): void {
    const target = this.pending();
    if (!target || this.switching()) return;
    this.pending.set(null);
    this.activateTarget(target);
  }

  private activateTarget(target: PendingSwitch): void {
    this.switching.set(true);
    this.error.set(null);

    this.authorization
      .activateWorkspace(target.choice.merchantId, target.storeId, {
        membershipId: target.choice.membershipId,
        membershipDomain: target.choice.membershipDomain ?? null,
        storeId: target.choice.storeId ?? null,
      })
      .pipe(
        finalize(() => this.switching.set(false)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: (snapshot) => {
          if (!snapshot) {
            this.error.set('Quyền truy cập đã thay đổi hoặc không thể xác minh. Hãy chọn lại.');
            return;
          }
          this.expanded.set(false);
          this.switched.emit();
          void this.router.navigateByUrl(this.authorization.landingRoute());
        },
        error: () => {
          this.error.set('Không thể chuyển không gian làm việc. Vui lòng thử lại.');
        },
      });
  }

  private requestWorkspaceSwitch(target: PendingSwitch): void {
    // Luôn hiển thị hộp thoại xác nhận trước khi đổi Workspace khác để tránh mất dữ liệu đang nhập chưa lưu.
    this.pending.set(target);
  }
}
