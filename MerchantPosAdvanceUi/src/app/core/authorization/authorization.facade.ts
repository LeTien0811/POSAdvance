import { AuthorizationInvalidationService } from './authorization-invalidation.service';
import { AuthzContextService } from './authz-context.service';
import { HttpContext, HttpHeaders } from '@angular/common/http';
import { SKIP_WORKSPACE_CONTEXT, WORKSPACE_CONTEXT_TARGET } from '../auth-http-context';
import { Injectable, computed, effect, inject, signal, untracked, DestroyRef } from '@angular/core';
import { Router } from '@angular/router';
import { ApiService } from '../services/systems/api.service';
import { AuthService, WorkspaceSelector } from '../services/merchants/auth.service';
import { MembershipDomain } from '../services/merchants/workspace-request-context.service';
import { StoreContextService } from '../services/merchants/store-context.service';
import { AuthorizationPolicy, WorkspaceAuthorization, WorkspaceTargetPage, WorkspaceViews, evaluatePolicy } from './authorization.model';
import {
  POS_ADVANCE_NAVIGATION,
  filterNavigation,
  buildQuickCommands,
  policyForRoute,
  NavItem,
} from '../../layouts/dashboard_layout/models/dashboard.navigation';
import {
  Observable,
  catchError,
  defaultIfEmpty,
  finalize,
  map,
  of,
  shareReplay,
  tap,
  timeout,
  Subscription,
  switchMap,
  filter,
  EMPTY,
} from 'rxjs';

@Injectable({ providedIn: 'root' })
export class AuthorizationFacade {
  private readonly api = inject(ApiService);
  private readonly authz = inject(AuthzContextService);
  private readonly auth = inject(AuthService);
  readonly context = inject(StoreContextService);
  private readonly snapshot = signal<WorkspaceAuthorization | null>(null);
  private readonly identity = signal('');
  readonly loading = signal(false);
  readonly errorMessage = signal<string | null>(null);
  private pending?: { key: string; identity: string; request: Observable<WorkspaceAuthorization | null> };
  private lastEffectIdentity = '';
  private lastEffectStoreId: string | null | undefined = undefined;
  // Không mở SSE /api/v1/authorization/changes (không tồn tại trên Core RC3); đồng bộ quyền bằng refresh định kỳ & sự kiện đổi ngữ cảnh.
  private generation = 0;
  private loadedAt = 0;
  private loadedKey = '';
  private restoredIdentity = '';
  private readonly router = inject(Router, { optional: true });
  /** One-shot tự vào Store duy nhất: chỉ thử một lần cho mỗi identity trong vòng đời tab. */
  private autoSelectSingleStoreTriedIdentity = '';
  /** B01: một coordinator duy nhất cho activation; effect chỉ là observer. */
  readonly activationState = signal<'idle' | 'activating' | 'failed'>('idle');
  private activatingKey = '';
  private activationSequence = 0;
  private activatingIdentity = '';
  private activatingRequest?: Observable<WorkspaceAuthorization | null>;
  /** Định danh ngữ cảnh hiện hành bao gồm email, merchantId, membershipDomain và membershipId. */
  private readonly contextIdentity = computed(() => {
    const sessionId = this.auth.sessionIdentity();
    if (!sessionId) return '';
    // Khóa gồm identity + Group/Merchant/domain/membership; Store tách ở ensureLoaded key.
    return this.auth.workspaceContextKey?.() || sessionId;
  });
  readonly hasContext = computed(
    () =>
      !!this.snapshot() &&
      this.identity() === this.contextIdentity() &&
      this.snapshot()!.storeId === this.context.currentStoreId(),
  );
  readonly ready = computed(
    () =>
      !!this.snapshot() &&
      this.identity() === this.contextIdentity() &&
      this.snapshot()!.storeId === this.context.currentStoreId(),
  );
  readonly isOwner = computed(() => this.ready() && !!this.snapshot()?.owner);

  readonly membershipId = computed(() =>
    this.ready() ? (this.snapshot()?.membershipId ?? '') : '',
  );

  readonly membershipDomain = computed(() =>
    this.ready() ? (this.snapshot()?.membershipDomain ?? null) : null,
  );

  readonly subjectId = computed(() =>
    this.ready() ? (this.snapshot()?.subjectId ?? '') : '',
  );

  readonly merchantId = computed(() => (this.ready() ? (this.snapshot()?.merchantId ?? '') : ''));

  readonly membershipType = computed(() =>
    this.ready() ? (this.snapshot()?.membershipType ?? '') : '',
  );
  readonly membershipScope = computed(() =>
    this.ready() ? (this.snapshot()?.membershipScope ?? '') : '',
  );

  readonly merchantViewAllowed = computed(
    () => this.ready() && !!this.snapshot()?.merchantViewAllowed,
  );

  readonly groupViewAllowed = computed(
    () => this.ready() && !!this.snapshot()?.groupViewAllowed,
  );

  readonly roles = computed(() =>
    this.ready() ? new Set(this.snapshot()?.roles ?? []) : new Set<string>(),
  );

