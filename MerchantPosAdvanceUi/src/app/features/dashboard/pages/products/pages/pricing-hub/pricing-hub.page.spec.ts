import { HttpContext } from '@angular/common/http';
import { WritableSignal, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { Observable, Subject, firstValueFrom, of, throwError } from 'rxjs';
import { beforeEach, describe, expect, it } from 'vitest';
import { WORKSPACE_CONTEXT_TARGET } from '../../../../../../core/auth-http-context';
import { AuthorizationFacade } from '../../../../../../core/authorization/authorization.facade';
import { WorkspaceTarget } from '../../../../../../core/authorization/authorization.model';
import { StoreContextService } from '../../../../../../core/services/merchants/store-context.service';
import { ApiService } from '../../../../../../core/services/systems/api.service';
import {
  BulkPreview,
  INCOMPLETE_PAGE_LOAD,
  PRICING_BASE_PERMISSIONS,
  PRICING_BULK_PERMISSIONS,
  PRICING_READ_PERMISSIONS,
  PRICING_SCHEDULE_PERMISSIONS,
  PricingAuditItem,
  PricingHubApi,
  PricingMatrixRow,
  PricingPage,
  PricingRow,
  ScheduledPriceItem,
  buildBulkItems,
  describePricingError,
  validatePricingForm,
} from './pricing-hub.api';
import { PricingHubPage, formatPricingMoney } from './pricing-hub.page';

const CONFIGURED: PricingRow = {
  productId: 'p-1', productName: 'Cà phê lon', sku: 'CF-LON', unitCode: 'LON',
  categoryId: 'c-1', categoryName: 'Đồ uống', storeId: null,
  productStatus: 'ACTIVE', merchantBasePrice: 15000, storeBasePrice: null,
  effectivePrice: 15000, currencyCode: 'VND', priceSource: 'MERCHANT_BASE',
  hasOverride: false, priceStatus: 'CONFIGURED', merchantId: 'm-1',
  configured: true, effectiveTier: 'MERCHANT_BASE',
  displayStatus: 'CONFIGURED', editable: true, schedulable: true,
  disabledReason: null, nextSchedule: null,
  merchantBaseVersion: 3, storeBaseVersion: null,
};
const ZERO: PricingRow = {
  ...CONFIGURED, productId: 'p-2', productName: 'Khăn lạnh', sku: 'KL',
  unitCode: 'CAI', merchantBasePrice: 0, effectivePrice: 0,
  merchantBaseVersion: 1,
};
const NOT_CONFIGURED: PricingRow = {
  ...CONFIGURED, productId: 'p-1', unitCode: 'THUNG',
  merchantBasePrice: null, effectivePrice: null, priceSource: 'NONE',
  priceStatus: 'PRICE_NOT_CONFIGURED', configured: false,
  effectiveTier: null, displayStatus: 'PRICE_NOT_CONFIGURED',
  merchantBaseVersion: null,
};
const MATRIX_NOT_APPLICABLE: PricingMatrixRow = {
  productId: 'p-1', productName: 'Cà phê lon', sku: 'CF-LON',
  unitCode: 'LON', categoryName: 'Đồ uống', merchantBasePrice: null,
  storePrices: {
    's-2': {
      storeId: 's-2', storeName: 'Điểm 2', price: null,
      isOverride: false, priceSource: 'NOT_APPLICABLE', status: null,
    },
  },
};
const WORKSPACE = { type: 'MERCHANT', id: 'm-1' } as const;

describe('PricingHubApi contract 2b', () => {
  let api: PricingHubApi;
  let calls: {
    method: string; url: string; body?: unknown; params?: unknown;
    context?: HttpContext;
  }[];
  let malformed = false;

  beforeEach(() => {
    calls = [];
    malformed = false;
    const scheduleFixture = {
      id: 'sch-1', merchantId: 'm-1', storeId: 's-1',
      merchantProductId: 'p-1', productId: 'p-1', unitCode: 'THUNG',
      pricingMode: 'MANUAL', baseSalePrice: 300000,
      startsAt: '2026-12-20T08:00:00', endsAt: '2026-12-21T08:00:00',
      status: 'DRAFT', version: 1, displayStatus: 'DRAFT',
      editable: true, disabledReason: null,
    };
    const fixtureFor = (method: string, url: string): unknown => {
      if (malformed) return { data: { unexpected: true } };
      if (url.includes('/bulk/preview')) {
        return { data: {
          totalCount: 1, validCount: 1, invalidCount: 0,
          items: [{
            productId: 'p-1', productName: 'Cà phê lon', sku: 'CF-LON',
            currentPrice: 15000, newPrice: 16000, diffAmount: 1000,
            diffPercent: 6.67, valid: true, validationError: null,
            storeId: null, unitCode: 'LON',
          }],
        } };
      }
      if (url.includes('/bulk/commit')) {
        return { data: {
          committedCount: 1, committedAt: '2026-12-19T21:00:00',
          status: 'SUCCESS', message: 'ok',
        } };
      }
      if (url.includes('/catalog/prices/schedules')) {
        return { data: scheduleFixture };
      }
      if (url.includes('/catalog/prices/base/')) {
        return { data: {
          id: 'base-1', productId: 'p-1', unitCode: 'LON',
          baseSalePrice: 0, currencyCode: 'VND', status: 'ACTIVE',
          version: 4,
        } };
      }
      if (url.includes('/workspace-targets')) {
        return { data: {
          items: [{ type: 'MERCHANT', id: 'm-2', name: 'Chuỗi 2',
            merchantId: 'm-2', merchantName: 'Chuỗi 2' }],
          page: 0, size: 100, totalElements: 1,
        } };
      }
      if (url.includes('/api/v1/categories')) {
        return { data: {
          content: [{ categoryId: 'c-1', name: 'Đồ uống', code: 'DU' }],
          totalElements: 1,
        } };
      }
      if (method === 'GET') {
        return { data: { content: [CONFIGURED], totalElements: 1 } };
      }
      return { data: 'ok' };
    };
    const record = (method: string) =>
      (url: string, a?: unknown, h?: unknown, o?: { context?: HttpContext }) => {
        // ApiService.delete(path, headers, options): context ở tham số 3;
        // get/post/put(path, params|body, headers, options): tham số 4.
        const options = (method === 'DELETE' ? h : o) as
          { context?: HttpContext } | undefined;
        calls.push({
          method, url,
          body: method === 'GET' || method === 'DELETE' ? undefined : a,
          params: method === 'GET' ? a : undefined,
          context: options?.context,
        });
        return of(fixtureFor(method, url));
      };
    TestBed.configureTestingModule({
      providers: [{
        provide: ApiService,
        useValue: {
          get: record('GET'), post: record('POST'),
          put: record('PUT'), delete: record('DELETE'),
        },
      }],
    });
    api = TestBed.inject(PricingHubApi);
  });

  it('listPrices sends literal keyword/category/store/priceStatus with context target', () => {
    let page: PricingPage<PricingRow> | undefined;
    api.listPrices({ type: 'GROUP', id: 'g-1' }, {
      keyword: ' cà phê ', categoryId: 'c-1', storeId: 's-1',
      merchantId: 'm-2', priceStatus: 'NOT_CONFIGURED', page: 2, size: 20,
    }).subscribe((value) => page = value);
    expect(calls[0].url).toBe('/api/v1/pricing-management/prices');
    expect(calls[0].params).toEqual({
      priceStatus: 'NOT_CONFIGURED', page: 2, size: 20,
      keyword: 'cà phê', categoryId: 'c-1', storeId: 's-1', merchantId: 'm-2',
    });
    expect(calls[0].context?.get(WORKSPACE_CONTEXT_TARGET))
      .toEqual({ type: 'GROUP', id: 'g-1' });
    expect(page?.total).toBe(1);
  });

  it('base/schedule/bulk payloads carry productId, unitCode, expectedVersion', () => {
    api.setMerchantBase(WORKSPACE, {
      productId: 'p-1', merchantProductId: 'p-1', unitCode: 'LON',
      baseSalePrice: 0, currencyCode: 'VND', pricingMode: 'MANUAL',
      expectedVersion: 3,
    }).subscribe();
    expect(calls[0].url).toBe('/api/v1/catalog/prices/base/merchant');
    expect(calls[0].body).toMatchObject({
      productId: 'p-1', unitCode: 'LON', baseSalePrice: 0, expectedVersion: 3,
    });

    api.createSchedule(WORKSPACE, {
      storeId: 's-1', productId: 'p-1', merchantProductId: 'p-1',
      unitCode: 'THUNG', pricingMode: 'MANUAL', baseSalePrice: 300000,
      startsAt: '2026-12-20T08:00:00', endsAt: '2026-12-21T08:00:00',
      status: 'DRAFT',
    }).subscribe();
    expect(calls[1].url).toBe('/api/v1/catalog/prices/schedules');
    expect(calls[1].body).toMatchObject({ status: 'DRAFT', unitCode: 'THUNG' });

    api.scheduleAction(WORKSPACE, 'sch-1', 'early-stop', 5, '').subscribe();
    expect(calls[2].url)
      .toBe('/api/v1/catalog/prices/schedules/sch-1/early-stop?expectedVersion=5');

    api.bulkCommit(WORKSPACE, {
      items: [{
        storeId: null, productId: 'p-1', unitCode: 'LON',
        newPrice: 16000, expectedVersion: 3,
      }],
      reason: 'Điều chỉnh',
    }).subscribe();
    expect(calls[3].url).toBe('/api/v1/pricing-management/bulk/commit');
    expect((calls[3].body as { items: unknown[] }).items).toEqual([{
      storeId: null, productId: 'p-1', unitCode: 'LON',
      newPrice: 16000, expectedVersion: 3,
    }]);
    for (const call of calls) {
      expect(call.context?.get(WORKSPACE_CONTEXT_TARGET))
        .toEqual({ type: 'MERCHANT', id: 'm-1' });
    }
  });

  it('describes overlap 409 with conflicting range and duplicate bulk key', () => {
    const overlap = describePricingError({
      status: 409,
      error: {
        status: 'PRICE_SCHEDULE_OVERLAP',
        message: 'chồng lịch',
        details: {
          conflictingStartsAt: '2026-12-20T08:00',
          conflictingEndsAt: '2026-12-21T08:00',
        },
      },
    });
    expect(overlap).toContain('409');
    expect(overlap).toContain('20/12/2026');
    expect(overlap).toContain('giữ nguyên');
    const duplicate = describePricingError({
      status: 400,
      error: {
        status: 'DUPLICATE_BULK_KEY',
        details: { storeId: '', productId: 'p-1', unitCode: 'LON' },
      },
    });
    expect(duplicate).toContain('p-1');
    expect(duplicate).toContain('LON');
  });

  it('permission sets match Backend read/base/schedule/bulk', () => {
    expect([...PRICING_READ_PERMISSIONS]).toEqual(
      ['PRICING_READ', 'PRICING_MANAGE', 'PRICE_CATALOG']);
    expect([...PRICING_BASE_PERMISSIONS]).toEqual(
      ['PRICING_MANAGE', 'PRICE_MANAGEMENT']);
    expect([...PRICING_SCHEDULE_PERMISSIONS]).toContain('PRICE_SCHEDULING');
    expect([...PRICING_BULK_PERMISSIONS]).toContain('BULK_PRICE_MANAGEMENT');
  });

  it('targets/categories unwrap envelope and throw on bad shape', async () => {
    let total = -1;
    api.childMerchants({ type: 'GROUP', id: 'g-1' }, 0, 100)
      .subscribe((page) => total = page.total);
    expect(total).toBe(1);
    let categoryId = '';
    api.categories(WORKSPACE, 'MERCHANT', 0, 100)
      .subscribe((page) => categoryId = page.rows[0].categoryId);
    expect(categoryId).toBe('c-1');
    malformed = true;
    await expect(firstValueFrom(api.childMerchants(
      { type: 'GROUP', id: 'g-1' }, 0, 100)))
      .rejects.toThrow(INCOMPLETE_PAGE_LOAD);
    await expect(firstValueFrom(
      api.categories(WORKSPACE, 'MERCHANT', 0, 100)))
      .rejects.toThrow();
  });

  it('bulk/schedule responses are validated, not blindly cast', async () => {
    let preview: BulkPreview | undefined;
    api.bulkPreview(WORKSPACE, { items: [] })
      .subscribe((value) => preview = value);
    expect(preview?.validCount).toBe(1);
    malformed = true;
    await expect(firstValueFrom(
      api.bulkPreview(WORKSPACE, { items: [] })))
      .rejects.toThrow('không đúng hợp đồng');
    await expect(firstValueFrom(
      api.bulkCommit(WORKSPACE, { items: [] })))
      .rejects.toThrow('không đúng hợp đồng');
    await expect(firstValueFrom(api.createSchedule(WORKSPACE, {
      productId: 'p-1', merchantProductId: 'p-1', unitCode: 'LON',
      pricingMode: 'MANUAL', baseSalePrice: 1,
      startsAt: '2026-12-20T08:00:00', endsAt: '2026-12-21T08:00:00',
      status: 'DRAFT',
    }))).rejects.toThrow('không đúng hợp đồng');
  });
});

describe('pricing form and bulk helpers', () => {
  it('price 0 is configured, distinct from not configured', () => {
    expect(ZERO.configured).toBe(true);
    expect(formatPricingMoney(ZERO.effectivePrice, 'VND')).toBe('0 VND');
    expect(NOT_CONFIGURED.configured).toBe(false);
    expect(MATRIX_NOT_APPLICABLE.storePrices?.['s-2'].priceSource)
      .toBe('NOT_APPLICABLE');
    expect(MATRIX_NOT_APPLICABLE.storePrices?.['s-2'].status).toBeNull();
    expect(formatPricingMoney(NOT_CONFIGURED.effectivePrice, 'VND')).toBe('—');
    expect(validatePricingForm({
      price: 0, scheduled: false, startsAt: '', endsAt: '',
      scope: 'MERCHANT', scopeStoreId: '',
    })).toBe('');
    expect(validatePricingForm({
      price: -1, scheduled: false, startsAt: '', endsAt: '',
      scope: 'MERCHANT', scopeStoreId: '',
    })).toContain('không được âm');
    expect(validatePricingForm({
      price: 1000, scheduled: true,
      startsAt: '2026-12-21T08:00', endsAt: '2026-12-20T08:00',
      scope: 'MERCHANT', scopeStoreId: '',
    })).toContain('kết thúc phải sau');
  });

  it('buildBulkItems carries expectedVersion and blocks duplicate pairs', () => {
    const built = buildBulkItems({
      rows: [CONFIGURED, ZERO], scope: 'MERCHANT', storeId: '',
      adjustmentType: 'SET_FIXED_PRICE', adjustmentValue: 20000,
      roundingMode: 'NONE',
    });
    expect(built.error).toBe('');
    expect(built.items).toEqual([
      {
        storeId: null, productId: 'p-1', unitCode: 'LON',
        newPrice: 20000, expectedVersion: 3,
      },
      {
        storeId: null, productId: 'p-2', unitCode: 'CAI',
        newPrice: 20000, expectedVersion: 1,
      },
    ]);
    const duplicate = buildBulkItems({
      rows: [CONFIGURED, CONFIGURED], scope: 'MERCHANT', storeId: '',
      adjustmentType: 'SET_FIXED_PRICE', adjustmentValue: 20000,
      roundingMode: 'NONE',
    });
    expect(duplicate.error).toContain('Trùng cặp');
    expect(duplicate.items).toEqual([]);
  });
});

/** API giả điều khiển bằng Subject để kiểm chứng guard FE. */
class FakePricingHubApi {
  readonly listCalls: unknown[] = [];
  readonly listRequests: Subject<PricingPage<PricingRow>>[] = [];
  readonly saveRequests: Subject<unknown>[] = [];
  readonly bulkPreviewRequests: Subject<BulkPreview>[] = [];
  saveError: unknown = null;
  categoriesError = false;

  listPrices(_workspace: unknown, query: unknown): Observable<PricingPage<PricingRow>> {
    this.listCalls.push(query);
    const subject = new Subject<PricingPage<PricingRow>>();
    this.listRequests.push(subject);
    return subject;
  }
  scheduled(): Observable<PricingPage<ScheduledPriceItem>> {
    return of<PricingPage<ScheduledPriceItem>>({ rows: [], total: 0 });
  }
  matrix(): Observable<PricingPage<PricingMatrixRow>> {
    return of<PricingPage<PricingMatrixRow>>({ rows: [], total: 0 });
  }
  categories(): Observable<PricingPage<{ categoryId: string; name: string }>> {
    if (this.categoriesError) {
      return throwError(() => ({ status: 500, error: { message: 'lỗi' } }));
    }
    return of({ rows: [{ categoryId: 'c-1', name: 'Đồ uống' }], total: 1 });
  }
  childMerchants(): Observable<PricingPage<WorkspaceTarget>> {
    return of<PricingPage<WorkspaceTarget>>({ rows: [], total: 0 });
  }
  childStores(): Observable<PricingPage<WorkspaceTarget>> {
    return of<PricingPage<WorkspaceTarget>>({ rows: [], total: 0 });
  }
  auditHistory(): Observable<PricingPage<PricingAuditItem>> {
    return of<PricingPage<PricingAuditItem>>({ rows: [], total: 0 });
  }
  setMerchantBase(_workspace: unknown, payload: unknown): Observable<unknown> {
    this.saveCalls.push(payload);
    if (this.saveError) return throwError(() => this.saveError);
    const subject = new Subject<unknown>();
    this.saveRequests.push(subject);
    return subject;
  }
  setStoreBase(_workspace: unknown, payload: unknown): Observable<unknown> {
    return this.setMerchantBase(_workspace, payload);
  }
  createSchedule(_workspace: unknown, payload: unknown): Observable<never> {
    this.saveCalls.push(payload);
    if (this.saveError) return throwError(() => this.saveError);
    const subject = new Subject<never>();
    this.saveRequests.push(subject as Subject<unknown>);
    return subject;
  }
  readonly saveCalls: unknown[] = [];
  bulkPreview(): Observable<BulkPreview> {
    const subject = new Subject<BulkPreview>();
    this.bulkPreviewRequests.push(subject);
    return subject;
  }
  bulkCommit(): Observable<{ committedCount: number; message: string }> {
    return of({ committedCount: 1, message: 'Đã điều chỉnh 1 giá.' });
  }
}

describe('PricingHubPage WorkingContext matrix and guards', () => {
  let api: FakePricingHubApi;
  let contextType: WritableSignal<string>;
  let workingContext: WritableSignal<unknown>;

  function createPage(
    type: 'GROUP' | 'MERCHANT' | 'STORE',
  ): PricingHubPage {
    api = new FakePricingHubApi();
    contextType = signal<string>(type);
    workingContext = signal<unknown>({
      contextType: type,
      groupId: type === 'GROUP' ? 'g-1' : null,
      merchantId: type === 'MERCHANT' ? 'm-1' : null,
      storeId: type === 'STORE' ? 's-1' : null,
    });
    TestBed.configureTestingModule({
      providers: [
        { provide: PricingHubApi, useValue: api },
        {
          provide: AuthorizationFacade,
          useValue: { ready: signal(true), canAny: () => true },
        },
        {
          provide: StoreContextService,
          useValue: {
            contextType,
            workingContext,
            groupId: signal('g-1'),
            merchantId: signal('m-1'),
            currentStoreId: signal('s-1'),
            currentStoreName: signal('Điểm 1'),
            stores: signal([{ storeId: 's-1', storeName: 'Điểm 1' }]),
          },
        },
      ],
    });
    const page = TestBed.runInInjectionContext(() => new PricingHubPage());
    TestBed.flushEffects();
    return page;
  }

  it('MERCHANT loads rows, price 0 configured vs not configured row', () => {
    const page = createPage('MERCHANT');
    expect(api.listCalls.length).toBe(1);
    expect((api.listCalls[0] as { priceStatus: string }).priceStatus)
      .toBe('ALL');
    api.listRequests[0].next({
      rows: [CONFIGURED, ZERO, NOT_CONFIGURED], total: 3,
    });
    expect(page.rows()[1].configured).toBe(true);
    expect(page.rows()[1].effectivePrice).toBe(0);
    expect(page.rows()[2].configured).toBe(false);
    expect(page.rows()[2].effectivePrice).toBeNull();
    expect(page.canRead()).toBe(true);
    expect(page.canManageBase()).toBe(true);
    expect(page.canManageSchedule()).toBe(true);
    expect(page.rowWritable(CONFIGURED)).toBe(true);
  });

  it('NOT_CONFIGURED filter resets page and pages server-side', () => {
    const page = createPage('MERCHANT');
    api.listRequests[0].next({ rows: [CONFIGURED], total: 60 });
    page.onLazyLoad({ first: 20, rows: 20 });
    expect(page.page()).toBe(1);
    api.listRequests[1].next({ rows: [CONFIGURED], total: 60 });
    page.selectPriceStatus('NOT_CONFIGURED');
    expect(page.page()).toBe(0);
    const query = api.listCalls[2] as {
      priceStatus: string; page: number; size: number;
    };
    expect(query.priceStatus).toBe('NOT_CONFIGURED');
    expect(query.page).toBe(0);
    api.listRequests[2].next({ rows: [NOT_CONFIGURED], total: 1 });
    expect(page.rows()).toEqual([NOT_CONFIGURED]);
    expect(page.total()).toBe(1);
  });

  it('onLazyLoad ignores duplicate first event and size <= 0', () => {
    const page = createPage('MERCHANT');
    api.listRequests[0].next({ rows: [CONFIGURED], total: 60 });
    page.onLazyLoad({ first: 0, rows: 20 });
    page.onLazyLoad({ first: 20, rows: 0 });
    expect(api.listCalls.length).toBe(1);
    page.onLazyLoad({ first: 20, rows: 20 });
    expect(api.listCalls.length).toBe(2);
  });

  it('GROUP without child does not load and has no write buttons', () => {
    const page = createPage('GROUP');
    expect(page.needsChildMerchant()).toBe(true);
    expect(api.listCalls.length).toBe(0);
    expect(page.canWriteContext()).toBe(false);
    expect(page.canManageBase()).toBe(false);
    expect(page.canManageSchedule()).toBe(false);
    expect(page.canBulk()).toBe(false);
    page.openBaseEditor(CONFIGURED);
    expect(page.editorOpen()).toBe(false);
  });

  it('STORE is read-only: no editor, no bulk', () => {
    const page = createPage('STORE');
    api.listRequests[0].next({ rows: [CONFIGURED], total: 1 });
    expect(page.canWriteContext()).toBe(false);
    expect(page.canManageBase()).toBe(false);
    expect(page.canManageSchedule()).toBe(false);
    expect(page.rowWritable(CONFIGURED)).toBe(false);
    page.openBaseEditor(CONFIGURED);
    page.openScheduleEditor(CONFIGURED);
    expect(page.editorOpen()).toBe(false);
    page.toggleSelected(CONFIGURED, true);
    page.openBulk();
    expect(page.bulkOpen()).toBe(false);
  });

  it('save sends expectedVersion and keepNotice survives reload', () => {
    const page = createPage('MERCHANT');
    api.listRequests[0].next({ rows: [CONFIGURED], total: 1 });
    page.openBaseEditor(CONFIGURED);
    page.formPrice = 16000;
    page.saveEditor();
    expect(page.saving()).toBe(true);
    expect(api.saveCalls[0]).toMatchObject({
      productId: 'p-1', unitCode: 'LON', baseSalePrice: 16000,
      expectedVersion: 3,
    });
    api.saveRequests[0].next({});
    expect(page.editorOpen()).toBe(false);
    expect(page.notice()).toContain('Đã cập nhật giá');
    api.listRequests[1].next({ rows: [CONFIGURED], total: 1 });
    expect(page.notice()).toContain('Đã cập nhật giá');
  });

  it('overlap 409 keeps modal and form input', () => {
    const page = createPage('MERCHANT');
    api.listRequests[0].next({ rows: [CONFIGURED], total: 1 });
    page.openScheduleEditor(CONFIGURED);
    page.formPrice = 14000;
    page.formStartsAt = '2026-12-20T08:00';
    page.formEndsAt = '2026-12-21T08:00';
    api.saveError = {
      status: 409,
      error: {
        status: 'PRICE_SCHEDULE_OVERLAP',
        details: {
          conflictingStartsAt: '2026-12-20T00:00',
          conflictingEndsAt: '2026-12-22T00:00',
        },
      },
    };
    page.saveEditor();
    expect(page.editorOpen()).toBe(true);
    expect(page.saving()).toBe(false);
    expect(page.formPrice).toBe(14000);
    expect(page.formStartsAt).toBe('2026-12-20T08:00');
    expect(page.formError()).toContain('409');
    expect(page.formError()).toContain('20/12/2026');
  });

  it('workspace switch closes modal, cancels stale list, no stuck saving', () => {
    const page = createPage('MERCHANT');
    page.openBaseEditor(CONFIGURED);
    expect(page.editorOpen()).toBe(true);
    contextType.set('STORE');
    workingContext.set({
      contextType: 'STORE', groupId: null, merchantId: null, storeId: 's-1',
    });
    TestBed.flushEffects();
    expect(page.editorOpen()).toBe(false);
    expect(page.saving()).toBe(false);
    expect(page.canManageBase()).toBe(false);
    expect(page.canManageSchedule()).toBe(false);
    expect(page.rows()).toEqual([]);
    api.listRequests[0].next({ rows: [CONFIGURED], total: 1 });
    expect(page.rows()).toEqual([]);
    api.listRequests[1].next({ rows: [CONFIGURED], total: 1 });
    expect(page.rows()).toEqual([CONFIGURED]);
  });

  it('GROUP with child merchant selected is still read-only', () => {
    const page = createPage('GROUP');
    expect(page.needsChildMerchant()).toBe(true);
    page.selectChildMerchant('m-1');
    expect(page.needsChildMerchant()).toBe(false);
    // Da chon Chuoi con thi nap bang gia de xem, nhung He Thong
    // Kinh Doanh khong bao gio co nut ghi/bulk (Dot 4 muc 5.2).
    expect(api.listCalls.length).toBeGreaterThan(0);
    const query = api.listCalls[api.listCalls.length - 1] as {
      merchantId?: string;
    };
    expect(query.merchantId).toBe('m-1');
    api.listRequests[api.listRequests.length - 1].next({
      rows: [CONFIGURED], total: 1,
    });
    expect(page.canWriteContext()).toBe(false);
    expect(page.canManageBase()).toBe(false);
    expect(page.canManageSchedule()).toBe(false);
    expect(page.canBulk()).toBe(false);
    expect(page.rowWritable(CONFIGURED)).toBe(false);
    page.openBaseEditor(CONFIGURED);
    page.openScheduleEditor(CONFIGURED);
    expect(page.editorOpen()).toBe(false);
    page.toggleSelected(CONFIGURED, true);
    page.openBulk();
    expect(page.bulkOpen()).toBe(false);
  });

  it('bulk selection snapshot survives paging to another page', () => {
    const page = createPage('MERCHANT');
    api.listRequests[0].next({ rows: [CONFIGURED, ZERO], total: 40 });
    page.toggleSelected(CONFIGURED, true);
    page.onLazyLoad({ first: 20, rows: 20 });
    api.listRequests[1].next({ rows: [ZERO], total: 40 });
    expect(page.selectedRows()).toEqual([CONFIGURED]);
    expect(page.selectedCount()).toBe(1);
    page.toggleSelected(ZERO, true);
    expect(page.selectedRows()).toEqual([CONFIGURED, ZERO]);
  });

  it('invalidateBulkPreview clears preview and selectTab closes modal', () => {
    const page = createPage('MERCHANT');
    api.listRequests[0].next({ rows: [CONFIGURED], total: 1 });
    page.toggleSelected(CONFIGURED, true);
    page.openBulk();
    page.previewBulk();
    api.bulkPreviewRequests[0].next({
      totalCount: 1, validCount: 1, invalidCount: 0, items: [],
    });
    expect(page.bulkPreview()).not.toBeNull();
    page.invalidateBulkPreview();
    expect(page.bulkPreview()).toBeNull();
    page.closeBulk();
    page.closeBulk();
    expect(page.bulkOpen()).toBe(false);
    page.openBaseEditor(CONFIGURED);
    expect(page.editorOpen()).toBe(true);
    page.selectTab('SCHEDULED');
    expect(page.editorOpen()).toBe(false);
    expect(page.tab()).toBe('SCHEDULED');
  });

  it('bulkHint names the missing field, preview step and invalid rows', () => {
    const page = createPage('MERCHANT');
    api.listRequests[0].next({ rows: [CONFIGURED], total: 1 });
    page.toggleSelected(CONFIGURED, true);
    page.openBulk();
    // Thiếu giá trị điều chỉnh: nêu đúng trường, không disable im lặng.
    page.bulkAdjustmentValue = null;
    expect(page.bulkHint()).toContain('Cần nhập giá trị điều chỉnh');
    // Điền đủ nhưng chưa xem trước: nhắc bước Xem trước mở nút áp dụng.
    page.bulkAdjustmentValue = 10;
    expect(page.bulkHint()).toContain('Bấm Xem trước');
    // Xem trước còn dòng lỗi: nhắc sửa rồi xem trước lại.
    page.previewBulk();
    api.bulkPreviewRequests[0].next({
      totalCount: 1, validCount: 0, invalidCount: 1, items: [],
    });
    expect(page.bulkHint()).toContain('1 dòng lỗi');
    // Sửa đầu vào làm xem trước hết hiệu lực: quay lại nhắc Xem trước.
    page.invalidateBulkPreview();
    expect(page.bulkHint()).toContain('Bấm Xem trước');
    // Xem trước hợp lệ: không còn hint chặn.
    page.previewBulk();
    api.bulkPreviewRequests[1].next({
      totalCount: 1, validCount: 1, invalidCount: 0, items: [],
    });
    expect(page.bulkHint()).toBe('');
  });

  it('scheduleEditable respects Backend editable=false', () => {
    const page = createPage('MERCHANT');
    api.listRequests[0].next({ rows: [CONFIGURED], total: 1 });
    const schedule = {
      id: 'sch-1', merchantId: 'm-1', storeId: null,
      merchantProductId: 'p-1', productId: 'p-1', unitCode: 'LON',
      pricingMode: 'MANUAL', baseSalePrice: 14000,
      startsAt: '2999-01-01T08:00:00', endsAt: '2999-01-02T08:00:00',
      status: 'DRAFT', version: 1, displayStatus: 'DRAFT',
      editable: false, disabledReason: 'Khóa',
    };
    expect(page.scheduleEditable(schedule)).toBe(false);
    expect(page.scheduleEditable({ ...schedule, editable: true })).toBe(true);
  });
});
