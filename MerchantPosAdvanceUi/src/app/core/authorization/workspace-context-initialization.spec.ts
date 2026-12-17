import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { TestBed } from '@angular/core/testing';
import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { AuthInterceptor } from '../auth.interceptor';
import { AuthService, OnboardingVerifyResponse } from '../services/merchants/auth.service';
import { AuthorizationFacade } from './authorization.facade';
import { WorkspaceViews } from './authorization.model';
import { PERMISSIONS as P } from './permissions';
import { policyForRoute } from '../../layouts/dashboard_layout/models/dashboard.navigation';

describe('BUG-IAM-009/010 — Membership Domain & Workspace Context Initialization (CTX-01..CTX-16)', () => {
  let auth: AuthService;
  let facade: AuthorizationFacade;
  let httpMock: HttpTestingController;
  let http: HttpClient;

  beforeEach(() => {
    sessionStorage.clear();
    localStorage.clear();
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(withInterceptors([AuthInterceptor])),
        provideHttpClientTesting(),
        provideRouter([]),
      ],
    });
    auth = TestBed.inject(AuthService);
    facade = TestBed.inject(AuthorizationFacade);
    httpMock = TestBed.inject(HttpTestingController);
    http = TestBed.inject(HttpClient);
  });

  afterEach(() => {
    httpMock.verify();
    sessionStorage.clear();
    localStorage.clear();
  });

  const storeStaffViews = (overrides: Partial<WorkspaceViews> = {}): WorkspaceViews => ({
    merchantId: 'mrc-1',
    storeId: 'str-2',
    groupId: null,
    membershipId: 'mem-store-1',
    membershipType: 'STORE_STAFF',
    membershipDomain: 'STORE',
    membershipScope: 'STORE',
    merchantViewAllowed: false,
    businessViewAllowed: false,
    owner: false,
    stores: [{ storeId: 'str-2', storeName: 'Chi Nhánh Test E2E 2' }],
    views: [
      { id: 'STORE_OVERVIEW', actions: [] },
      { id: 'POS', actions: [P.ORDER.POS_OPERATION] },
    ],
    ...overrides,
  });

  it('CTX-01 & CTX-05 & CTX-16: STORE-domain staff initializes Store Context in 1 views request, attaches canonical headers, and exposes STORE_OVERVIEW + POS_OPERATION', () => {
    const meResponse: OnboardingVerifyResponse = {
      sessionStatus: 'WORKSPACE_READY',
      hasMerchant: true,
      activeMerchantId: 'mrc-1',
      merchantData: { email: 'staff-qa02-1@example.test', username: 'Staff QA02' },
      workspaces: [
        {
          merchantId: 'mrc-1',
          displayName: 'Cửa Hàng Test E2E',
          membershipId: 'mem-store-1',
          membershipType: 'STORE_STAFF',
          membershipDomain: 'STORE',
          storeId: 'str-2',
        },
      ],
    };

    auth.verifySession().subscribe();
    const meReq = httpMock.expectOne('/api/v1/me');
    expect(meReq.request.headers.has('X-Membership-Domain')).toBe(false);
    meReq.flush(meResponse);

    TestBed.tick();
    const viewsReq = httpMock.expectOne('/api/v1/authorization/views?storeId=str-2');
    expect(viewsReq.request.headers.get('X-Merchant-Id')).toBe('mrc-1');
    expect(viewsReq.request.headers.get('X-Membership-Domain')).toBe('STORE');
    expect(viewsReq.request.headers.get('X-Membership-Id')).toBe('mem-store-1');
    expect(viewsReq.request.headers.get('X-Store-Id')).toBe('str-2');
    viewsReq.flush(storeStaffViews());
    TestBed.tick();

    // Không phát sinh request views thứ 2 (không loop).
    httpMock.expectNone(req => req.url === '/api/v1/authorization/views');
    expect(facade.ready()).toBe(true);
    expect(facade.errorMessage()).toBeNull();
    expect(facade.context.currentStoreId()).toBe('str-2');
    expect(facade.context.currentStoreName()).toBe('Chi Nhánh Test E2E 2');
    expect(facade.hasView('STORE_OVERVIEW')).toBe(true);
    expect(facade.can(P.ORDER.POS_OPERATION)).toBe(true);
    expect(facade.landingRoute()).toBe('/dashboard/workspace');
    expect(facade.visibleNavigation().some((item) => item.id === 'store-overview')).toBe(true);

    // CTX-15: Không được phép vào chức năng quản trị nhân viên/cửa hàng.
    expect(facade.canAccess(policyForRoute('/dashboard/staff/invitations', 'STORE'))).toBe(false);
    expect(facade.canAccess(policyForRoute('/dashboard/stores/list', 'STORE'))).toBe(false);

    // Request nghiệp vụ tiếp theo gửi cùng bộ selector đã xác minh.
    http.get('/api/v1/orders').subscribe();
    const bizReq = httpMock.expectOne('/api/v1/orders');
    expect(bizReq.request.headers.get('X-Membership-Domain')).toBe('STORE');
    expect(bizReq.request.headers.get('X-Merchant-Id')).toBe('mrc-1');
    expect(bizReq.request.headers.get('X-Membership-Id')).toBe('mem-store-1');
    expect(bizReq.request.headers.get('X-Store-Id')).toBe('str-2');
    bizReq.flush({});
  });

  it('CTX-02: MERCHANT-domain staff with STORE scope sends X-Membership-Domain=MERCHANT and initializes unique Store without loop', () => {
    const meResponse: OnboardingVerifyResponse = {
      sessionStatus: 'WORKSPACE_READY',
      hasMerchant: true,
      activeMerchantId: 'mrc-1',
      merchantData: { email: 'staff-qa02-fresh@example.test', username: 'Fresh Staff' },
      workspaces: [
        {
          merchantId: 'mrc-1',
          displayName: 'Cửa Hàng Test E2E',
          membershipId: 'mem-mrc-store',
          membershipType: 'MERCHANT_STAFF',
          membershipDomain: 'MERCHANT',
          storeId: 'str-2',
        },
      ],
    };

    auth.verifySession().subscribe();
    httpMock.expectOne('/api/v1/me').flush(meResponse);
    TestBed.tick();

    const viewsReq = httpMock.expectOne('/api/v1/authorization/views?storeId=str-2');
    expect(viewsReq.request.headers.get('X-Membership-Domain')).toBe('MERCHANT');
    expect(viewsReq.request.headers.get('X-Membership-Id')).toBe('mem-mrc-store');
    expect(viewsReq.request.headers.get('X-Store-Id')).toBe('str-2');
    viewsReq.flush(
      storeStaffViews({
        membershipId: 'mem-mrc-store',
        membershipType: 'MERCHANT_STAFF',
        membershipDomain: 'MERCHANT',
      }),
    );
    TestBed.tick();

    httpMock.expectNone(req => req.url === '/api/v1/authorization/views');
    expect(facade.ready()).toBe(true);
    expect(facade.context.currentStoreId()).toBe('str-2');
    expect(facade.landingRoute()).toBe('/dashboard/workspace');
  });

  it('CTX-06: rejects views response when requested Store differs from returned Store or initial store resolution is ambiguous', () => {
    auth.verifySession().subscribe();
    httpMock.expectOne('/api/v1/me').flush({
      sessionStatus: 'WORKSPACE_READY',
      hasMerchant: true,
      activeMerchantId: 'mrc-1',
      merchantData: { email: 'owner@example.test', username: 'Owner' },
      workspaces: [
        {
          merchantId: 'mrc-1',
          displayName: 'Merchant 1',
          membershipId: 'mem-owner',
          membershipType: 'MERCHANT_OWNER',
          membershipDomain: 'MERCHANT',
          storeId: null,
        },
      ],
    });
    TestBed.tick();

    // Tải ban đầu phạm vi MERCHANT thành công.
    httpMock.expectOne('/api/v1/authorization/views').flush({
      merchantId: 'mrc-1',
      storeId: null,
      groupId: null,
      membershipId: 'mem-owner',
      membershipType: 'MERCHANT_OWNER',
      membershipDomain: 'MERCHANT',
      membershipScope: 'MERCHANT',
      merchantViewAllowed: true,
      businessViewAllowed: false,
      owner: true,
      stores: [
        { storeId: 'str-1', storeName: 'Store 1' },
        { storeId: 'str-2', storeName: 'Store 2' },
      ],
      views: [{ id: 'MERCHANT_OVERVIEW', actions: [] }],
    });
    TestBed.tick();
    expect(facade.ready()).toBe(true);

    // Chọn str-1 nhưng Backend trả về str-2 -> phải từ chối fail-closed!
    facade.context.setCurrentStore('str-1');
    TestBed.tick();
    const switchedReq = httpMock.expectOne('/api/v1/authorization/views?storeId=str-1');
    expect(switchedReq.request.headers.get('X-Store-Id')).toBe('str-1');
    switchedReq.flush(
      storeStaffViews({
        membershipId: 'mem-owner',
        membershipType: 'MERCHANT_OWNER',
        membershipDomain: 'MERCHANT',
        storeId: 'str-2',
      }),
    );
    TestBed.tick();

    expect(facade.ready()).toBe(false);
    expect(facade.errorMessage()).toContain('Không thể xác minh quyền truy cập');
  });

  it('CTX-07: rejects views response whose membershipDomain mismatches active workspace domain', () => {
    auth.verifySession().subscribe();
    httpMock.expectOne('/api/v1/me').flush({
      sessionStatus: 'WORKSPACE_READY',
      hasMerchant: true,
      activeMerchantId: 'mrc-1',
      merchantData: { email: 'staff@example.test', username: 'Staff' },
      workspaces: [
        {
          merchantId: 'mrc-1',
          displayName: 'Merchant 1',
          membershipId: 'mem-store-1',
          membershipType: 'STORE_STAFF',
          membershipDomain: 'STORE',
          storeId: 'str-2',
        },
      ],
    });
    TestBed.tick();

    httpMock.expectOne('/api/v1/authorization/views?storeId=str-2').flush(
      storeStaffViews({ membershipDomain: 'MERCHANT' }),
    );
    TestBed.tick();

    expect(facade.ready()).toBe(false);
    expect(facade.errorMessage()).toContain('Không thể xác minh quyền truy cập');
  });

  it('CTX-10 & CTX-11: differentiates multiple Membership Domains sharing the same Merchant ID and discards stale late responses', () => {
    const multiDomainMe: OnboardingVerifyResponse = {
      sessionStatus: 'WORKSPACE_READY',
      hasMerchant: true,
      activeMerchantId: 'mrc-1',
      merchantData: { email: 'dual@example.test', username: 'Dual User' },
      workspaces: [
        {
          merchantId: 'mrc-1',
          displayName: 'Merchant 1 (Store)',
          membershipId: 'mem-store',
          membershipType: 'STORE_STAFF',
          membershipDomain: 'STORE',
          storeId: 'str-2',
        },
        {
          merchantId: 'mrc-1',
          displayName: 'Merchant 1 (Merchant)',
          membershipId: 'mem-mrc',
          membershipType: 'MERCHANT_STAFF',
          membershipDomain: 'MERCHANT',
          storeId: null,
        },
      ],
    };

    auth.verifySession().subscribe();
    httpMock.expectOne('/api/v1/me').flush(multiDomainMe);
    TestBed.tick();

    // Không tự chọn khi cùng merchantId có 2 domain khác nhau -> fail-closed yêu cầu chọn rõ ràng.
    expect(auth.activeMerchantId()).toBeNull();
    expect(auth.selectMerchant('mrc-1')).toBe(false);
    httpMock.expectNone(req => req.url === '/api/v1/authorization/views');

    // Chọn Workspace 1 (STORE domain) nhưng chưa flush phản hồi.
    expect(
      auth.selectWorkspace({
        merchantId: 'mrc-1',
        membershipDomain: 'STORE',
        membershipId: 'mem-store',
      }),
    ).toBe(true);
    TestBed.tick();
    const storeReq = httpMock.expectOne('/api/v1/authorization/views?storeId=str-2');
    expect(storeReq.request.headers.get('X-Membership-Domain')).toBe('STORE');
    expect(storeReq.request.headers.get('X-Membership-Id')).toBe('mem-store');

    // CTX-11: Chuyển sang Workspace 2 (MERCHANT domain) trong khi request của Workspace 1 chưa xong!
    expect(
      auth.selectWorkspace({
        merchantId: 'mrc-1',
        membershipDomain: 'MERCHANT',
        membershipId: 'mem-mrc',
      }),
    ).toBe(true);
    TestBed.tick();
    const mrcReq = httpMock.expectOne('/api/v1/authorization/views');
    expect(mrcReq.request.headers.get('X-Membership-Domain')).toBe('MERCHANT');
    expect(mrcReq.request.headers.get('X-Membership-Id')).toBe('mem-mrc');
    expect(mrcReq.request.headers.has('X-Store-Id')).toBe(false);

    // Phản hồi của Workspace 2 về trước -> kích hoạt ngữ cảnh MERCHANT.
    mrcReq.flush({
      merchantId: 'mrc-1',
      storeId: null,
      groupId: null,
      membershipId: 'mem-mrc',
      membershipType: 'MERCHANT_STAFF',
      membershipDomain: 'MERCHANT',
      membershipScope: 'MERCHANT',
      merchantViewAllowed: true,
      businessViewAllowed: false,
      owner: false,
      stores: [{ storeId: 'str-2', storeName: 'Store 2' }],
      views: [{ id: 'MERCHANT_OVERVIEW', actions: [] }],
    });
    TestBed.tick();

    // Phản hồi trễ của Workspace 1 về sau -> KHÔNG được ghi đè context của Workspace 2!
    if (!storeReq.cancelled) {
      storeReq.flush(storeStaffViews({ membershipId: 'mem-store', membershipDomain: 'STORE' }));
      TestBed.tick();
    }

    expect(facade.ready()).toBe(true);
    expect(facade.membershipId()).toBe('mem-mrc');
    expect(facade.hasView('MERCHANT_OVERVIEW')).toBe(true);
    expect(facade.hasView('STORE_OVERVIEW')).toBe(false);
    expect(facade.context.currentStoreId()).toBeNull();
  });

  it('CTX-12: refresh restores exact saved Membership Domain & Workspace and logout clears state', () => {
    const multiDomainMe: OnboardingVerifyResponse = {
      sessionStatus: 'WORKSPACE_READY',
      hasMerchant: true,
      activeMerchantId: null,
      merchantData: { email: 'dual@example.test', username: 'Dual User' },
      workspaces: [
        {
          merchantId: 'mrc-1',
          displayName: 'Merchant 1 (Store)',
          membershipId: 'mem-store',
          membershipType: 'STORE_STAFF',
          membershipDomain: 'STORE',
          storeId: 'str-2',
        },
        {
          merchantId: 'mrc-1',
          displayName: 'Merchant 1 (Merchant)',
          membershipId: 'mem-mrc',
          membershipType: 'MERCHANT_STAFF',
          membershipDomain: 'MERCHANT',
          storeId: null,
        },
      ],
    };

    auth.verifySession().subscribe();
    httpMock.expectOne('/api/v1/me').flush(multiDomainMe);
    expect(
      auth.selectWorkspace({
        merchantId: 'mrc-1',
        membershipDomain: 'STORE',
        membershipId: 'mem-store',
      }),
    ).toBe(true);
    TestBed.tick();
    httpMock
      .expectOne('/api/v1/authorization/views?storeId=str-2')
      .flush(storeStaffViews({ membershipId: 'mem-store', membershipDomain: 'STORE' }));
    TestBed.tick();

    // Giả lập F5 refresh: xóa state in-memory + tick để effect dọn cache cũ, sau đó verifySession đọc lại khóa composite từ sessionStorage.
    auth.workspace.selectWorkspace(null);
    TestBed.tick();
    expect(facade.ready()).toBe(false);
    httpMock.expectNone(req => req.url === '/api/v1/authorization/views');

    auth.verifySession().subscribe();
    httpMock.expectOne('/api/v1/me').flush(multiDomainMe);
    TestBed.tick();

    expect(auth.activeMembershipDomain()).toBe('STORE');
    expect(auth.activeMembershipId()).toBe('mem-store');
    expect(auth.workspace.storeId()).toBe('str-2');
    const reloadReq = httpMock.expectOne('/api/v1/authorization/views?storeId=str-2');
    expect(reloadReq.request.headers.get('X-Membership-Domain')).toBe('STORE');
    expect(reloadReq.request.headers.get('X-Membership-Id')).toBe('mem-store');
    expect(reloadReq.request.headers.get('X-Store-Id')).toBe('str-2');
    reloadReq.flush(storeStaffViews({ membershipId: 'mem-store', membershipDomain: 'STORE' }));
    TestBed.tick();
    expect(facade.ready()).toBe(true);
  });

  it('CTX-03: GROUP_OWNER sends X-Membership-Domain=GROUP without X-Store-Id at Merchant level and syncs X-Store-Id on Store switch', () => {
    auth.verifySession().subscribe();
    httpMock.expectOne('/api/v1/me').flush({
      sessionStatus: 'GROUP_WORKSPACE_READY',
      hasMerchant: true,
      activeMerchantId: null,
      groupId: 'grp-1',
      groupName: 'Hệ Thống Test E2E',
      merchantData: { email: 'owner@example.test', username: 'Owner' },
      workspaces: [
        {
          merchantId: 'mrc-1',
          displayName: 'Cửa Hàng Test E2E',
          membershipId: 'mem-group',
          membershipType: 'GROUP_OWNER',
          membershipDomain: 'GROUP',
          storeId: null,
        },
      ],
    });
    TestBed.tick();
    expect(auth.activeMerchantId()).toBeNull();
    // Group is a valid first-class context; capture its single initial request.
    const groupReq = httpMock.expectOne('/api/v1/authorization/views');
    expect(groupReq.request.headers.has('X-Merchant-Id')).toBe(false);
    expect(groupReq.request.headers.has('X-Store-Id')).toBe(false);

    expect(auth.selectMerchant('mrc-1')).toBe(true);
    TestBed.tick();
    const mrcViews = httpMock.expectOne('/api/v1/authorization/views');
    expect(mrcViews.request.headers.get('X-Membership-Domain')).toBe('GROUP');
    expect(mrcViews.request.headers.get('X-Membership-Id')).toBe('mem-group');
    expect(mrcViews.request.headers.get('X-Merchant-Id')).toBe('mrc-1');
    expect(mrcViews.request.headers.has('X-Store-Id')).toBe(false);
    mrcViews.flush({
      merchantId: 'mrc-1',
      storeId: null,
      groupId: 'grp-1',
      membershipId: 'mem-group',
      membershipType: 'GROUP_OWNER',
      membershipDomain: 'GROUP',
      membershipScope: 'MERCHANT',
      merchantViewAllowed: true,
      businessViewAllowed: false,
      owner: true,
      stores: [{ storeId: 'str-2', storeName: 'Chi Nhánh Test E2E 2' }],
      views: [{ id: 'MERCHANT_OVERVIEW', actions: [] }],
    });
    TestBed.tick();
    expect(facade.ready()).toBe(true);

    // A late Group response must not replace the newly verified Merchant.
    if (!groupReq.cancelled) {
      groupReq.flush({ merchantId: null, storeId: null, groupId: 'grp-1',
        membershipId: 'mem-group', membershipType: 'GROUP_OWNER', membershipDomain: 'GROUP',
        membershipScope: 'GROUP', merchantViewAllowed: false, businessViewAllowed: true,
        owner: true, stores: [], views: [{ id: 'GROUP_WORKSPACE', actions: [] }] });
      TestBed.tick();
    }
    expect(facade.ready()).toBe(true);
    expect(facade.merchantId()).toBe('mrc-1');
    httpMock.expectNone(req => req.url === '/api/v1/authorization/views');

    // Chuyển sang Store -> gắn X-Store-Id.
    facade.context.setCurrentStore('str-2');
    TestBed.tick();
    const storeViews = httpMock.expectOne('/api/v1/authorization/views?storeId=str-2');
    expect(storeViews.request.headers.get('X-Membership-Domain')).toBe('GROUP');
    expect(storeViews.request.headers.get('X-Store-Id')).toBe('str-2');
    storeViews.flush({
      merchantId: 'mrc-1',
      storeId: 'str-2',
      groupId: 'grp-1',
      membershipId: 'mem-group',
      membershipType: 'GROUP_OWNER',
      membershipDomain: 'GROUP',
      membershipScope: 'STORE',
      merchantViewAllowed: true,
      businessViewAllowed: false,
      owner: true,
      stores: [{ storeId: 'str-2', storeName: 'Chi Nhánh Test E2E 2' }],
      views: [{ id: 'STORE_OVERVIEW', actions: [] }],
    });
    TestBed.tick();
    expect(facade.ready()).toBe(true);
    expect(facade.context.currentStoreId()).toBe('str-2');

    // Quay lại phạm vi Merchant -> xóa X-Store-Id.
    facade.context.selectMerchantScope();
    TestBed.tick();
    const backToMerchant = httpMock.expectOne('/api/v1/authorization/views');
    expect(backToMerchant.request.headers.has('X-Store-Id')).toBe(false);
    backToMerchant.flush({
      merchantId: 'mrc-1',
      storeId: null,
      groupId: 'grp-1',
      membershipId: 'mem-group',
      membershipType: 'GROUP_OWNER',
      membershipDomain: 'GROUP',
      membershipScope: 'MERCHANT',
      merchantViewAllowed: true,
      businessViewAllowed: false,
      owner: true,
      stores: [{ storeId: 'str-2', storeName: 'Chi Nhánh Test E2E 2' }],
      views: [{ id: 'MERCHANT_OVERVIEW', actions: [] }],
    });
    TestBed.tick();
    expect(facade.ready()).toBe(true);
  });

  it('CTX-13 & CTX-14: 403 on views fails closed without infinite reload loop', () => {
    auth.verifySession().subscribe();
    httpMock.expectOne('/api/v1/me').flush({
      sessionStatus: 'WORKSPACE_READY',
      hasMerchant: true,
      activeMerchantId: 'mrc-1',
      merchantData: { email: 'revoked@example.test', username: 'Revoked' },
      workspaces: [
        {
          merchantId: 'mrc-1',
          displayName: 'Merchant 1',
          membershipId: 'mem-revoked',
          membershipType: 'STORE_STAFF',
          membershipDomain: 'STORE',
          storeId: 'str-2',
        },
      ],
    });
    TestBed.tick();

    httpMock
      .expectOne('/api/v1/authorization/views?storeId=str-2')
      .flush({ message: 'USER_CONTEXT_NOT_FOUND' }, { status: 403, statusText: 'Forbidden' });
    TestBed.tick();

    // Không tự gọi lại /api/v1/authorization/views sau khi 403.
    httpMock.expectNone(req => req.url === '/api/v1/authorization/views');
    expect(facade.ready()).toBe(false);
    expect(facade.errorMessage()).toContain('Không thể xác minh quyền truy cập');
  });
});