  readonly permissionCodes = computed(() =>
    this.ready()
      ? new Set(this.snapshot()?.permissions.map((p) => p.code) ?? [])
      : new Set<string>(),
  );

  private readonly viewIds = computed<readonly string[]>(() =>
    this.ready() ? (this.snapshot()?.viewIds ?? []) : [],
  );
  private readonly viewActions = computed<Readonly<Record<string, readonly string[]>>>(() =>
    this.ready() ? (this.snapshot()?.viewActions ?? {}) : {},
  );

  readonly personaLabel = computed(() => {
    if (!this.ready()) return 'Đang xác minh quyền';
    if (this.membershipType() === 'GROUP_OWNER') return 'Chủ hệ thống kinh doanh';
    return this.isOwner() ? 'Chủ Merchant' : 'Nhân viên';
  });

  /** Xác định phiên hiện tại có ít nhất một view vận hành/tổng quan (ngoài GROUP_WORKSPACE thuần) hay không. */
  private readonly hasWorkspaceAccess = computed(() => {
    if (!this.ready()) return false;
    const viewIds = this.snapshot()?.viewIds ?? [];
    if (viewIds.length === 0) return false;
    return (
      viewIds.some((id) => id !== 'GROUP_WORKSPACE') ||
      this.permissionCodes().size > 0 ||
      (viewIds.includes('GROUP_WORKSPACE') && this.groupViewAllowed())
    );
  });

  readonly visibleNavigation = computed(() => {
    if (!this.hasWorkspaceAccess()) return [];
    return filterNavigation(POS_ADVANCE_NAVIGATION, (policy) => this.canAccess(policy));
  });

  readonly commands = computed(() => buildQuickCommands(this.visibleNavigation()));

  readonly landingRoute = computed(() => {
    if (!this.ready()) {
      return '/forbidden';
    }

    const viewIds = this.snapshot()?.viewIds ?? [];
    if (viewIds.length === 0) {
      return '/forbidden';
    }

    if (!this.hasWorkspaceAccess()) {
      return this.hasView('GROUP_WORKSPACE') ? '/dashboard/workspace' : '/forbidden';
    }

    const contextType = this.context.contextType();
    if (this.canAccess(policyForRoute('/dashboard/workspace', contextType))) {
      return '/dashboard/workspace';
    }

    return this.commands()[0]?.route ?? (this.hasView('GROUP_WORKSPACE') ? '/dashboard/workspace' : '/forbidden');
  });

  hasView(viewId: string): boolean {
    return this.authz.hasView(viewId);
  }

  canViewAction(viewId: string, action: string): boolean {
    return this.authz.canViewAction(viewId, action);
  }

  constructor() {
    // WC-04: đăng ký nguồn tín hiệu cho AuthzContextService (helper
    // dùng chung Sidebar/Guard/Directive), tránh vòng phụ thuộc DI.
    this.authz.bind({
      ready: this.ready,
      codes: this.permissionCodes,
      viewIds: this.viewIds,
      viewActions: this.viewActions,
      owner: this.isOwner,
      groupViewAllowed: this.groupViewAllowed,
      merchantViewAllowed: this.merchantViewAllowed,
    });
    let subscription: Subscription | undefined;
    effect(() => {
      const identity = this.contextIdentity();
      const storeId = this.context.currentStoreId();
      untracked(() => {
        // WC-03 UAT: effect không phát lại ensureLoaded cho cùng
        // identity+store; applyAuthorization ghi state không tự kích
        // hoạt vòng lặp gọi /authorization/views.
        if (identity && identity === this.lastEffectIdentity && storeId === this.lastEffectStoreId) return;
        this.lastEffectIdentity = identity;
        this.lastEffectStoreId = storeId;
        if (!identity) {
          this.invalidate();
          this.context.reset();
          subscription?.unsubscribe();
          return;
        }
        // B01: activation đang chạy là orchestrator duy nhất; effect không
        // invalidate/reset/phát request thứ hai cho cùng lần chuyển context.
        if (this.activationState() === 'activating') {
          if (this.activatingIdentity === identity) return;
          // Retire verified state without erasing the new authoritative request selector.
          this.invalidate();
          this.context.reset(false);
        }
        if (this.identity() && this.identity() !== identity) {
          this.invalidate();
          this.context.reset(false);
        }
        subscription?.unsubscribe();
        subscription = this.ensureLoaded().subscribe();
      });
    });
    const denied = inject(AuthorizationInvalidationService).denied.subscribe((status) => {
      if (status !== 401) return;
      this.invalidate();
      this.context.reset();
    });
    const interval = setInterval(() => {
      if (this.auth.sessionIdentity()) this.refresh().subscribe();
    }, 60000);
    inject(DestroyRef).onDestroy(() => {
      clearInterval(interval);
      subscription?.unsubscribe();
      denied.unsubscribe();
    });
  }
  can(code: string): boolean {
    return this.authz.can(code);
  }
  canAny(codes: readonly string[]): boolean {
    return this.authz.canAny(codes);
  }
  canAll(codes: readonly string[]): boolean {
    return this.authz.canAll(codes);
  }
  canAvailable(code: string): boolean {
    return this.can(code);
  }
  hasRole(code: string): boolean {
    return this.ready() && this.roles().has(code);
  }
  hasAnyRole(codes: readonly string[]): boolean {
    return this.ready() && codes.some((code) => this.roles().has(code));
  }
  getStorePermissions(storeId: string): string[] {
    if (!this.ready() || !storeId || this.snapshot()?.storeId !== storeId) {
      return [];
    }

    return Array.from(this.permissionCodes());
  }
  canAtStore(permission: string, storeId?: string | null): boolean {
    return !!storeId && this.getStorePermissions(storeId).includes(permission);
  }
  canAnyAtStore(permissions: readonly string[], storeId?: string | null): boolean {
    if (!storeId) return false;

    const storePermissions = new Set(this.getStorePermissions(storeId));

    return permissions.some((permission) => storePermissions.has(permission));
  }
  hasStoreAccess(storeId?: string | null): boolean {
    if (!this.ready() || !storeId) {
      return false;
    }

    return this.context.stores().some((store) => store.storeId === storeId);
  }
  canAccess(policy: AuthorizationPolicy): boolean {
    return this.authz.canAccess(policy);
  }

