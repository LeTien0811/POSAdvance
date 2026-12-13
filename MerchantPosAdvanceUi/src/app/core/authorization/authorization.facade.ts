import { AuthorizationInvalidationService } from './authorization-invalidation.service';
import { HttpHeaders } from '@angular/common/http';
import { Injectable, computed, effect, inject, signal, untracked, DestroyRef } from '@angular/core';
import { ApiService } from '../services/systems/api.service';
import { AuthService } from '../services/merchants/auth.service';
import { StoreContextService } from '../services/merchants/store-context.service';
import { AuthorizationPolicy, WorkspaceAuthorization, WorkspaceViews, evaluatePolicy } from './authorization.model';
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
  forkJoin,
  map,
  of,
  shareReplay,
  tap,
  timeout,
  throwError,
  Subscription,
  switchMap,
} from 'rxjs';

@Injectable({ providedIn: 'root' })
export class AuthorizationFacade {
  private readonly api = inject(ApiService);
  private readonly auth = inject(AuthService);
  readonly context = inject(StoreContextService);
  private readonly snapshot = signal<WorkspaceAuthorization | null>(null);
  private readonly identity = signal('');
  readonly loading = signal(false);
  readonly errorMessage = signal<string | null>(null);
  private pending?: { key: string; request: Observable<WorkspaceAuthorization | null> };
  private stream?: EventSource;
  private streamKey = '';
  private streamRefresh?: ReturnType<typeof setTimeout>;
  private closeStream() {
    this.stream?.close();
    this.stream = undefined;
    this.streamKey = '';
    clearTimeout(this.streamRefresh);
  }
  private listen(merchantId: string) {
    if (typeof EventSource === 'undefined') return;
    const key = `${this.auth.sessionIdentity()}:${merchantId}`;
    if (this.streamKey === key) return;
    this.closeStream();
    this.streamKey = key;
    this.stream = new EventSource(
      `/api/v1/authorization/changes?merchantId=${encodeURIComponent(merchantId)}`,
      { withCredentials: true },
    );
    this.stream.addEventListener('authorization-changed', () => {
      this.invalidate();
      clearTimeout(this.streamRefresh);
      this.streamRefresh = setTimeout(() => {
        if (this.streamKey === key) this.refresh().subscribe();
      }, 150);
    });
  }
  private generation = 0;
  private loadedAt = 0;
  private restoredIdentity = '';
  readonly hasContext = computed(
    () =>
      !!this.snapshot() &&
      this.identity() === this.auth.sessionIdentity() &&
      this.snapshot()!.storeId === this.context.currentStoreId(),
  );
  readonly ready = computed(
    () =>
      !!this.snapshot() &&
      this.identity() === this.auth.sessionIdentity() &&
      this.snapshot()!.storeId === this.context.currentStoreId(),
  );
  readonly isOwner = computed(() => this.ready() && !!this.snapshot()?.owner);

