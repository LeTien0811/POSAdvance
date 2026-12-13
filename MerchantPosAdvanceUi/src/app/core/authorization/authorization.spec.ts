import { TestBed } from '@angular/core/testing';
import { signal } from '@angular/core';
import { of, Subject, throwError } from 'rxjs';
import { AuthorizationFacade } from './authorization.facade';
import { evaluatePolicy, WorkspaceAuthorization } from './authorization.model';
import { PERMISSIONS as P } from './permissions';
import { ApiService } from '../services/systems/api.service';
import { AuthService } from '../services/merchants/auth.service';
import { StoreContextService } from '../services/merchants/store-context.service';
import {
  filterNavigation,
  buildQuickCommands,
  POS_ADVANCE_NAVIGATION,
  policyForRoute,
} from '../../layouts/dashboard_layout/models/dashboard.navigation';
import { AuthorizationInvalidationService } from './authorization-invalidation.service';

const staff = (codes: string[], storeId: string | null = null): WorkspaceAuthorization => ({
  userId: 'staff',
  merchantId: 'merchant',
  membershipId: 'membership',
  membershipType: 'MERCHANT_STAFF',
  owner: false,
  management: false,
  merchantViewAllowed: false,
  storeId,
  permissions: codes.map((code) => ({ code, resource: 'TEST', action: 'TEST' })),
  merchantPermissions: [],
  availablePermissions: codes,
  stores: [
    { storeId: 'a', storeName: 'A', permissions: codes },
    { storeId: 'b', storeName: 'B', permissions: codes },
  ],
});
describe('Central permission and navigation policies', () => {
  it('separates read, create, update and delete; anyOf and allOf require actual codes', () => {
    const codes = new Set([P.PRODUCT.READ]);
    expect(evaluatePolicy({ allOf: [P.PRODUCT.READ] }, codes, false, false)).toBe(true);
    for (const code of [P.PRODUCT.CREATE, P.PRODUCT.UPDATE, P.PRODUCT.DELETE])
      expect(evaluatePolicy({ allOf: [code] }, codes, false, false)).toBe(false);
    expect(evaluatePolicy({ anyOf: [P.PRODUCT.CREATE, P.PRODUCT.READ] }, codes, false, false)).toBe(
      true,
    );
    expect(evaluatePolicy({ allOf: [P.PRODUCT.READ, P.PRODUCT.CREATE] }, codes, false, false)).toBe(
      false,
    );
  });
  it('filters recursively without mutating SSOT and builds palette only from permitted menu', () => {
    const before = JSON.stringify(POS_ADVANCE_NAVIGATION);
    const codes = new Set([P.PRODUCT.READ]);
    const menu = filterNavigation(POS_ADVANCE_NAVIGATION, (p) =>
      evaluatePolicy(p, codes, false, false),
    );
    const commands = buildQuickCommands(menu);
    expect(commands.some((c) => c.route === '/dashboard/products/list')).toBe(true);
    expect(commands.some((c) => c.route === '/dashboard/overview')).toBe(false);
    expect(commands.some((c) => c.route === '/dashboard/orders/create')).toBe(false);
    expect(JSON.stringify(POS_ADVANCE_NAVIGATION)).toBe(before);
    expect(buildQuickCommands(filterNavigation(POS_ADVANCE_NAVIGATION, () => false))).toEqual([]);
  });
  it('denies unknown deep links, unsupported modules, and ordinary Staff overview', () => {
    expect(evaluatePolicy(policyForRoute('/dashboard/no-such-page'), new Set(), true, true)).toBe(
      false,
    );
    expect(
      evaluatePolicy(
        policyForRoute('/dashboard/overview'),
        new Set([P.FINANCE.VIEW]),
        false,
        false,
      ),
    ).toBe(false);
    expect(
      evaluatePolicy(
        policyForRoute('/dashboard/orders/detail/id'),
        new Set([P.ORDER.READ]),
        false,
        false,
      ),
    ).toBe(true);
  });
});
describe('Authorization facade with backend snapshots', () => {
  let facade: AuthorizationFacade;
  let context: StoreContextService;
  let api: { get: ReturnType<typeof vi.fn> };
  const identity = signal('staff@test');
  beforeEach(() => {
    identity.set('staff@test');
    api = { get: vi.fn().mockReturnValue(of(staff([P.PRODUCT.READ]))) };
    TestBed.configureTestingModule({
      providers: [
        { provide: ApiService, useValue: api },
        { provide: AuthService, useValue: { sessionIdentity: identity } },
      ],
    });
    context = TestBed.inject(StoreContextService);
    facade = TestBed.inject(AuthorizationFacade);
  });
  it('does not grant anything until backend verification and chooses first allowed route', () => {
    expect(facade.can(P.PRODUCT.READ)).toBe(false);
    facade.ensureLoaded().subscribe();
    expect(facade.landingRoute()).toBe('/dashboard/products/list');
    expect(facade.isManagement()).toBe(false);
    expect(facade.can(P.PRODUCT.CREATE)).toBe(false);
    expect(facade.canAccess(policyForRoute('/dashboard/overview'))).toBe(false);
  });
  it('prioritizes Staff POS only with its full permission set and loads selected Store', () => {
    const codes = [P.ORDER.CREATE, P.PRODUCT.READ, P.PRICING.READ, P.ORDER.READ];
    api.get.mockReturnValue(of(staff(codes)));
    facade.ensureLoaded().subscribe();
    expect(facade.landingRoute()).toBe('/dashboard/orders/create');
    context.setCurrentStore('a');
    expect(facade.can(P.ORDER.CREATE)).toBe(false);
    api.get.mockReturnValue(of(staff(codes, 'a')));
    facade.ensureLoaded().subscribe();
    expect(facade.can(P.ORDER.CREATE)).toBe(true);
    expect(api.get).toHaveBeenLastCalledWith('/api/v1/authorization/context', { storeId: 'a' });
  });
  it('discards late scope responses and fails closed on API errors', () => {
    facade.ensureLoaded().subscribe();
    context.setCurrentStore('a');
    const old = new Subject<WorkspaceAuthorization>();
    api.get.mockReturnValue(old);
    facade.ensureLoaded().subscribe();
    context.setCurrentStore('b');
    api.get.mockReturnValue(of(staff([], 'b')));
    facade.ensureLoaded().subscribe();
    old.next(staff([P.PRODUCT.CREATE], 'a'));
    old.complete();
    expect(facade.can(P.PRODUCT.CREATE)).toBe(false);
    expect(context.currentStoreId()).toBe('b');
    api.get.mockReturnValue(throwError(() => new Error('offline')));
    facade.refresh().subscribe();
    expect(facade.ready()).toBe(false);
    expect(facade.commands()).toEqual([]);
  });
  it('closes immediately when identity changes or API rejects authorization', () => {
    facade.ensureLoaded().subscribe();
    identity.set('another@test');
    expect(facade.ready()).toBe(false);
    identity.set('staff@test');
    TestBed.inject(AuthorizationInvalidationService).denied.next(401);
    expect(facade.ready()).toBe(false);
    expect(context.stores()).toEqual([]);
  });
  it('opens management overview for backend-confirmed Owner and permits independent CRUD codes', () => {
    const codes = [
      P.FINANCE.VIEW,
      P.PRODUCT.READ,
      P.PRODUCT.CREATE,
      P.PRODUCT.UPDATE,
      P.PRODUCT.DELETE,
    ];
    api.get.mockReturnValue(
      of({
        ...staff(codes),
        owner: true,
        management: true,
        merchantViewAllowed: true,
        merchantPermissions: codes,
      }),
    );
    facade.ensureLoaded().subscribe();
    expect(facade.landingRoute()).toBe('/dashboard/overview');
    expect(facade.canAll([P.PRODUCT.CREATE, P.PRODUCT.UPDATE, P.PRODUCT.DELETE])).toBe(true);
  });
  it('denies Store operations when no active assigned Store exists', () => {
    api.get.mockReturnValue(
      of({ ...staff([P.ORDER.CREATE, P.PRODUCT.READ, P.PRICING.READ]), stores: [] }),
    );
    facade.ensureLoaded().subscribe();
    expect(facade.commands()).toEqual([]);
    expect(facade.landingRoute()).toBe('/forbidden');
  });
  it('gives users with zero permissions No Access', () => {
    api.get.mockReturnValue(of(staff([])));
    facade.ensureLoaded().subscribe();
    expect(facade.landingRoute()).toBe('/forbidden');
  });

  describe('Fine-Grained Store Access and Owner Non-Bypass (Wave 1.0A)', () => {
    it('denies Owner action when specific capability is missing from backend catalog or grants (no isOwner shortcut)', () => {
      const grantedCodes = [P.INVENTORY.READ, P.INVENTORY.TRANSFER_CREATE];
      api.get.mockReturnValue(
        of({
          ...staff(grantedCodes),
          owner: true,
          management: true,
          merchantViewAllowed: true,
          merchantPermissions: grantedCodes,
          stores: [{ storeId: 'store-a', storeName: 'Store A', permissions: grantedCodes }],
        }),
      );
      facade.ensureLoaded().subscribe();

      expect(facade.isOwner()).toBe(true);
      expect(facade.hasStoreAccess('store-a')).toBe(true);
      expect(facade.canAtStore(P.INVENTORY.TRANSFER_CREATE, 'store-a')).toBe(true);
      // Capability chưa được migrate hoặc cấp trong catalog backend -> bắt buộc trả về false dù là Owner
      expect(facade.canAtStore(P.INVENTORY.TRANSFER_CANCEL_IN_TRANSIT, 'store-a')).toBe(false);
      expect(facade.canAtStore(P.INVENTORY.TRANSFER_DISPATCH, 'store-a')).toBe(false);
    });

    it('denies Owner action when store is inactive or not present in authorized stores list', () => {
      const grantedCodes = [P.INVENTORY.READ, P.INVENTORY.TRANSFER_CREATE];
      api.get.mockReturnValue(
        of({
          ...staff(grantedCodes),
          owner: true,
          management: true,
          merchantViewAllowed: true,
          merchantPermissions: grantedCodes,
          stores: [
            { storeId: 'store-active', storeName: 'Active Store', permissions: grantedCodes },
          ],
        }),
      );
      facade.ensureLoaded().subscribe();

      expect(facade.hasStoreAccess('store-active')).toBe(true);
      expect(facade.hasStoreAccess('store-inactive')).toBe(false);
      expect(facade.canAtStore(P.INVENTORY.TRANSFER_CREATE, 'store-inactive')).toBe(false);
      expect(facade.canAnyAtStore([P.INVENTORY.TRANSFER_CREATE], 'store-inactive')).toBe(false);
    });

    it('denies Owner action for foreign store belonging to another merchant', () => {
      api.get.mockReturnValue(
        of({
          ...staff([P.INVENTORY.READ]),
          owner: true,
          management: true,
          merchantViewAllowed: true,
          merchantPermissions: [P.INVENTORY.READ],
          stores: [
            { storeId: 'store-owned', storeName: 'My Store', permissions: [P.INVENTORY.READ] },
          ],
        }),
      );
      facade.ensureLoaded().subscribe();

      expect(facade.hasStoreAccess('store-foreign-999')).toBe(false);
      expect(facade.canAtStore(P.INVENTORY.READ, 'store-foreign-999')).toBe(false);
      expect(facade.getStorePermissions('store-foreign-999')).toEqual([]);
    });

    it('resets context and sets error message on HTTP 403 response', () => {
      context.setCurrentStore('store-forbidden');
      api.get.mockReturnValue(
        throwError(() => ({ status: 403, error: { message: 'FORBIDDEN_STORE' } })),
      );

      facade.refresh().subscribe();

      expect(facade.ready()).toBe(false);
      expect(facade.errorMessage()).toContain('Không thể xác minh quyền truy cập');
      expect(context.currentStoreId()).toBeNull();
    });
  });
});