  invalidate(retireActivation = true): void {
    this.generation++;
    this.snapshot.set(null);
    this.identity.set('');
    this.loadedAt = 0;
    this.loadedKey = '';
    this.pending = undefined;
    this.loading.set(false);
    // External invalidation also retires an in-flight activation.
    // Bước verified của chính activation và ensureLoaded nội bộ gọi
    // invalidate(false): nếu retire tại đây, sequence tăng và snapshot
    // đích bị lọc mất, switcher không nhận kết quả để navigate.
    if (retireActivation && this.activatingRequest) {
      this.finishActivation(this.activationSequence, null);
      this.activationSequence++;
    }
  }
  refresh() {
    // Background refresh không được invalidate activation do người dùng khởi tạo.
    if (this.activationState() === 'activating') return of(this.snapshot());
    this.loadedAt = 0;
    this.loadedKey = '';
    return this.ensureLoaded(undefined, { force: true });
  }
  /** View vận hành nghiệp vụ công bố actions được Backend AuthorizationApi kiểm chứng theo phạm vi. */
  private static readonly OPERATIONAL_VIEW_IDS = new Set<string>([
    'CATEGORIES',
    'PRODUCTS',
    'PRICING',
    'POS',
    'ORDERS',
    'SALES_RETURNS',
    'INVENTORY',
    'STOCK',
    'CUSTOMERS',
    'SUPPLIERS',
    'STORES',
    'STAFF',
    'ROLES',
    'FINANCE',
    'CASH_SHIFTS',
    'ACCOUNTING',
    'POLICIES',
    'KPI',
    'MERCHANT_SETTINGS',
    'WORKSPACE_OPS',
  ]);

  /** Chuyển đổi phản hồi chuẩn từ GET /api/v1/authorization/views sang snapshot nội bộ (không tự bịa quyền). */
  private mapViewsToAuthorization(views: WorkspaceViews): WorkspaceAuthorization {
    const viewIds = Array.isArray(views.views) ? views.views.map((view) => view.id) : [];
    const viewActions: Record<string, readonly string[]> = {};
    const verifiedActions = new Set<string>();
    if (Array.isArray(views.views)) {
      for (const view of views.views) {
        const actions = Array.isArray(view.actions) ? view.actions : [];
        viewActions[view.id] = actions;
        if (AuthorizationFacade.OPERATIONAL_VIEW_IDS.has(view.id)) {
          for (const action of actions) {
            if (action) verifiedActions.add(action);
          }
        }
      }
    }
    const availablePermissions = Array.from(verifiedActions);
    const permissions = availablePermissions.map((code) => ({
      code,
      resource: 'VIEW',
      action: code,
    }));
    return {
      ...views,
      merchantId: views.merchantId ?? '',
      storeId: views.storeId ?? null,
      groupId: views.groupId ?? null,
      membershipDomain: views.membershipDomain ?? null,
      subjectId: views.subjectId ?? null,
      permissions,
      availablePermissions,
      roles: views.workingContext?.roleCodes ?? [],
      workingContext: views.workingContext ?? null,
      viewIds,
      viewActions,
    };
  }

  /**
   * Kiểm tra xem phản hồi Backend có hợp lệ cho bước khởi tạo Store Context lần đầu hay không.
   * Chỉ cho phép khi client chưa chọn Store, Backend xác nhận phạm vi STORE cố định với đúng 1 Store hợp lệ.
   */
  private isValidInitialStoreResolution(
    requestedStoreId: string | null,
    actualStoreId: string | null,
    membershipScope: string,
    merchantViewAllowed: boolean,
    stores: readonly { storeId: string }[],
    expectedWorkspaceStoreId: string | null,
  ): boolean {
    if (requestedStoreId !== null || actualStoreId === null) {
      return false;
    }
    return (
      membershipScope === 'STORE' &&
      merchantViewAllowed === false &&
      Array.isArray(stores) &&
      stores.length === 1 &&
      stores[0]?.storeId === actualStoreId &&
      (!expectedWorkspaceStoreId || expectedWorkspaceStoreId === actualStoreId)
    );
  }

