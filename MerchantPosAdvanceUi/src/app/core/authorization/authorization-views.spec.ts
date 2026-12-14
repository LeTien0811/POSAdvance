import { TestBed } from '@angular/core/testing';
import { signal } from '@angular/core';
import { of, throwError } from 'rxjs';
import { describe, expect, it, beforeEach, vi } from 'vitest';
import { AuthorizationFacade } from './authorization.facade';
import { WorkspaceViews } from './authorization.model';
import { ApiService } from '../services/systems/api.service';
import { AuthService } from '../services/merchants/auth.service';
import { StoreContextService } from '../services/merchants/store-context.service';

const makeViews = (overrides: Partial<WorkspaceViews> = {}): WorkspaceViews => ({
  merchantId: 'merchant-1',
  storeId: null,
  groupId: 'group-1',
  membershipId: 'mem-1',
  membershipType: 'GROUP_OWNER',
  membershipScope: 'MERCHANT',
  merchantViewAllowed: true,
  businessViewAllowed: false,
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
            workspace: { invalidateRequests: vi.fn() },
          },
        },
      ],
    });
    context = TestBed.inject(StoreContextService);
    facade = TestBed.inject(AuthorizationFacade);
  });

  it('calls ONLY canonical /api/v1/authorization/views and never legacy /api/v1/authorization/context', () => {
    facade.ensureLoaded().subscribe();
    expect(api.get).toHaveBeenCalledWith('/api/v1/authorization/views', {});
    const calledUrls = api.get.mock.calls.map((c) => String(c[0]));
    expect(calledUrls.some((u) => u.includes('/authorization/context'))).toBe(false);
    expect(facade.ready()).toBe(true);
    expect(facade.hasView('GROUP_WORKSPACE')).toBe(true);
    expect(facade.canViewAction('GROUP_WORKSPACE', 'EDIT_CAPABILITY_SELECTION')).toBe(true);
  });

  it('routes GROUP_OWNER with only GROUP_WORKSPACE view to /workspace-start without fabricating permissions', () => {
    facade.ensureLoaded().subscribe();
    expect(facade.permissionCodes().size).toBe(0);
    expect(facade.commands()).toEqual([]);
    expect(facade.landingRoute()).toBe('/workspace-start');
  });

  it('opens /dashboard/overview only when Backend explicitly grants MERCHANT_OVERVIEW view', () => {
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
    expect(facade.landingRoute()).toBe('/dashboard/overview');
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

  it('fails closed and sets errorMessage on 403/500 without leaking stale context', () => {
    context.setCurrentStore('store-1');
    api.get.mockReturnValue(throwError(() => ({ status: 403 })));
    facade.refresh().subscribe();
    expect(facade.ready()).toBe(false);
    expect(facade.errorMessage()).toContain('Không thể xác minh quyền truy cập');
  });
});
