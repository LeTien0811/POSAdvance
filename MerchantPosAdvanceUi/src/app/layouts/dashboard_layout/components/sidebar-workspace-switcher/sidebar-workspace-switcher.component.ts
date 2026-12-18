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
import { Subject, catchError, debounceTime, finalize, forkJoin, map, of, switchMap } from 'rxjs';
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

/** Node doanh nghiệp trong cây 3 tầng, hợp nhất merchantChoices và workspace-targets. */
export interface TreeMerchant {
  id: string;
  name: string;
  choice?: MerchantWorkspace;
  domain?: string | null;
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
  readonly targetError = signal<string | null>(null);
  readonly targetLoaded = signal(false);
  // Cây 3 tầng: trạng thái xổ/thu tách khỏi hành động chuyển workspace.
  readonly groupExpanded = signal(true);
  readonly expandedMerchantIds = signal<Record<string, boolean>>({});
  private readonly targetSearch = new Subject<string>();

  readonly isSearching = computed(() => this.query().trim().length > 0);

  /** Doanh nghiệp của cây: merchantChoices trước, bổ sung đích từ
      workspace-targets chưa có trong choices (GROUP_OWNER nhiều doanh nghiệp). */
  readonly treeMerchants = computed<TreeMerchant[]>(() => {
    const merchants: TreeMerchant[] = [];
    const seen = new Set<string>();
    for (const choice of this.auth.merchantChoices()) {
      if (seen.has(choice.merchantId)) continue;
      seen.add(choice.merchantId);
      merchants.push({
        id: choice.merchantId,
        name: choice.displayName,
        choice,
        domain: choice.membershipDomain ?? null,
      });
    }
    for (const target of this.merchantTargetResults()) {
      if (seen.has(target.id)) continue;
      seen.add(target.id);
      merchants.push({ id: target.id, name: target.name });
    }
    return merchants;
  });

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
        this.targetError.set(null);
        // Nhánh bỏ qua do allowedContextTypes: trang rỗng, failed=false,
        // không phải lỗi. Nhánh HTTP thật bị lỗi: giữ cờ failed=true để
        // hiện lỗi đỏ, không nuốt thành danh sách rỗng thành công.
        const branch = (type: 'MERCHANT' | 'STORE') =>
          this.authorization.workspaceTargets(type, keyword, 0, 20).pipe(
            map((page) => ({ page, failed: false })),
            catchError(() => of({ page: empty, failed: true })),
          );
        return forkJoin({
          stores: branch('STORE'),
          merchants: allowed.includes('MERCHANT')
            ? branch('MERCHANT')
            : of({ page: empty, failed: false }),
        }).pipe(finalize(() => this.targetLoading.set(false)));
      }),
      takeUntilDestroyed(this.destroyRef),
    ).subscribe({
      next: (result) => {
        this.targetLoaded.set(true);
        // Lỗi đỏ chỉ khi một nhánh HTTP thật thất bại; rỗng thành công
        // hiện trạng thái trống ở template (targetError vẫn null).
        this.targetError.set(
          result?.stores?.failed || result?.merchants?.failed
            ? 'Không thể tải danh sách không gian làm việc. Vui lòng thử lại.'
            : null,
        );
        this.targetResults.set(result?.stores?.page?.items ?? []);
        this.merchantTargetResults.set(result?.merchants?.page?.items ?? []);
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
      // Mở dropdown chỉ phát targetSearch rỗng ngoài effect, tuyệt đối
      // không gọi ensureLoaded/refresh (/views chỉ lúc khởi động, chọn
      // đích, reload modal) để tránh vòng lặp qua Signal.
      if (this.canSearchTargets()) this.targetSearch.next('');
      // Tự mở sẵn nhánh chứa workspace đang active.
      this.groupExpanded.set(true);
      const currentKey = this.activeKey();
      if (currentKey) {
        this.expandedKeys.update((state) => ({ ...state, [currentKey]: true }));
      }
      const activeMerchantId =
        this.authorization.context.workingContext()?.merchantId
        ?? this.auth.activeWorkspace()?.merchantId;
      if (activeMerchantId) {
        this.expandedMerchantIds.update((state) => ({ ...state, [activeMerchantId]: true }));
      }
    }
  }

  // ---- Cây 3 tầng Split-Action: chevron chỉ xổ/thu, tên mới chuyển. ----
  toggleGroupNode(event: Event): void {
    event.stopPropagation();
    this.groupExpanded.update((value) => !value);
  }

  toggleMerchantNode(event: Event, merchant: TreeMerchant): void {
    event.stopPropagation();
    const next = !this.isMerchantNodeExpanded(merchant);
    this.expandedMerchantIds.update((state) => ({ ...state, [merchant.id]: next }));
    if (merchant.choice) {
      const key = workspaceCompositeKey(merchant.choice);
      this.expandedKeys.update((state) => ({ ...state, [key]: next }));
    }
  }

  isMerchantNodeExpanded(merchant: TreeMerchant): boolean {
    return !!this.expandedMerchantIds()[merchant.id];
  }

  isGroupActive(): boolean {
    return this.authorization.context.contextType() === 'GROUP';
  }

  canAccessMerchantLevel(): boolean {
    const allowed = this.authorization.context.workingContext()?.allowedContextTypes;
    if (allowed) return allowed.includes('MERCHANT');
    return this.authorization.context.merchantViewAllowed();
  }

  isTreeMerchantActive(merchant: TreeMerchant): boolean {
    if (!this.authorization.context.isMerchantScope()) return false;
    const activeMerchantId =
      this.authorization.context.workingContext()?.merchantId
      ?? this.auth.activeWorkspace()?.merchantId;
    return activeMerchantId === merchant.id;
  }

  isTreeStoreActive(storeId: string): boolean {
    return this.authorization.context.currentStoreId() === storeId;
  }

  treeStores(merchant: TreeMerchant): ReadonlyArray<{ storeId: string; storeName: string }> {
    const stores = new Map<string, string>();
    if (merchant.choice) {
      for (const store of this.storesFor(merchant.choice)) stores.set(store.storeId, store.storeName);
    }
    for (const target of this.targetResults()) {
      if (target.merchantId === merchant.id && !stores.has(target.id)) {
        stores.set(target.id, target.name);
      }
    }
    return [...stores].map(([storeId, storeName]) => ({ storeId, storeName }));
  }

  chooseTreeMerchant(merchant: TreeMerchant): void {
    if (merchant.choice) {
      this.chooseMerchantScope(merchant.choice);
      return;
    }
    const target = this.merchantTargetResults().find((item) => item.id === merchant.id);
    if (target) this.chooseTarget(target);
  }

  chooseTreeStore(merchant: TreeMerchant, storeId: string): void {
    if (merchant.choice) {
      this.chooseStore(merchant.choice, storeId);
      return;
    }
    const target = this.targetResults().find((item) => item.id === storeId);
    if (target) this.chooseTarget(target);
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
    const fromTargets = this.targetResults()
      .filter((target) => target.merchantId === choice.merchantId)
      .map((target) => ({ storeId: target.id, storeName: target.name }));
    return fromTargets.length ? fromTargets : (this.directoryByKey()[key]?.stores ?? []);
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

    // Không gọi directoryContext (/views) khi mở node trong dropdown;
    // danh sách Store lấy từ workspace-targets đã tải.
    return;
  }
  chooseMerchantScope(choice: MerchantWorkspace): void {
    if (this.switching()) return;
    if (this.isChoiceMerchantScopeActive(choice)) {
      this.expanded.set(false);
      return;
    }

    if (this.isChoiceActive(choice)) {
      // Đang ở cấp GROUP, merchantViewAllowed có thể false nhưng bấm tên
      // doanh nghiệp vẫn phải chuyển nguyên tử xuống cấp MERCHANT.
      if (!this.authorization.context.merchantViewAllowed() && !this.canAccessMerchantLevel()) return;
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
      // Cấp GROUP có stores=[] trong ngữ cảnh hiện tại; đích lấy từ
      // workspace-targets và được backend xác minh nguyên tử khi chuyển.
      this.activateTarget({ choice, storeId });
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
