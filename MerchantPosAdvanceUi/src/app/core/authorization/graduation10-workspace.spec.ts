import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { TestBed } from '@angular/core/testing';
import { provideHttpClient, withInterceptors, HttpClient, HttpContext } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { of } from 'rxjs';
import { AuthService, OnboardingVerifyResponse } from '../services/merchants/auth.service';
import { AuthInterceptor } from '../auth.interceptor';
import { SILENT_AUTH_CHECK } from '../auth-http-context';
import { ApiService } from '../services/systems/api.service';
import { AuthorizationFacade } from './authorization.facade';
import { WorkspaceViews } from './authorization.model';
import { PERMISSIONS as P } from './permissions';
import { provideRouter, Router } from '@angular/router';
import { signal } from '@angular/core';
import { AuthState } from '../../shared/interfaces/auth.interface';
import { LandingV5Component } from '../../features/landing_page/v5/landing-v5.component';

describe('GRADUATION-10 Workspace, Context & Operational View Contract', () => {
  beforeEach(() => {
    sessionStorage.clear();
    localStorage.clear();
  });

  afterEach(() => {
    sessionStorage.clear();
    localStorage.clear();
  });

  describe('AuthService Group-first session & tab context', () => {
    let auth: AuthService;
    let httpMock: HttpTestingController;

    const groupSession = (activeMerchantId: string | null = null): OnboardingVerifyResponse => ({
      message: 'Group đang làm việc',
      hasMerchant: true,
      assignmentAuthority: true,
      activeMerchantId,
      groupId: 'grp-1',
      groupName: 'Tạp Hóa Bảo Thanh',
      sessionStatus: 'GROUP_WORKSPACE_READY',
      merchantData: { email: 'owner@baothanh.vn', username: 'baothanh' },
      workspaces: [
        {
          merchantId: 'mrc-1',
          displayName: 'Bảo Thanh Bách Hóa',
          membershipId: 'mem-1',
          membershipType: 'GROUP_OWNER',
        },
      ],
    });

    beforeEach(() => {
      TestBed.configureTestingModule({
        providers: [
          provideHttpClient(withInterceptors([AuthInterceptor])),
          provideHttpClientTesting(),
        ],
      });
      auth = TestBed.inject(AuthService);
      httpMock = TestBed.inject(HttpTestingController);
    });

    afterEach(() => {
      httpMock.verify();
    });

    it('keeps activeMerchantId null on GROUP_WORKSPACE_READY when activeMerchantId is null', () => {
      let ok = false;
      auth.verifySession().subscribe((v) => (ok = v));
      const req = httpMock.expectOne('/api/v1/me');
      req.flush(groupSession(null));

      expect(ok).toBe(true);
      expect(auth.groupWorkspace()).toEqual({ id: 'grp-1', name: 'Tạp Hóa Bảo Thanh' });
      expect(auth.activeMerchantId()).toBeNull();
    });

    it('enters Merchant cleanly and clears activeMerchantId on enterGroupSpace()', () => {
      auth.verifySession().subscribe();
      httpMock.expectOne('/api/v1/me').flush(groupSession(null));

      expect(auth.selectMerchant('mrc-1')).toBe(true);
      expect(auth.activeMerchantId()).toBe('mrc-1');

      auth.enterGroupSpace();
      expect(auth.activeMerchantId()).toBeNull();

      // Reload simulation: tab sessionStorage nhớ trạng thái __GROUP__
      auth.verifySession().subscribe();
      httpMock.expectOne('/api/v1/me').flush(groupSession(null));
      expect(auth.activeMerchantId()).toBeNull();
    });

    it('does not attach X-Merchant-Id to /api/v1/groups/* or throw on silent 401 probe', () => {
      auth.verifySession().subscribe();
      httpMock.expectOne('/api/v1/me').flush(groupSession(null));
      auth.selectMerchant('mrc-1');

      const http = TestBed.inject(HttpClient);
      http.get('/api/v1/groups/grp-1/capability-selection').subscribe();
      const capReq = httpMock.expectOne('/api/v1/groups/grp-1/capability-selection');
      expect(capReq.request.headers.has('X-Merchant-Id')).toBe(false);
      capReq.flush({});

      http.get('/api/v1/orders', {}).subscribe();
      const orderReq = httpMock.expectOne('/api/v1/orders');
      expect(orderReq.request.headers.get('X-Merchant-Id')).toBe('mrc-1');
      orderReq.flush({});

      let silentResult: boolean | undefined;
      auth.verifySession({ silent: true }).subscribe((v) => (silentResult = v));
      const probe = httpMock.expectOne('/api/v1/me');
      expect(probe.request.context.get(SILENT_AUTH_CHECK)).toBe(true);
      probe.flush({}, { status: 401, statusText: 'Unauthorized' });
      expect(silentResult).toBe(false);
    });
  });

  describe('AuthorizationFacade operational view mapping', () => {
    it('maps Backend-verified operational views into permitted navigation without granting omitted permissions', () => {
      const viewsPayload: WorkspaceViews = {
        merchantId: 'mrc-1',
        storeId: null,
        groupId: 'grp-1',
        membershipId: 'mem-1',
        membershipType: 'GROUP_OWNER',
        membershipScope: 'MERCHANT',
        merchantViewAllowed: true,
        groupViewAllowed: false,
        owner: true,
        stores: [{ storeId: 'str-1', storeName: 'Cửa hàng 1' }],
        views: [
          { id: 'GROUP_WORKSPACE', actions: ['READ', 'EDIT_CAPABILITY_SELECTION'] },
          { id: 'MERCHANT_OVERVIEW', actions: ['READ'] },
          { id: 'PRODUCTS', actions: [P.PRODUCT.CATALOG, P.PRODUCT.MANAGEMENT] },
          { id: 'ORDERS', actions: [P.ORDER.DIRECTORY] },
        ],
      };

      const apiMock = { get: vi.fn().mockReturnValue(of(viewsPayload)) };
      const authStub = {
        sessionIdentity: () => 'owner@baothanh.vn:mrc-1',
        activeMerchantId: () => 'mrc-1',
        selectMerchant: () => true,
        workspace: { invalidateRequests: vi.fn(), setContext: vi.fn(), syncResolvedStore: vi.fn() },
      };

      TestBed.configureTestingModule({
        providers: [
          { provide: ApiService, useValue: apiMock },
          { provide: AuthService, useValue: authStub },
        ],
      });

      const facade = TestBed.inject(AuthorizationFacade);
      facade.ensureLoaded().subscribe();

      expect(facade.ready()).toBe(true);
      expect(facade.hasView('MERCHANT_OVERVIEW')).toBe(true);
      expect(facade.can(P.PRODUCT.MANAGEMENT)).toBe(true);
      expect(facade.can(P.ORDER.DIRECTORY)).toBe(true);
      expect(facade.can(P.FINANCE.PAYMENT_CONFIGURATION)).toBe(false);
      expect(facade.can('EDIT_CAPABILITY_SELECTION')).toBe(false);

      const routes = facade.commands().map((c) => c.route);
      expect(routes).toContain('/dashboard/overview');
      expect(routes).toContain('/dashboard/products/list');
      expect(routes).toContain('/dashboard/orders/list');
      expect(routes).not.toContain('/dashboard/settlements/bank-account-and-pos');
    });

    it('clears stale MERCHANT views and reloads STORE views immediately on Store switch within 15s cache window', () => {
      const merchantViews = {
        merchantId: 'mrc-1',
        storeId: null,
        groupId: 'grp-1',
        membershipId: 'mem-1',
        membershipType: 'GROUP_OWNER',
        membershipScope: 'MERCHANT',
        merchantViewAllowed: true,
        groupViewAllowed: false,
        owner: true,
        stores: [{ storeId: 'str-1', storeName: 'Cửa hàng 1' }],
        views: [
          { id: 'MERCHANT_OVERVIEW', actions: ['READ'] },
          { id: 'STORES', actions: [P.STORE.DIRECTORY] },
        ],
      };
      const storeViews = {
        ...merchantViews,
        storeId: 'str-1',
        membershipScope: 'STORE',
        views: [
          { id: 'STORE_OVERVIEW', actions: ['READ'] },
          { id: 'POS', actions: [P.ORDER.POS_OPERATION] },
          { id: 'PRODUCTS', actions: [P.PRODUCT.CATALOG] },
          { id: 'PRICING', actions: [P.PRICING.CATALOG] },
        ],
      };

      const apiMock = {
        get: vi.fn((_url: string, params?: Record<string, unknown>) =>
          of(params?.['storeId'] === 'str-1' ? storeViews : merchantViews),
        ),
      };
      const authStub = {
        sessionIdentity: () => 'owner@baothanh.vn:mrc-1',
        activeMerchantId: () => 'mrc-1',
        selectMerchant: () => true,
        workspace: { invalidateRequests: vi.fn(), setContext: vi.fn(), syncResolvedStore: vi.fn() },
      };

      TestBed.configureTestingModule({
        providers: [
          { provide: ApiService, useValue: apiMock },
          { provide: AuthService, useValue: authStub },
        ],
      });

      const facade = TestBed.inject(AuthorizationFacade);
      facade.ensureLoaded().subscribe();
      expect(facade.hasView('MERCHANT_OVERVIEW')).toBe(true);
      expect(facade.can(P.ORDER.POS_OPERATION)).toBe(false);

      // Simulate immediate Store switch inside the 15s cache window
      facade.invalidate();
      facade.context.setCurrentStore('str-1');
      facade.ensureLoaded().subscribe();

      expect(facade.hasView('STORE_OVERVIEW')).toBe(true);
      expect(facade.can(P.ORDER.POS_OPERATION)).toBe(true);
      expect(facade.landingRoute()).toBe('/dashboard/workspace');
    });
  });

  describe('LandingV5Component session-aware CTA', () => {
    it('probes session silently on init and adapts CTAs for unauthenticated, SETUP_AVAILABLE, and GROUP_WORKSPACE_READY states', () => {
      const currentAuthState = signal<AuthState>(AuthState.UNAUTHENTICATED);
      const sessionStatus = signal<OnboardingVerifyResponse['sessionStatus']>(undefined);
      const activeMerchantId = signal<string | null>(null);
      const authMock = {
        currentAuthState,
        sessionStatus,
        activeMerchantId,
        verifySession: vi.fn().mockReturnValue(of(false)),
        logout: vi.fn(),
      };

      TestBed.configureTestingModule({
        imports: [LandingV5Component],
        providers: [
          provideRouter([]),
          { provide: AuthService, useValue: authMock },
        ],
      });

      const router = TestBed.inject(Router);
      const navSpy = vi.spyOn(router, 'navigate').mockResolvedValue(true);
      const fixture = TestBed.createComponent(LandingV5Component);
      const cmp = fixture.componentInstance;
      fixture.detectChanges();

      expect(authMock.verifySession).toHaveBeenCalledWith({ silent: true });
      expect(cmp.primaryCtaLabel()).toBe('Đăng nhập');
      expect(cmp.secondaryCtaLabel()).toBe('Thiết lập kinh doanh');

      sessionStatus.set('SETUP_AVAILABLE');
      expect(cmp.primaryCtaLabel()).toBe('Tiếp tục thiết lập');
      expect(cmp.secondaryCtaLabel()).toBe('Đăng xuất');
      cmp.onLoginCta();
      expect(navSpy).toHaveBeenCalledWith(['/setup-wizard']);

      currentAuthState.set(AuthState.AUTHENTICATED);
      sessionStatus.set('GROUP_WORKSPACE_READY');
      expect(cmp.primaryCtaLabel()).toBe('Vào không gian làm việc');
      expect(cmp.secondaryCtaLabel()).toBe('Hệ thống kinh doanh');
      cmp.onLoginCta();
      expect(navSpy).toHaveBeenCalledWith(['/workspace-start']);
    });
  });
});