  /** Directory lookup never activates the returned permissions. */
  directoryContext(
    merchantId: string,
    selector?: { membershipId?: string | null; membershipDomain?: MembershipDomain | null },
  ): Observable<WorkspaceAuthorization> {
    const choice = this.auth.merchantChoices?.().find(
      (workspace) =>
        workspace.merchantId === merchantId &&
        (!selector?.membershipId || workspace.membershipId === selector.membershipId) &&
        (!selector?.membershipDomain ||
          (workspace.membershipDomain ?? null) === selector.membershipDomain),
    );
    let headers = new HttpHeaders({ 'X-Merchant-Id': merchantId });
    const domain = selector?.membershipDomain ?? choice?.membershipDomain ?? null;
    const membershipId = selector?.membershipId ?? choice?.membershipId ?? null;
    if (domain) {
      headers = headers.set('X-Membership-Domain', domain);
    }
    if (membershipId) {
      headers = headers.set('X-Membership-Id', membershipId);
    }
    return this.api
      .get<WorkspaceViews>('/api/v1/authorization/views', {}, headers)
      .pipe(map((views) => this.mapViewsToAuthorization(views)));
  }

  private beginActivation(targetKey: string): number {
    const sequence = ++this.activationSequence;
    this.activatingRequest = undefined;
    this.activatingIdentity = '';
    this.activatingKey = targetKey;
    this.activationState.set('activating');
    return sequence;
  }

  private finishActivation(sequence: number, snapshot: WorkspaceAuthorization | null): void {
    if (sequence !== this.activationSequence || this.activationState() !== 'activating') return;
    this.activatingRequest = undefined;
    this.activatingIdentity = '';
    this.activatingKey = '';
    this.activationState.set(snapshot ? 'idle' : 'failed');
  }

  private trackActivation(
    sequence: number,
    source: Observable<WorkspaceAuthorization | null>,
  ): Observable<WorkspaceAuthorization | null> {
    const identity = this.contextIdentity();
    this.activatingIdentity = identity;
    const request = source.pipe(
      // Lưới an toàn: activation không bao giờ được kẹt vô hạn (switcher
      // khóa switching=true tới khi stream kết thúc). Quá hạn thì kết
      // thúc như thất bại để UI tương tác lại được và người dùng thử lại.
      timeout({ first: 30000 }),
      catchError(() => of(null)),
      // Đánh giá tính hợp lệ TRƯỚC finishActivation: finish xóa
      // activatingIdentity, nếu filter chạy sau tap thì mọi snapshot
      // đều bị nuốt và switcher không nhận kết quả để navigate.
      // Activation tự đổi identity khi chọn Merchant/Group mới
      // (workspaceContextKey gồm merchantId/domain/membership):
      // đối chiếu identity đích đã cập nhật trong bước verified,
      // không dùng identity cũ lúc bắt đầu.
      map(snapshot => ({
        snapshot,
        valid: sequence === this.activationSequence &&
          this.activatingIdentity === this.contextIdentity() &&
          (!snapshot || (this.ready() && this.snapshot() === snapshot)),
      })),
      tap(({ snapshot }) => this.finishActivation(sequence, snapshot)),
      // A superseded or invalidated source may complete without emitting.
      finalize(() => this.finishActivation(sequence, null)),
      shareReplay({ bufferSize: 1, refCount: false }),
      // Do not replay an obsolete activation to a later subscriber.
      filter(({ valid }) => valid),
      map(({ snapshot }) => snapshot),
    );
    this.activatingRequest = request;
    return request;
  }

  activateWorkspace(
    merchantId: string,
    storeId?: string,
    selector?: Omit<WorkspaceSelector, 'merchantId'>,
  ): Observable<WorkspaceAuthorization | null> {
    const targetKey = `MERCHANT:${merchantId}:${selector?.membershipDomain ?? ''}:${selector?.membershipId ?? ''}:${storeId ?? ''}`;
    if (this.activationState() === 'activating' && this.activatingKey === targetKey &&
      this.activatingIdentity === this.contextIdentity() && this.activatingRequest) {
      return this.activatingRequest;
    }
    const sequence = this.beginActivation(targetKey);
    // WC-03: đích trong cùng nhánh hiện tại phải kiểm chứng 200 trước khi
    // ghi state; đổi sang membership Merchant khác giữ luồng activation cũ.
    const sameBranch = merchantId === (this.auth.activeMerchantId() ?? '')
      || !!this.auth.groupInfo?.() || !!this.auth.groupWorkspace?.();
    if (sameBranch) {
      const verifyType = storeId ? 'STORE' : 'MERCHANT';
      const verifyId = storeId ?? merchantId;
      const identityAtVerify = this.contextIdentity();
      return this.trackActivation(sequence, this.verifyContextTarget(verifyType, verifyId).pipe(
        // Identity đổi trong lúc verify (đăng xuất/đổi tài khoản): hủy
        // activation, không ghi state đích cho phiên mới.
        switchMap((ok) => ok && this.contextIdentity() === identityAtVerify
          ? this.activateWorkspaceVerified(merchantId, storeId, selector, sequence) : of(null)),
      ));
    }
    return this.trackActivation(sequence, this.activateWorkspaceVerified(merchantId, storeId, selector, sequence));
  }

