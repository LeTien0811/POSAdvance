import { TestBed } from '@angular/core/testing';
import { signal } from '@angular/core';
import { of, Subject, throwError } from 'rxjs';
import { AuthorizationFacade } from './authorization.facade';
import { evaluatePolicy, WorkspaceViews } from './authorization.model';
import { PERMISSIONS as P } from './permissions';
import { ApiService } from '../services/systems/api.service';
import { AuthService } from '../services/merchants/auth.service';
import { StoreContextService } from '../services/merchants/store-context.service';
import { filterNavigation, buildQuickCommands, POS_ADVANCE_NAVIGATION, policyForRoute } from '../../layouts/dashboard_layout/models/dashboard.navigation';
import { AuthorizationInvalidationService } from './authorization-invalidation.service';

const views = (codes: string[], storeId: string | null = null,
  overrides: Partial<WorkspaceViews> = {}): WorkspaceViews => ({
  merchantId: 'merchant', membershipId: 'membership', subjectId: 'staff',
  membershipType: 'MERCHANT_STAFF', membershipDomain: 'MERCHANT', membershipScope: 'MERCHANT',
  owner: false, merchantViewAllowed: true, businessViewAllowed: false, groupId: null, storeId,
  stores: [{ storeId: 'a', storeName: 'A' }, { storeId: 'b', storeName: 'B' }],
  views: codes.length ? [{ id: 'PRODUCTS', actions: codes }] : [],
  ...overrides,
});

describe('Canonical permission and navigation policies', () => {
  it('separates catalog from management and preserves anyOf/allOf semantics', () => {
    const codes = new Set<string>([P.PRODUCT.CATALOG]);
    expect(evaluatePolicy({ allOf: [P.PRODUCT.CATALOG] }, codes, false, false)).toBe(true);
    for (const code of [P.PRODUCT.MANAGEMENT, P.PRODUCT.ADOPTION, P.PRODUCT.STORE_CONFIGURATION])
      expect(evaluatePolicy({ allOf: [code] }, codes, false, false)).toBe(false);
    expect(evaluatePolicy({ anyOf: [P.PRODUCT.MANAGEMENT, P.PRODUCT.CATALOG] }, codes, false, false)).toBe(true);
    expect(evaluatePolicy({ allOf: [P.PRODUCT.CATALOG, P.PRODUCT.MANAGEMENT] }, codes, false, false)).toBe(false);
  });
  it('filters navigation without mutating the catalog or exposing unrelated commands', () => {
    const before = JSON.stringify(POS_ADVANCE_NAVIGATION);
    const codes = new Set<string>([P.PRODUCT.CATALOG]);
    const commands = buildQuickCommands(filterNavigation(POS_ADVANCE_NAVIGATION,
      p => evaluatePolicy(p, codes, false, false)));
    expect(commands.some(c => c.route === '/dashboard/products/list')).toBe(true);
    expect(commands.some(c => c.route === '/dashboard/overview')).toBe(false);
    expect(commands.some(c => c.route === '/dashboard/orders/create')).toBe(false);
    expect(JSON.stringify(POS_ADVANCE_NAVIGATION)).toBe(before);
    expect(buildQuickCommands(filterNavigation(POS_ADVANCE_NAVIGATION, () => false))).toEqual([]);
  });
  it('denies unknown routes, unresolved context and unrelated overview/Order actions', () => {
    expect(evaluatePolicy(policyForRoute('/dashboard/no-such-page', 'MERCHANT'), new Set(), true, true)).toBe(false);
    expect(evaluatePolicy(policyForRoute('/dashboard/products/list', 'UNRESOLVED'), new Set([P.PRODUCT.CATALOG]), false, false)).toBe(false);
    expect(evaluatePolicy(policyForRoute('/dashboard/overview', 'MERCHANT'), new Set([P.FINANCE.PAYMENT_DIRECTORY]), false, false)).toBe(false);
    const detail = policyForRoute('/dashboard/orders/detail/id', 'STORE');
    expect(evaluatePolicy(detail, new Set([P.ORDER.READ_OWN]), false, false)).toBe(true);
    expect(evaluatePolicy(detail, new Set([P.ORDER.PAYMENT_CONFIRM_OWN]), false, false)).toBe(false);
  });
});

