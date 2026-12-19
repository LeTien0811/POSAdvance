import { TestBed } from '@angular/core/testing';
import { signal } from '@angular/core';
import { of, Subject } from 'rxjs';
import { AuthorizationFacade } from './authorization.facade';
import { AuthorizationInvalidationService } from './authorization-invalidation.service';
import { ApiService } from '../services/systems/api.service';
import { AuthService } from '../services/merchants/auth.service';
import { StoreContextService } from '../services/merchants/store-context.service';

// B01 regression: một coordinator, superseded response không emit,
// pure Group load được, thiếu groupId fail-closed. NOT_RUN tại Muse.
describe('workspace activation coordinator (real facade, deferred HTTP)', () => {
  function setup() {
    const responses: Subject<unknown>[] = [];
    const api = { get: vi.fn(() => { const s = new Subject<unknown>(); responses.push(s); return s; }) };
    const merchantId = signal<string | null>(null);
    const auth = {
      sessionIdentity: signal('owner@example.com'),
      workspaceContextKey: signal('owner@example.com|group:group-1'),
      activeMerchantId: merchantId,
      activeWorkspace: signal(null),
      groupInfo: signal({ id: 'group-1' }),
      groupWorkspace: signal({ id: 'group-1' }),
      workspace: {
        membershipDomain: signal(null), membershipId: signal(null),
        storeId: signal(null),
        invalidateRequests: vi.fn(), syncResolvedStore: vi.fn(), setContext: vi.fn(),
      },
      enterGroupSpace: vi.fn(() => merchantId.set(null)),
      selectWorkspace: vi.fn((sel: { merchantId: string }) => { merchantId.set(sel.merchantId); return true; }),
      selectMerchant: vi.fn((id: string) => { merchantId.set(id); return true; }),
    };
    const currentStoreId = signal<string | null>(null);
    const context = {
      currentStoreId, merchantId: signal<string | null>(null),
      contextType: signal('GROUP'), stores: signal([]),
      merchantViewAllowed: signal(false),
      reset: vi.fn(() => currentStoreId.set(null)),
      applyAuthorization: vi.fn((snap: { storeId: string | null }) => currentStoreId.set(snap.storeId)),
      preferredStoreId: () => null, setCurrentStore: vi.fn(() => true),
      hasSavedContextInTab: () => false, savedScopeKind: () => null, savedContext: () => null,
      clearSavedScope: vi.fn(), persistSelectedStore: vi.fn(),
    };
    TestBed.configureTestingModule({ providers: [
      { provide: ApiService, useValue: api },
      { provide: AuthService, useValue: auth },
      { provide: StoreContextService, useValue: context },
      { provide: AuthorizationInvalidationService, useValue: { denied: new Subject<number>() } },
    ]});
    return { facade: TestBed.inject(AuthorizationFacade), api, responses, auth };
  }

  const groupViews = {
    merchantId: null, storeId: null, groupId: 'group-1', membershipId: 'gm1',
    membershipDomain: 'GROUP', membershipType: 'GROUP_OWNER', membershipScope: 'GROUP',
    owner: true, merchantViewAllowed: false, groupViewAllowed: true,
    stores: [], views: [{ id: 'GROUP_WORKSPACE', actions: ['EDIT_CAPABILITY_SELECTION'] }],
  };

  // WC-03: activation cùng nhánh verify đích trước (request 1),
  // ensureLoaded mới là request 2. Helper trả verify thành công rồi
  // trả Subject của request nạp snapshot để test điều khiển tiếp.
  function passVerify(responses: Subject<unknown>[], verifyViews: unknown = groupViews) {
    const verify = responses[responses.length - 1];
    verify.next(verifyViews); verify.complete();
    return responses[responses.length - 1];
  }

  it('refresh delegates to the existing context-aware loader', () => {
    const { facade } = setup();
    const load = vi.spyOn(facade, 'ensureLoaded').mockReturnValue(of(null));
    facade.refresh().subscribe();
    expect(load).toHaveBeenCalledWith(undefined, { force: true });
  });

  it('refresh does not start another load during activation', () => {
    const { facade } = setup();
    facade.activationState.set('activating');
    const load = vi.spyOn(facade, 'ensureLoaded');
    facade.refresh().subscribe();
    expect(load).not.toHaveBeenCalled();
  });

  it('pure Group: một request, snapshot ready sau response', () => {
    const { facade, api, responses } = setup();
    const seen: unknown[] = [];
    const before = api.get.mock.calls.length;
    facade.activateGroupWorkspace().subscribe((s) => seen.push(s));
    expect(api.get.mock.calls.length).toBe(before + 1);
    const last = passVerify(responses);
    expect(api.get.mock.calls.length).toBe(before + 2);
    last.next(groupViews); last.complete();
    expect(seen.length).toBe(1);
    expect(facade.ready()).toBe(true);
    expect(facade.activationState()).toBe('idle');
  });

  it('thiếu groupId trong pure Group bị reject fail-closed', () => {
    const { facade, responses } = setup();
    const seen: unknown[] = [];
    facade.activateGroupWorkspace().subscribe((s) => seen.push(s));
    const last = passVerify(responses);
    last.next({ ...groupViews, groupId: null }); last.complete();
    expect(seen).toEqual([null]);
    expect(facade.ready()).toBe(false);
  });

  it('guard joins the in-flight explicit Store activation without loading Merchant scope', () => {
    const { facade, api, responses } = setup();
    const before = api.get.mock.calls.length;
    const activation: unknown[] = [];
    const guard: unknown[] = [];
    facade.activateWorkspace('merchant-1', 'store-1').subscribe(s => activation.push(s));
    facade.ensureLoaded().subscribe(s => guard.push(s));
    expect(api.get.mock.calls.length).toBe(before + 1);
    const last = passVerify(responses, {
      ...groupViews, merchantId: 'merchant-1', storeId: 'store-1',
      workingContext: { contextType: 'STORE', groupId: 'group-1', merchantId: 'merchant-1', storeId: 'store-1' },
    });
    expect(api.get).toHaveBeenLastCalledWith(
      '/api/v1/authorization/views', { storeId: 'store-1' }, expect.anything(), expect.anything(),
    );
    last.next({
      ...groupViews,
      merchantId: 'merchant-1', storeId: 'store-1', merchantViewAllowed: true,
      stores: [{ storeId: 'store-1', storeName: 'Store 1' }],
    });
    last.complete();
    expect(activation.length).toBe(1);
    expect(guard).toEqual(activation);
    expect(facade.ready()).toBe(true);
    expect(facade.activationState()).toBe('idle');
  });

  it('duplicate activation joins the same request and completes the shared lifecycle', () => {
    const { facade, api, responses } = setup();
    const before = api.get.mock.calls.length;
    const first = facade.activateGroupWorkspace();
    const second = facade.activateGroupWorkspace();
    expect(first).toBe(second);
    const seen: unknown[] = [];
    second.subscribe(s => seen.push(s));
    expect(api.get.mock.calls.length).toBe(before + 1);
    const last = passVerify(responses);
    last.next(groupViews); last.complete();
    expect(seen.length).toBe(1);
    expect(facade.activationState()).toBe('idle');
  });

  it('drops an in-flight result after identity changes even without another load', () => {
    const { facade, responses, auth } = setup();
    const seen: unknown[] = [];
    const before = responses.length;
    facade.activateGroupWorkspace().subscribe(s => seen.push(s));
    const last = responses[responses.length - 1];
    auth.workspaceContextKey.set('other@example.com|group:other');
    last.next(groupViews); last.complete();
    // Chỉ request verify, không phát request nạp snapshot cho phiên mới.
    expect(responses.length).toBe(before + 1);
    expect(seen).toEqual([]);
    expect(facade.ready()).toBe(false);
    expect(facade.activationState()).toBe('failed');
  });

  it('external invalidation retires the pending activation without replaying it', () => {
    const { facade, responses } = setup();
    const seen: unknown[] = [];
    const request = facade.activateGroupWorkspace();
    request.subscribe(s => seen.push(s));
    const last = responses[responses.length - 1];
    facade.invalidate();
    last.next(groupViews); last.complete();
    expect(seen).toEqual([]);
    expect(facade.ready()).toBe(false);
    expect(facade.activationState()).toBe('failed');
  });

  it('refresh bypasses the fresh Group cache and retains the verified snapshot until response', () => {
    const { facade, api, responses } = setup();
    let initial: unknown;
    facade.activateGroupWorkspace().subscribe(s => initial = s);
    const first = passVerify(responses);
    first.next(groupViews); first.complete();
    const before = api.get.mock.calls.length;
    let cached: unknown;
    facade.ensureLoaded().subscribe(s => cached = s);
    expect(cached).toBe(initial);
    expect(api.get.mock.calls.length).toBe(before);
    const seen: unknown[] = [];
    facade.refresh().subscribe(s => seen.push(s));
    expect(api.get.mock.calls.length).toBe(before + 1);
    expect(api.get).toHaveBeenLastCalledWith('/api/v1/authorization/views', {}, expect.anything(), expect.anything());
    expect(facade.ready()).toBe(true);
    const second = responses[responses.length - 1];
    second.next(groupViews); second.complete();
    expect(seen.length).toBe(1);
    expect(facade.ready()).toBe(true);
  });

  it('activation tự đổi identity khi chọn Merchant vẫn emit snapshot cho switcher', () => {
    const { facade, responses, auth } = setup();
    // workspaceContextKey thật gồm merchantId nên identity đổi ngay
    // khi selectWorkspace chạy trong activation; snapshot không bị nuốt.
    const originalSelect = auth.selectWorkspace;
    auth.selectWorkspace = vi.fn((sel: { merchantId: string }) => {
      const ok = originalSelect(sel);
      auth.workspaceContextKey.set(`owner@example.com|merchant:${sel.merchantId}`);
      return ok;
    });
    const seen: unknown[] = [];
    facade.activateWorkspace('merchant-1').subscribe(s => seen.push(s));
    // Request 1: verifyContextTarget MERCHANT; request 2: ensureLoaded.
    const verify = responses[responses.length - 1];
    verify.next({ ...groupViews, merchantId: 'merchant-1' });
    verify.complete();
    const last = responses[responses.length - 1];
    last.next({
      ...groupViews, merchantId: 'merchant-1', membershipScope: 'MERCHANT',
      merchantViewAllowed: true, stores: [], views: [{ id: 'MERCHANT_OVERVIEW', actions: [] }],
    });
    last.complete();
    expect(seen.length).toBe(1);
    expect(facade.ready()).toBe(true);
    expect(facade.activationState()).toBe('idle');
  });

  it('chuyển Group xuống Store cùng nhánh: verify xong vẫn emit và kết thúc activation', () => {
    const { facade, responses } = setup();
    const seen: unknown[] = [];
    let completed = false;
    facade.activateWorkspace('merchant-1', 'store-1').subscribe({
      next: s => seen.push(s),
      complete: () => { completed = true; },
    });
    // Request 1: verifyContextTarget STORE; request 2: ensureLoaded.
    const verify = responses[responses.length - 1];
    verify.next({
      ...groupViews, merchantId: 'merchant-1', storeId: 'store-1',
      workingContext: { contextType: 'STORE', groupId: 'group-1', merchantId: 'merchant-1', storeId: 'store-1' },
    });
    verify.complete();
    const last = responses[responses.length - 1];
    last.next({
      ...groupViews, merchantId: 'merchant-1', storeId: 'store-1', membershipScope: 'MERCHANT',
      merchantViewAllowed: true,
      stores: [{ storeId: 'store-1', storeName: 'Store 1' }],
      views: [{ id: 'MERCHANT_OVERVIEW', actions: [] }],
    });
    last.complete();
    expect(seen.length).toBe(1);
    expect(completed).toBe(true);
    expect(facade.ready()).toBe(true);
    expect(facade.activationState()).toBe('idle');
  });

  it('supports a Merchant with no Store without guessing a Store ID', () => {
    const { facade, responses } = setup();
    const seen: unknown[] = [];
    facade.activateWorkspace('merchant-1').subscribe(s => seen.push(s));
    const last = passVerify(responses, { ...groupViews, merchantId: 'merchant-1' });
    last.next({
      ...groupViews, merchantId: 'merchant-1', membershipScope: 'MERCHANT',
      merchantViewAllowed: true, stores: [], views: [{ id: 'MERCHANT_OVERVIEW', actions: [] }],
    });
    last.complete();
    expect(seen.length).toBe(1);
    expect(facade.ready()).toBe(true);
    expect(facade.activationState()).toBe('idle');
  });

  it('rejects a selected Store missing from the authoritative Store directory', () => {
    const { facade, responses } = setup();
    const seen: unknown[] = [];
    facade.activateWorkspace('merchant-1', 'store-1').subscribe(s => seen.push(s));
    const last = passVerify(responses, {
      ...groupViews, merchantId: 'merchant-1', storeId: 'store-1',
      workingContext: { contextType: 'STORE', groupId: 'group-1', merchantId: 'merchant-1', storeId: 'store-1' },
    });
    last.next({
      ...groupViews, merchantId: 'merchant-1', storeId: 'store-1',
      membershipScope: 'MERCHANT', merchantViewAllowed: true, stores: [],
    });
    last.complete();
    expect(seen).toEqual([null]);
    expect(facade.ready()).toBe(false);
    expect(facade.activationState()).toBe('failed');
  });

  it('superseded response không emit cho caller cũ', () => {
    const { facade, responses, auth } = setup();
    const seen: unknown[] = [];
    facade.activateGroupWorkspace().subscribe((s) => seen.push(s));
    // Activation mới supersede Group activation.
    auth.workspaceContextKey.set('owner@example.com|merchant:merchant-1');
    facade.activateWorkspace('merchant-1').subscribe(() => undefined);
    // responses[-1] là verify của Merchant activation mới, [-2] là verify Group cũ.
    const groupResponse = responses[responses.length - 2];
    groupResponse.next(groupViews); groupResponse.complete();
    expect(seen.length).toBe(0);
  });
});