  readonly membershipId = computed(() =>
    this.ready() ? (this.snapshot()?.membershipId ?? '') : '',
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

  readonly businessViewAllowed = computed(
    () => this.ready() && !!this.snapshot()?.businessViewAllowed,
  );

  readonly roles = computed(() =>
    this.ready() ? new Set(this.snapshot()?.roles ?? []) : new Set<string>(),
  );

  readonly permissionCodes = computed(() =>
    this.ready()
      ? new Set(this.snapshot()?.permissions.map((p) => p.code) ?? [])
      : new Set<string>(),
  );

  readonly personaLabel = computed(() => (this.isOwner() ? 'Chủ Merchant' : 'Nhân viên'));

  readonly visibleNavigation = computed(() =>
    filterNavigation(POS_ADVANCE_NAVIGATION, (policy) => this.canAccess(policy)),
  );

  readonly commands = computed(() => buildQuickCommands(this.visibleNavigation()));

  readonly landingRoute = computed(() => {
    if (!this.ready()) {
      return '/forbidden';
    }

    const contextType = this.context.contextType();

    const preferredRoutes =
      contextType === 'BUSINESS'
        ? ['/dashboard/business']
        : contextType === 'MERCHANT'
          ? ['/dashboard/overview']
          : ['/dashboard/orders/create', '/dashboard/overview'];

    for (const route of preferredRoutes) {
      const policy = policyForRoute(route, contextType);

      if (this.canAccess(policy)) {
        return route;
      }
    }

    return this.commands()[0]?.route ?? '/forbidden';
  });

  constructor() {
    let subscription: Subscription | undefined;
    effect(() => {
      const identity = this.auth.sessionIdentity();
      const storeId = this.context.currentStoreId();
      untracked(() => {
        if (!identity) {
          this.closeStream();
          this.invalidate();
          this.context.reset();
          subscription?.unsubscribe();
          return;
        }
        if (this.identity() && this.identity() !== identity) {
          this.closeStream();
          this.invalidate();
          this.context.reset();
        }
        subscription?.unsubscribe();
        subscription = this.ensureLoaded().subscribe();
      });
    });
    const denied = inject(AuthorizationInvalidationService).denied.subscribe((status) => {
      this.invalidate();
      this.context.reset();
      if (status === 403) this.refresh().subscribe();
    });
    const interval = setInterval(() => {
      if (this.auth.sessionIdentity()) this.refresh().subscribe();
    }, 60000);
    inject(DestroyRef).onDestroy(() => {
      clearInterval(interval);
      subscription?.unsubscribe();
      denied.unsubscribe();
      this.closeStream();
    });
  }
  can(code: string): boolean {
    return this.ready() && this.permissionCodes().has(code);
  }
  canAny(codes: readonly string[]): boolean {
    return this.ready() && codes.some((code) => this.permissionCodes().has(code));
  }
  canAll(codes: readonly string[]): boolean {
    return this.ready() && codes.every((code) => this.permissionCodes().has(code));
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
    if (!policy || policy.unsupported) {
      return false;
    }

    if (!this.ready()) {
      return false;
    }

    const contextType = this.context.contextType();

    if (contextType === 'UNRESOLVED') {
      return false;
    }

    // console.log('[Authorization Debug]', {
    //   contextType,
    //   policy,
    //   ready: this.ready(),
    //   businessViewAllowed: this.businessViewAllowed(),
    //   merchantViewAllowed: this.merchantViewAllowed(),
    //   owner: this.isOwner(),
    //   currentStoreId: this.context.currentStoreId(),
    //   permissions: [...this.permissionCodes()],
    // });

    if (policy.contexts && !policy.contexts.includes(contextType)) {
      return false;
    }

    if (contextType === 'BUSINESS' && !this.businessViewAllowed()) {
      return false;
    }
    if (contextType === 'MERCHANT' && !this.merchantViewAllowed()) {
      return false;
    }

    if (contextType === 'STORE' && !this.context.currentStoreId()) {
      return false;
    }

    if (policy.ownerOnly && !this.isOwner()) {
      return false;
    }

    // Temporary compatibility:
    // Migrate managementOnly to explicit permissions
    // before enabling these policies.
    if (policy.managementOnly) {
      return false;
    }

    if (policy.view) return this.snapshot()?.viewIds?.includes(policy.view) === true;

    const codes = this.permissionCodes();

    const anyOfAllowed = !policy.anyOf?.length || policy.anyOf.some((code) => codes.has(code));

    const allOfAllowed = !policy.allOf?.length || policy.allOf.every((code) => codes.has(code));

    return anyOfAllowed && allOfAllowed;
  }

  invalidate(): void {
    this.generation++;
    this.snapshot.set(null);
    this.loadedAt = 0;
    this.pending = undefined;
  }
  refresh() {
    this.loadedAt = 0;
    return this.ensureLoaded();
  }
  /** Directory lookup never activates the returned permissions. */
  directoryContext(merchantId: string): Observable<WorkspaceAuthorization> {
    return this.api.get<WorkspaceAuthorization>(
      '/api/v1/authorization/context',
      {},
      new HttpHeaders({ 'X-Merchant-Id': merchantId }),
    );
  }

  activateWorkspace(
    merchantId: string,
    storeId?: string,
  ): Observable<WorkspaceAuthorization | null> {
    this.auth.workspace.invalidateRequests();
    this.invalidate();
    this.context.reset();
    if (!this.auth.selectMerchant(merchantId)) return of(null);
    this.restoredIdentity = this.auth.sessionIdentity();
    return this.ensureLoaded().pipe(
      switchMap((snapshot) => {
        if (!snapshot || !storeId) return of(snapshot);
        if (!this.context.setCurrentStore(storeId)) {
          this.invalidate();
          return of(null);
        }
        return this.ensureLoaded();
      }),
    );
  }

  ensureLoaded(): Observable<WorkspaceAuthorization | null> {
    const identity = this.auth.sessionIdentity();
    if (!identity) return of(null);
    if (this.context.merchantId() && this.context.merchantId() !== this.auth.activeMerchantId()) {
      this.invalidate();
      this.context.reset();
    }
    const storeId = this.context.currentStoreId();
    const key = `${identity}:${storeId ?? ''}`;
    if (this.pending?.key === key) return this.pending.request;
    if (this.ready() && Date.now() - this.loadedAt < 15000) return of(this.snapshot());
    const generation = ++this.generation;
    this.loading.set(true);
    this.errorMessage.set(null);
    const merchantId = this.auth.activeMerchantId();
    const request = forkJoin({
      context: this.api.get<WorkspaceAuthorization>('/api/v1/authorization/context', { storeId }).pipe(
        timeout(5000),
        catchError((error) => error?.status === 404 ? of(null) : throwError(() => error)),
        defaultIfEmpty(null),
      ),
      visibility: this.api.get<WorkspaceViews>('/api/v1/authorization/views', { storeId }).pipe(
        timeout(5000),
        catchError(() => of(null)),
        defaultIfEmpty(null),
      ),
    }).pipe(
        map(({ context, visibility }): WorkspaceAuthorization => {
          const verifiedViews = visibility !== null && visibility.merchantId === merchantId
            && visibility.storeId === storeId && Array.isArray(visibility.views) ? visibility : null;
          const viewIds = verifiedViews?.views.map((view) => view.id) ?? [];
          if (context) {
            return { ...context, viewIds: verifiedViews?.membershipId === context.membershipId ? viewIds : [] };
          }
          if (!verifiedViews) throw new Error('INVALID_AUTHORIZATION_CONTEXT');
          return {
            ...verifiedViews,
            permissions: [],
            availablePermissions: [],
            roles: [],
            viewIds,
          };
        }),
        timeout(15000),
        tap((snapshot) => {
          if (
            generation !== this.generation ||
            identity !== this.auth.sessionIdentity() ||
            storeId !== this.context.currentStoreId()
          )
            return;
          if (
            !snapshot ||
            !snapshot.membershipType ||
            snapshot.merchantId !== this.auth.activeMerchantId() ||
            snapshot.storeId !== storeId ||
            typeof snapshot.owner !== 'boolean' ||
            typeof snapshot.merchantViewAllowed !== 'boolean' ||
            typeof snapshot.businessViewAllowed !== 'boolean' ||
            !['BUSINESS', 'MERCHANT', 'STORE'].includes(snapshot.membershipScope) ||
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

          this.snapshot.set(snapshot);
          this.identity.set(identity);
          this.loadedAt = Date.now();
          this.context.applyAuthorization(snapshot);
          this.loading.set(false);
          this.listen(snapshot.merchantId);
          if (this.restoredIdentity !== identity) {
            this.restoredIdentity = identity;
            const preferred = this.context.preferredStoreId();
            if (preferred && snapshot.stores.some((s) => s.storeId === preferred))
              this.context.setCurrentStore(preferred);
          }

          // Thành viên phạm vi Store chỉ có một lựa chọn hợp lệ; phải tải lại
          // quyền theo Store đó trước khi cho phép truy cập màn hình.
          if (!this.context.currentStoreId() && snapshot.membershipScope === 'STORE'
              && snapshot.stores.length === 1) {
            this.context.setCurrentStore(snapshot.stores[0].storeId);
          }

        }),
        switchMap((snapshot) => {
          if (snapshot && storeId !== this.context.currentStoreId()) {
            return this.ensureLoaded();
          }
          return of(snapshot);
        }),
        catchError((error) => {
          if (generation === this.generation) {
            this.snapshot.set(null);
            if (error?.status === 403 && storeId) this.context.reset();
            this.errorMessage.set('Không thể xác minh quyền truy cập. Vui lòng tải lại quyền.');
          }
          return of(null);
        }),
        defaultIfEmpty(null),
        finalize(() => {
          if (generation === this.generation) {
            this.loading.set(false);
            this.pending = undefined;
          }
        }),
        shareReplay({ bufferSize: 1, refCount: true }),
      );
    this.pending = { key, request };
    return request;
  }
}