describe('Authorization facade with authoritative view snapshots', () => {
  let facade: AuthorizationFacade;
  let context: StoreContextService;
  let api: { get: ReturnType<typeof vi.fn> };
  const identity = signal('staff@test');
  const merchant = signal('merchant');
  beforeEach(() => {
    identity.set('staff@test'); merchant.set('merchant');
    api = { get: vi.fn().mockReturnValue(of(views([P.PRODUCT.CATALOG]))) };
    TestBed.configureTestingModule({ providers: [
      { provide: ApiService, useValue: api },
      { provide: AuthService, useValue: { sessionIdentity: identity, activeMerchantId: merchant,
        workspace: { invalidateRequests: vi.fn(), selectStore: vi.fn(), syncResolvedStore: vi.fn() } } },
    ] });
    context = TestBed.inject(StoreContextService);
    vi.spyOn(context, 'preferredStoreId').mockReturnValue(null);
    facade = TestBed.inject(AuthorizationFacade);
  });
  it('fails closed before verification and allows only verified catalog action', () => {
    expect(facade.can(P.PRODUCT.CATALOG)).toBe(false);
    facade.ensureLoaded().subscribe();
    expect(facade.ready()).toBe(true);
    expect(facade.can(P.PRODUCT.CATALOG)).toBe(true);
    expect(facade.canAccess(policyForRoute('/dashboard/products/list', 'MERCHANT'))).toBe(true);
    expect(facade.can(P.PRODUCT.MANAGEMENT)).toBe(false);
    expect(facade.canAccess(policyForRoute('/dashboard/overview', 'MERCHANT'))).toBe(false);
  });
  it('requires selected Store and ORDER_CREATE for POS, not confirmation alone', () => {
    const codes = [P.ORDER.CREATE, P.PRODUCT.CATALOG, P.PRICING.CATALOG, P.ORDER.READ_OWN];
    api.get.mockReturnValue(of(views(codes)));
    facade.ensureLoaded().subscribe();
    expect(facade.canAccess(policyForRoute('/dashboard/orders/create', 'MERCHANT'))).toBe(false);
    expect(context.setCurrentStore('a')).toBe(true);
    expect(facade.can(P.ORDER.CREATE)).toBe(false);
    api.get.mockReturnValue(of(views(codes, 'a')));
    facade.ensureLoaded().subscribe();
    expect(facade.canAccess(policyForRoute('/dashboard/orders/create', 'STORE'))).toBe(true);
    expect(api.get).toHaveBeenLastCalledWith('/api/v1/authorization/views', { storeId: 'a' }, expect.anything());
    expect(api.get.mock.calls.at(-1)?.[2].get('X-Store-Id')).toBe('a');
    api.get.mockReturnValue(of(views([P.ORDER.PAYMENT_CONFIRM_OWN], 'a')));
    facade.refresh().subscribe();
    expect(facade.canAccess(policyForRoute('/dashboard/orders/create', 'STORE'))).toBe(false);
  });
  it('discards late Store responses and fails closed on refresh errors', () => {
    facade.ensureLoaded().subscribe();
    context.setCurrentStore('a');
    const old = new Subject<WorkspaceViews>();
    api.get.mockReturnValue(old);
    facade.ensureLoaded().subscribe();
    context.setCurrentStore('b');
    api.get.mockReturnValue(of(views([], 'b')));
    facade.ensureLoaded().subscribe();
    old.next(views([P.PRODUCT.MANAGEMENT], 'a')); old.complete();
    expect(facade.can(P.PRODUCT.MANAGEMENT)).toBe(false);
    expect(context.currentStoreId()).toBe('b');
    api.get.mockReturnValue(throwError(() => new Error('offline')));
    facade.refresh().subscribe();
    expect(facade.ready()).toBe(false);
    expect(facade.commands()).toEqual([]);
  });
  it('invalidates verified actions on identity change and 401', () => {
    facade.ensureLoaded().subscribe();
    identity.set('another@test');
    expect(facade.ready()).toBe(false);
    identity.set('staff@test');
    TestBed.inject(AuthorizationInvalidationService).denied.next(401);
    expect(facade.ready()).toBe(false);
    expect(context.stores()).toEqual([]);
  });
  it('Owner overview and management require explicit backend view/actions', () => {
    api.get.mockReturnValue(of(views([], null, { owner: true, membershipType: 'MERCHANT_OWNER',
      views: [{ id: 'MERCHANT_OVERVIEW', actions: [] }, { id: 'PRODUCTS', actions: [P.PRODUCT.CATALOG] }] })));
    facade.ensureLoaded().subscribe();
    expect(facade.isOwner()).toBe(true);
    expect(facade.canAccess(policyForRoute('/dashboard/overview', 'MERCHANT'))).toBe(true);
    expect(facade.can(P.PRODUCT.MANAGEMENT)).toBe(false);
    api.get.mockReturnValue(of(views([P.PRODUCT.CATALOG, P.PRODUCT.MANAGEMENT], null, { owner: true })));
    facade.refresh().subscribe();
    expect(facade.canAll([P.PRODUCT.CATALOG, P.PRODUCT.MANAGEMENT])).toBe(true);
    expect(facade.canAccess(policyForRoute('/dashboard/overview', 'MERCHANT'))).toBe(false);
  });
  it('denies unresolved Store operations and empty permission snapshots', () => {
    api.get.mockReturnValue(of(views([P.ORDER.CREATE], null, {
      membershipScope: 'STORE', merchantViewAllowed: false, stores: [] })));
    facade.ensureLoaded().subscribe();
    expect(facade.commands()).toEqual([]);
    expect(facade.landingRoute()).toBe('/forbidden');
    api.get.mockReturnValue(of(views([])));
    facade.refresh().subscribe();
    expect(facade.landingRoute()).toBe('/forbidden');
  });
  it('does not promote available Store choices into Store action grants, including Owner', () => {
    const codes = [P.INVENTORY.OVERVIEW, P.STOCK.TRANSFER_MANAGEMENT];
    api.get.mockReturnValue(of(views(codes, null, { owner: true })));
    facade.ensureLoaded().subscribe();
    expect(facade.hasStoreAccess('a')).toBe(true);
    expect(facade.canAtStore(P.STOCK.TRANSFER_MANAGEMENT, 'a')).toBe(false);
    context.setCurrentStore('a');
    api.get.mockReturnValue(of(views(codes, 'a', { owner: true })));
    facade.ensureLoaded().subscribe();
    expect(facade.canAtStore(P.STOCK.TRANSFER_MANAGEMENT, 'a')).toBe(true);
    expect(facade.canAtStore(P.STOCK.TRANSFER_DISPATCH, 'a')).toBe(false);
    expect(facade.canAtStore(P.STOCK.TRANSFER_REVERSAL, 'a')).toBe(false);
    expect(facade.canAnyAtStore([P.STOCK.TRANSFER_MANAGEMENT], 'b')).toBe(false);
    expect(facade.hasStoreAccess('inactive')).toBe(false);
    expect(facade.getStorePermissions('foreign')).toEqual([]);
  });
  it('rejects foreign Merchant or unlisted Store snapshots', () => {
    api.get.mockReturnValue(of(views([P.PRODUCT.MANAGEMENT], null, { merchantId: 'foreign' })));
    facade.ensureLoaded().subscribe();
    expect(facade.ready()).toBe(false);
    api.get.mockReturnValue(of(views([P.PRODUCT.MANAGEMENT], 'a', { stores: [] })));
    facade.ensureLoaded('a').subscribe();
    expect(facade.can(P.PRODUCT.MANAGEMENT)).toBe(false);
  });
  it('resets Store selection and denies actions on HTTP 403', () => {
    facade.ensureLoaded().subscribe(); context.setCurrentStore('a');
    api.get.mockReturnValue(throwError(() => ({ status: 403 })));
    facade.refresh().subscribe();
    expect(facade.ready()).toBe(false);
    expect(facade.errorMessage()).toContain('Không thể xác minh quyền truy cập');
    expect(context.currentStoreId()).toBeNull();
  });
});
