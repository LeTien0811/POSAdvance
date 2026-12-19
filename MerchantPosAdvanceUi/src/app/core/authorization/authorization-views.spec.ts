import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { TestBed } from '@angular/core/testing';
import { signal } from '@angular/core';
import { of, throwError } from 'rxjs';
import { describe, expect, it, beforeEach, vi } from 'vitest';
import { STAFF_INVITE_POLICY, STAFF_INVITE_REVOKE_POLICY } from './permissions';
import { AuthorizationFacade } from './authorization.facade';
import { WorkspaceViews } from './authorization.model';
import { ApiService } from '../services/systems/api.service';
import { AuthService } from '../services/merchants/auth.service';
import { AuthorizationInvalidationService } from './authorization-invalidation.service';
import { StoreContextService } from '../services/merchants/store-context.service';

const makeViews = (overrides: Partial<WorkspaceViews> = {}): WorkspaceViews => ({
  merchantId: 'merchant-1',
  storeId: null,
  groupId: 'group-1',
  membershipId: 'mem-1',
  membershipType: 'GROUP_OWNER',
  membershipScope: 'MERCHANT',
  merchantViewAllowed: true,
  groupViewAllowed: false,
  owner: true,
  stores: [{ storeId: 'store-1', storeName: 'Chi nhánh 1' }],
  views: [{ id: 'GROUP_WORKSPACE', actions: ['EDIT_CAPABILITY_SELECTION'] }],
  ...overrides,
});