  private activateWorkspaceVerified(
    merchantId: string,
    storeId: string | undefined,
    selector: Omit<WorkspaceSelector, 'merchantId'> | undefined,
    sequence: number,
  ): Observable<WorkspaceAuthorization | null> {
    this.auth.workspace?.invalidateRequests?.();
    this.invalidate(false);
    this.context.reset();
    const selected =
      selector && this.auth.selectWorkspace
        ? this.auth.selectWorkspace({ merchantId, ...selector })
        : this.auth.selectMerchant(merchantId);
    if (!selected) {
      this.finishActivation(sequence, null);
      return of(null);
    }
    // Identity đích sau khi chọn Merchant: effect/guard đối chiếu
    // activatingIdentity để không invalidate activation đang chạy.
    this.activatingIdentity = this.contextIdentity();
    this.restoredIdentity = this.contextIdentity();
    this.context.persistSelectedStore(storeId ?? null);
    // Đích Merchant truyền null tường minh: ensureLoaded(undefined) là
    // tín hiệu "join activation đang chạy" của guard/effect, nên gọi
    // undefined tại đây (sau verify bất đồng bộ, activatingRequest đã
    // được gán) sẽ trả về chính activation đang chờ kết quả này —
    // vòng tự tham chiếu khiến switcher kẹt switching=true, UI đơ ở
    // trạng thái đang xác minh và nút WorkingContext không phản hồi.
    return this.ensureLoaded(storeId ?? null);
  }

  /** Group là context hạng nhất: load authoritative Group snapshot rồi mới navigate. */
  activateGroupWorkspace(): Observable<WorkspaceAuthorization | null> {
    const groupId = this.auth.groupWorkspace?.()?.id ?? this.auth.groupInfo?.()?.id ?? '';
    const targetKey = `GROUP:${groupId}`;
    if (this.activationState() === 'activating' && this.activatingKey === targetKey &&
      this.activatingIdentity === this.contextIdentity() && this.activatingRequest) {
      return this.activatingRequest;
    }
    const sequence = this.beginActivation(targetKey);
    if (groupId) {
      const identityAtVerify = this.contextIdentity();
      return this.trackActivation(sequence, this.verifyContextTarget('GROUP', groupId).pipe(
        switchMap((ok) => ok && this.contextIdentity() === identityAtVerify
          ? this.activateGroupVerified(sequence) : of(null)),
      ));
    }
    return this.trackActivation(sequence, this.activateGroupVerified(sequence));
  }

  private activateGroupVerified(_sequence: number): Observable<WorkspaceAuthorization | null> {
    this.auth.enterGroupSpace();
    this.activatingIdentity = this.contextIdentity();
    this.invalidate(false);
    this.context.reset();
    this.restoredIdentity = this.contextIdentity();
    return this.ensureLoaded(null);
  }

  /** WC-03: kiểm chứng đích bằng header riêng, chưa ghi state tab. */
  verifyContextTarget(type: string, id: string): Observable<boolean> {
    const headers = new HttpHeaders({ 'X-Context-Type': type, 'X-Context-Id': id });
    const context = new HttpContext().set(WORKSPACE_CONTEXT_TARGET, { type, id });
    return this.api.get<WorkspaceViews>('/api/v1/authorization/views', {}, headers, { context }).pipe(
      map((views) => {
        const wc = views?.workingContext;
        if (!wc) return true;
        const actualId = wc.contextType === 'GROUP' ? wc.groupId
          : wc.contextType === 'MERCHANT' ? wc.merchantId : wc.storeId;
        return wc.contextType === type && actualId === id;
      }),
      catchError(() => of(false)),
    );
  }

  /** WC-03: tải lại ngữ cảnh gốc từ modal, bỏ header cũ và lựa chọn đã lưu. */
  reloadWorkspaceContext(): Observable<WorkspaceAuthorization | null> {
    // Modal reload không bao giờ tự đẩy vào Store, kể cả lần nạp sau.
    this.autoSelectSingleStoreTriedIdentity = this.contextIdentity();
    this.context.clearSavedScope();
    this.auth.workspace?.setContext?.(null, null);
    this.invalidate();
    return this.ensureLoaded(null, { skipWorkspaceContext: true, skipAutoSelectSingleStore: true });
  }

  /** WC-03: đích chuyển workspace từ backend, chỉ MERCHANT/STORE. */
  workspaceTargets(type: 'MERCHANT' | 'STORE', keyword: string, page = 0, size = 20): Observable<WorkspaceTargetPage> {
    return this.api.get<WorkspaceTargetPage>('/api/v1/authorization/views/workspace-targets',
      { type, keyword, page, size });
  }