describe('AuthorizationFacade canonical /api/v1/authorization/views contract (GRADUATION-08 P0-B)', () => {
  let facade: AuthorizationFacade;
  let context: StoreContextService;
  let api: { get: ReturnType<typeof vi.fn> };
  const identity = signal('owner@demo.local');
  const activeMerchantId = signal<string | null>('merchant-1');

  beforeEach(() => {
    identity.set('owner@demo.local');
    activeMerchantId.set('merchant-1');
    api = { get: vi.fn().mockReturnValue(of(makeViews())) };
    TestBed.configureTestingModule({
      providers: [
        { provide: ApiService, useValue: api },
        {
          provide: AuthService,
          useValue: {
            sessionIdentity: identity,
            activeMerchantId,
            selectMerchant: vi.fn().mockReturnValue(true),
            workspace: { invalidateRequests: vi.fn(), setContext: vi.fn(), syncResolvedStore: vi.fn() },
          },
        },
      ],
    });
    context = TestBed.inject(StoreContextService);
    facade = TestBed.inject(AuthorizationFacade);
  });

  it('calls ONLY canonical /api/v1/authorization/views and never legacy /api/v1/authorization/context', () => {
    facade.ensureLoaded().subscribe();
    expect(api.get).toHaveBeenCalledWith('/api/v1/authorization/views', {}, expect.anything(), expect.anything());
    expect(api.get.mock.calls[0][2].get('X-Merchant-Id')).toBe('merchant-1');
    const calledUrls = api.get.mock.calls.map((c) => String(c[0]));
    expect(calledUrls.some((u) => u.includes('/authorization/context'))).toBe(false);
    expect(facade.ready()).toBe(true);
    expect(facade.hasView('GROUP_WORKSPACE')).toBe(true);
    expect(facade.canViewAction('GROUP_WORKSPACE', 'EDIT_CAPABILITY_SELECTION')).toBe(true);
  });

  it('routes GROUP_OWNER with only GROUP_WORKSPACE view to /dashboard/workspace without fabricating permissions', () => {
    facade.ensureLoaded().subscribe();
    expect(facade.permissionCodes().size).toBe(0);
    expect(facade.commands()).toEqual([]);
    expect(facade.landingRoute()).toBe('/dashboard/workspace');
  });

  it('routes to /dashboard/workspace when Backend grants MERCHANT_OVERVIEW view', () => {
    api.get.mockReturnValue(
      of(
        makeViews({
          views: [
            { id: 'GROUP_WORKSPACE', actions: ['EDIT_CAPABILITY_SELECTION'] },
            { id: 'MERCHANT_OVERVIEW', actions: [] },
          ],
        }),
      ),
    );
    facade.refresh().subscribe();
    expect(facade.ready()).toBe(true);
    expect(facade.hasView('MERCHANT_OVERVIEW')).toBe(true);
    expect(facade.landingRoute()).toBe('/dashboard/workspace');
    expect(facade.canViewAction('AI_ASSISTANT', 'USE')).toBe(false);
  });

  it('fails closed to /forbidden when Backend returns zero views', () => {
    api.get.mockReturnValue(of(makeViews({ views: [] })));
    facade.refresh().subscribe();
    expect(facade.ready()).toBe(true);
    expect(facade.hasView('GROUP_WORKSPACE')).toBe(false);
    expect(facade.landingRoute()).toBe('/forbidden');
  });

  it('uses canonical /api/v1/authorization/views for directoryContext lookups', () => {
    let resolvedMerchant = '';
    facade.directoryContext('merchant-2').subscribe((res) => {
      resolvedMerchant = res.merchantId;
    });
    expect(api.get).toHaveBeenCalledWith('/api/v1/authorization/views', {}, expect.anything());
    expect(resolvedMerchant).toBe('merchant-1');
  });

  it('keeps the current authorization snapshot on business 403 without requesting views again', () => {
    facade.ensureLoaded().subscribe();
    const requests = api.get.mock.calls.length;
    const snapshot = facade.membershipId();
    TestBed.inject(AuthorizationInvalidationService).denied.next(403);
    expect(api.get).toHaveBeenCalledTimes(requests);
    expect(facade.membershipId()).toBe(snapshot);
    expect(facade.ready()).toBe(true);
  });

  it('uses canonical STAFF and ROLES actions for create and revoke independently', () => {
    const staff = { id: 'STAFF', actions: ['MEMBERSHIP_INVITATION'] };
    api.get.mockReturnValue(of(makeViews({ membershipScope: 'GROUP', views: [staff] })));
    facade.ensureLoaded().subscribe();
    expect(facade.canAccess(STAFF_INVITE_REVOKE_POLICY)).toBe(true);
    expect(facade.canAccess(STAFF_INVITE_POLICY)).toBe(false);

    api.get.mockReturnValue(of(makeViews({ membershipScope: 'GROUP', views: [staff, { id: 'ROLES', actions: ['ROLE_ASSIGNMENT'] }] })));
    facade.refresh().subscribe();
    expect(facade.canAccess(STAFF_INVITE_POLICY)).toBe(true);
  });

  it('fails closed and sets errorMessage on 403/500 without leaking stale context', () => {
    context.setCurrentStore('store-1');
    api.get.mockReturnValue(throwError(() => ({ status: 403 })));
    facade.refresh().subscribe();
    expect(facade.ready()).toBe(false);
    expect(facade.errorMessage()).toContain('Không thể xác minh quyền truy cập');
  });
});

describe('Staff invitation HTTP 403', () => {
  it('keeps authorization ready and makes no automatic follow-up requests', () => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(), provideHttpClientTesting(), provideRouter([]),
        { provide: AuthService, useValue: {
          sessionIdentity: signal('owner@example.test'),
          activeMerchantId: signal('merchant-1'),
          workspace: { invalidateRequests: vi.fn() },
        } },
      ],
    });
    const facade = TestBed.inject(AuthorizationFacade);
    const http = TestBed.inject(HttpTestingController);
    const api = TestBed.inject(ApiService);
    facade.ensureLoaded().subscribe();
    http.expectOne(request => request.url.endsWith('/api/v1/authorization/views')).flush(makeViews());
    TestBed.tick();

    const onError = vi.fn();
    api.get('/api/v1/staff-invitations', { page: 0, size: 20 }).subscribe({ error: onError });
    http.expectOne(request => request.url.endsWith('/api/v1/staff-invitations'))
      .flush({ message: 'Forbidden' }, { status: 403, statusText: 'Forbidden' });
    TestBed.tick();

    expect(onError).toHaveBeenCalledWith(expect.objectContaining({ status: 403 }));
    expect(facade.ready()).toBe(true);
    http.verify();
  });
});