  private isLandingUrl(): boolean {
    const raw = this.router?.url ?? (typeof window !== 'undefined' ? window.location.pathname : '/');
    const path = raw.split(/[?#]/)[0].replace(/\/+$/, '') || '/';
    return path === '/' || path === '/dashboard' || path === '/dashboard/workspace';
  }

  /**
   * Lần đầu tải tab, chưa có ngữ cảnh lưu, đang ở landing và chỉ có đúng
   * một Store ACTIVE thì tự chuyển nguyên tử vào Store đó. Mọi trường hợp
   * còn lại giữ nguyên ngữ cảnh mặc định, không báo lỗi gián đoạn.
   */
  private maybeAutoSelectSingleStore(
    snapshot: WorkspaceAuthorization,
    identity: string,
    hadSavedContextInTab: boolean,
    skipAutoSelectSingleStore: boolean,
  ): void {
    if (this.autoSelectSingleStoreTriedIdentity === identity) return;
    this.autoSelectSingleStoreTriedIdentity = identity;
    const wc = snapshot.workingContext;
    if (skipAutoSelectSingleStore || hadSavedContextInTab || !this.isLandingUrl()
      || !wc || wc.contextType === 'STORE'
      || !(wc.allowedContextTypes ?? []).includes('STORE')) return;
    this.workspaceTargets('STORE', '', 0, 2).pipe(
      catchError(() => EMPTY),
    ).subscribe((page) => {
      const target = page?.totalElements === 1 ? page.items?.[0] : undefined;
      if (!target?.id || !target.merchantId) return;
      // Người dùng có thể đã rời landing hoặc tự chọn cấp khác trong lúc chờ.
      if (!this.isLandingUrl() || this.context.contextType() === 'STORE'
        || this.context.contextType() !== wc.contextType
        || identity !== this.contextIdentity()) return;
      const choice = this.auth.merchantChoices?.().find((c) => c.merchantId === target.merchantId);
      this.activateWorkspace(target.merchantId, target.id, choice ? {
        membershipId: choice.membershipId,
        membershipDomain: choice.membershipDomain ?? null,
        storeId: choice.storeId ?? null,
      } : undefined).pipe(
        defaultIfEmpty(null),
        catchError(() => of(null)),
      ).subscribe(() => {
        if (this.context.contextType() === 'STORE' && this.isLandingUrl()) {
          void this.router?.navigateByUrl(this.landingRoute(), { replaceUrl: true });
        }
      });
    });
  }

  ensureLoaded(requestedStoreId?: string | null, options?: { skipWorkspaceContext?: boolean; force?: boolean; skipAutoSelectSingleStore?: boolean }): Observable<WorkspaceAuthorization | null> {
    const identity = this.contextIdentity();
    if (!identity) return of(null);
    // Route guards/default consumers must await the selected target, not start
    // a competing load for the transient Store=null during activation.
    if (requestedStoreId === undefined && this.activationState() === 'activating' &&
      this.activatingIdentity === identity && this.activatingRequest) {
      return this.activatingRequest;
    }
    const merchantId = this.auth.activeMerchantId() ?? '';
    const expectedGroupId = this.auth.groupInfo?.()?.id ?? this.auth.groupWorkspace?.()?.id ?? null;
    // Authentication alone is not an organization selection. Pure Group is an
    // explicit exception only when an authoritative Group identity is available.
    if (!merchantId && !expectedGroupId) {
      if (this.pending || this.snapshot()) this.invalidate(false);
      this.context.reset();
      return of(null);
    }
    if (this.context.merchantId() && this.context.merchantId() !== this.auth.activeMerchantId()) {
      this.invalidate(false);
      this.context.reset(false);
    }
    // /me or explicit selection can supply a fixed Store before the first views
    // response. Send that selector rather than falling back to Merchant scope.
    const storeId = requestedStoreId !== undefined
      ? requestedStoreId
      : this.auth.workspace?.storeId?.() ??
      this.context.currentStoreId() ??
      this.context.preferredStoreId();

    const expectedDomain =
      this.auth.workspace?.membershipDomain?.() ??
      this.auth.activeWorkspace?.()?.membershipDomain ??
      null;
    const expectedMembershipId =
      this.auth.workspace?.membershipId?.() ??
      this.auth.activeWorkspace?.()?.membershipId ??
      null;
    const expectedWorkspaceStoreId = this.auth.activeWorkspace?.()?.storeId ?? null;
    // Chụp trước khi applyAuthorization ghi sessionStorage: tab mới chưa
    // có ngữ cảnh lưu mới đủ điều kiện tự vào Store duy nhất.
    const hadSavedContextInTab = this.context.hasSavedContextInTab();
    // Đích GROUP (lựa chọn đã lưu theo tab hoặc Group thuần): backend
    // trả merchantId null dù activeMerchantId còn giữ Merchant con cũ
    // (F5 sau khi lên GROUP). Kỳ vọng merchant rỗng và không gửi
    // selector Merchant, nếu không validation tự loại snapshot hợp lệ
    // thành INVALID_AUTHORIZATION_CONTEXT và views không hoạt động.
    const savedKindForTarget = this.context.savedScopeKind?.() ?? null;
    const savedContextForTarget = this.context.savedContext?.() ?? null;
    const groupTarget = !options?.skipWorkspaceContext && !storeId
      && ((savedKindForTarget === 'GROUP'
        && (!!expectedGroupId || savedContextForTarget?.type === 'GROUP'))
        || (!merchantId && !!expectedGroupId));
    const expectedMerchantIdForViews = groupTarget ? '' : merchantId;
    const key = `${identity}:${groupTarget ? 'GROUP' : merchantId}:${storeId ?? ''}`;
    // WC-03 UAT: một request in-flight duy nhất cho cùng identity,
    // shareReplay ở dưới; caller khác (guard/effect/landing) dùng
    // chung thay vì bắn thêm /authorization/views.
    if (!options?.force && this.pending?.key === key) return this.pending.request;
    // Snapshot đã resolve cho đúng identity+merchant thì dùng cache,
    // chỉ tải lại khi force (refresh) hoặc đổi store thật. Trường hợp
    // store đã lưu không còn trong danh sách (snapshot.storeId=null,
    // stores rỗng hợp lệ ở cấp GROUP) cũng là đã resolve, không lặp.
    const cached = this.snapshot();
    if (!options?.force && cached && this.identity() === identity
      && (cached.merchantId ?? '') === expectedMerchantIdForViews
      && (requestedStoreId === undefined
        ? cached.storeId === this.context.currentStoreId()
          || (cached.storeId === null && !cached.stores.some((s) => s.storeId === storeId))
        : requestedStoreId === cached.storeId
          || (cached.storeId === null && requestedStoreId !== null
            && !cached.stores.some((s) => s.storeId === requestedStoreId)))) {
      return of(cached);
    }
    if (this.loadedKey && this.loadedKey !== key) {
      this.snapshot.set(null);
      this.loadedAt = 0;
    }
    const generation = ++this.generation;
    this.loading.set(true);
    this.errorMessage.set(null);
    const params = storeId ? { storeId } : {};
    // Header selector tường minh theo target, không phụ thuộc ambient interceptor state.
    let headers = new HttpHeaders();
    if (merchantId && !groupTarget) {
      headers = headers.set('X-Merchant-Id', merchantId);
      if (expectedDomain) headers = headers.set('X-Membership-Domain', expectedDomain);
      if (expectedMembershipId) headers = headers.set('X-Membership-Id', expectedMembershipId);
      if (storeId) headers = headers.set('X-Store-Id', storeId);
    }
    // WC-03 F5: nạp X-Context-Type/Id từ lựa chọn đã lưu theo tab trước
    // request đầu tiên, tránh backend mặc định membershipScope gốc (GROUP)
    // rồi scopeMode nhảy ngược cấp. Id Group/Merchant lấy từ phiên, Store
    // từ lựa chọn đã lưu; thiếu id thì không gửi nửa vời.
    if (!options?.skipWorkspaceContext) {
      const savedKind = this.context.savedScopeKind();
      const savedContext = this.context.savedContext();
      if (storeId) this.auth.workspace?.setContext?.('STORE', storeId);
      else if (savedKind === 'GROUP' && (expectedGroupId || savedContext?.type === 'GROUP'))
        this.auth.workspace?.setContext?.('GROUP', expectedGroupId ?? savedContext!.id);
      else if (savedKind === 'MERCHANT' && (merchantId || savedContext?.type === 'MERCHANT'))
        this.auth.workspace?.setContext?.('MERCHANT', merchantId || savedContext!.id);
      else if (!merchantId && expectedGroupId) this.auth.workspace?.setContext?.('GROUP', expectedGroupId);
    }
    const httpContext = options?.skipWorkspaceContext ? new HttpContext().set(SKIP_WORKSPACE_CONTEXT, true) : undefined;
    const validated: Observable<WorkspaceAuthorization> = this.api.get<WorkspaceViews>('/api/v1/authorization/views', params, headers, { context: httpContext }).pipe(
      timeout(10000),
      filter<WorkspaceViews>(() => generation === this.generation && identity === this.contextIdentity()),
      map((visibility): WorkspaceAuthorization => {
        const expectedMerchantId = expectedMerchantIdForViews;
        const actualMerchantId = visibility?.merchantId ?? '';
        const actualStoreId = visibility?.storeId ?? null;
        const domainMatches =
          !expectedDomain || visibility?.membershipDomain === expectedDomain;
        const membershipMatches =
          !expectedMembershipId || visibility?.membershipId === expectedMembershipId;
        const storeMatches =
          actualStoreId === storeId ||
          this.isValidInitialStoreResolution(
            storeId,
            actualStoreId,
            visibility?.membershipScope ?? '',
            visibility?.merchantViewAllowed === true,
            visibility?.stores ?? [],
            expectedWorkspaceStoreId,
          );
        if (
          !visibility ||
          actualMerchantId !== expectedMerchantId ||
          !domainMatches ||
          !membershipMatches ||
          // Pure Group: thiếu groupId là invalid, không fail-open.
          (expectedGroupId && visibility?.groupId !== expectedGroupId) ||
          !storeMatches ||
          !Array.isArray(visibility.views) ||
          !Array.isArray(visibility.stores) ||
          (actualStoreId !== null && !visibility.stores.some(s => s.storeId === actualStoreId))
        ) {
          throw new Error('INVALID_AUTHORIZATION_CONTEXT');
        }
        return this.mapViewsToAuthorization(visibility);
      }),
      timeout(15000),
      tap((snapshot) => {
        if (
          generation !== this.generation ||
          identity !== this.contextIdentity()
        )
          return;
        const storeMatches =
          snapshot.storeId === storeId ||
          this.isValidInitialStoreResolution(
            storeId,
            snapshot.storeId,
            snapshot.membershipScope,
            snapshot.merchantViewAllowed,
            snapshot.stores,
            expectedWorkspaceStoreId,
          );
        const domainMatches =
          !expectedDomain || snapshot.membershipDomain === expectedDomain;
        const membershipMatches =
          !expectedMembershipId || snapshot.membershipId === expectedMembershipId;
        if (
          !snapshot ||
          !snapshot.membershipType ||
          (snapshot.merchantId ?? '') !== expectedMerchantIdForViews ||
          !domainMatches ||
          !membershipMatches ||
          !storeMatches ||
          typeof snapshot.owner !== 'boolean' ||
          typeof snapshot.merchantViewAllowed !== 'boolean' ||
          typeof snapshot.groupViewAllowed !== 'boolean' ||
          !['MERCHANT', 'STORE', 'GROUP'].includes(snapshot.membershipScope) ||
          !Array.isArray(snapshot.stores) ||
          !Array.isArray(snapshot.roles) ||
          !snapshot.roles.every((role) => typeof role === 'string') ||
          !Array.isArray(snapshot.permissions) ||
          !snapshot.permissions.every(
            (permission) =>
              permission &&
              typeof permission.code === 'string' &&
              typeof permission.resource === 'string' &&
              typeof permission.action === 'string',
          )
        ) {
          throw new Error('INVALID_AUTHORIZATION_CONTEXT');
        }

        const resolvedKey = `${identity}:${groupTarget ? 'GROUP' : merchantId}:${snapshot.storeId ?? ''}`;
        this.snapshot.set(snapshot);
        this.identity.set(identity);
        this.loadedAt = Date.now();
        this.loadedKey = resolvedKey;
        this.context.applyAuthorization(snapshot);
        this.auth.workspace?.syncResolvedStore?.(snapshot.storeId);
        this.loading.set(false);
        if (this.restoredIdentity !== identity) {
          this.restoredIdentity = identity;
          if (snapshot.storeId === null) {
            const preferred = this.context.preferredStoreId();
            if (preferred && snapshot.stores.some((s) => s.storeId === preferred))
              this.context.setCurrentStore(preferred);
            else if (preferred) this.context.clearSavedScope();
          }
        }

        // Thành viên phạm vi Store chỉ có một lựa chọn hợp lệ; nếu Backend chưa gắn storeId thì chọn và tải lại đúng 1 lần.
        if (
          !this.context.currentStoreId() &&
          snapshot.membershipScope === 'STORE' &&
          snapshot.stores.length === 1
        ) {
          this.context.setCurrentStore(snapshot.stores[0].storeId);
        }
      }),
    );
    const request: Observable<WorkspaceAuthorization | null> = validated.pipe(
      // Response superseded không emit cho caller, không lái orchestration tiếp.
      filter<WorkspaceAuthorization>(() => generation === this.generation && identity === this.contextIdentity()),
      switchMap((snapshot: WorkspaceAuthorization): Observable<WorkspaceAuthorization | null> => {
        if (snapshot && snapshot.storeId !== this.context.currentStoreId()) {
          // This is an intentional second resolution, not a guard joining the activation.
          return this.ensureLoaded(this.context.currentStoreId());
        }
        if (snapshot && requestedStoreId === undefined && !options?.force) {
          this.maybeAutoSelectSingleStore(snapshot, identity, hadSavedContextInTab,
            options?.skipAutoSelectSingleStore === true);
        }
        return of(snapshot);
      }),
      catchError((error) => {
        if (generation !== this.generation || identity !== this.contextIdentity()) return EMPTY;
        if (generation === this.generation) {
          this.snapshot.set(null);
          if (error?.status === 403 && storeId) this.context.reset();
          this.errorMessage.set('Không thể xác minh quyền truy cập. Vui lòng tải lại quyền.');
        }
        return of(null);
      }),
      finalize(() => {
        if (generation === this.generation) {
          this.loading.set(false);
          this.pending = undefined;
        }
      }),
      shareReplay({ bufferSize: 1, refCount: false }),
    );
    this.pending = { key, identity, request };
    return request;
  }
}
