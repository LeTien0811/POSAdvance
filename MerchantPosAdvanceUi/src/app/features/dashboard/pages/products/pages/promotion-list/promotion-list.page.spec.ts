import { HttpContext } from '@angular/common/http';
import { WritableSignal, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { Observable, Subject, of, throwError } from 'rxjs';
import { WORKSPACE_CONTEXT_TARGET } from '../../../../../../core/auth-http-context';
import { AuthorizationFacade } from '../../../../../../core/authorization/authorization.facade';
import { WorkspaceTarget } from '../../../../../../core/authorization/authorization.model';
import { StoreContextService } from '../../../../../../core/services/merchants/store-context.service';
import { ApiService } from '../../../../../../core/services/systems/api.service';
import {
  OrderItemResponse, posPromotionDisplay,
} from '../../../../../../shared/interfaces/order.interface';
import { MerchantProductsApi } from '../merchant-products/merchant-products.api';
import {
  Promotion, PromotionHistoryItem, PromotionListApi, PromotionPage,
  PromotionProductOption, PromotionUnitOption, describePromotionError,
  validateCancelReason, validatePromotionForm,
} from './promotion-list.api';
import { PromotionListPage } from './promotion-list.page';

const DRAFT: Promotion = {
  id: 'promo-1', merchantId: 'm-1', name: 'Giảm Lon cuối tuần',
  description: null, scopeType: 'MERCHANT',
  startsAt: '2026-12-20T08:00:00', endsAt: '2026-12-22T08:00:00',
  startsAtInstant: null, endsAtInstant: null, status: 'DRAFT',
  storeIds: [], stores: [],
  items: [{
    id: 'item-1', promotionId: 'promo-1', merchantProductId: 'p-1',
    productId: 'p-1', unitCode: 'LON', pricingMethod: 'PERCENT_OFF',
    value: 20, minQuantity: 1, createdAt: null,
  }],
  version: 3, conflictPolicy: 'BEST_PRICE', priority: 0,
  concentratedProgram: false, legalReference: null,
  budgetAmount: 1000000, budgetClaimedAmount: 200000,
  editable: true, publishable: true, cancellable: true,
  cloneable: true, deletable: true,
  disabledReason: null, disabledReasons: null,
  createdAt: null, updatedAt: null,
};
const PUBLISHED: Promotion = {
  ...DRAFT, id: 'promo-2', status: 'PUBLISHED',
  editable: false, publishable: false, deletable: false,
  disabledReason: 'Chương trình đã xuất bản là bất biến.',
  disabledReasons: { editable: 'Chương trình đã xuất bản là bất biến.' },
};
const WORKSPACE = { type: 'MERCHANT', id: 'm-1' } as const;

describe('PromotionListApi contract 2b', () => {
  let api: PromotionListApi;
  let calls: {
    method: string; url: string; body?: unknown; params?: unknown;
    context?: HttpContext;
  }[];

  beforeEach(() => {
    calls = [];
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
        return of({ data: method === 'GET'
          ? { content: [DRAFT], totalElements: 1 }
          : DRAFT });
      };
    TestBed.configureTestingModule({
      providers: [
        {
          provide: ApiService,
          useValue: {
            get: record('GET'), post: record('POST'),
            put: record('PUT'), delete: record('DELETE'),
          },
        },
        {
          provide: MerchantProductsApi,
          useValue: {
            list: () => of({ rows: [], total: 0 }),
            detail: () => of({ units: [], baseUomCode: null }),
          },
        },
      ],
    });
    api = TestBed.inject(PromotionListApi);
  });

  it('list sends filters with workspace context target', () => {
    let page: PromotionPage<Promotion> | undefined;
    api.list({ type: 'GROUP', id: 'g-1' }, {
      keyword: ' cuối tuần ', status: 'PUBLISHED', scopeType: 'STORE',
      storeId: 's-1', from: '2026-12-20T08:00:00',
      to: '2026-12-22T08:00:00', merchantId: 'm-2', page: 2, size: 20,
    }).subscribe((value) => page = value);
    expect(calls[0].url).toBe('/api/v1/catalog/prices/promotions');
    expect(calls[0].params).toEqual({
      page: 2, size: 20, keyword: 'cuối tuần', status: 'PUBLISHED',
      scopeType: 'STORE', storeId: 's-1',
      from: '2026-12-20T08:00:00', to: '2026-12-22T08:00:00',
      merchantId: 'm-2',
    });
    expect(calls[0].context?.get(WORKSPACE_CONTEXT_TARGET))
      .toEqual({ type: 'GROUP', id: 'g-1' });
    expect(page?.total).toBe(1);
  });

  it('create/update/action/delete carry unitCode and expectedVersion', () => {
    api.create(WORKSPACE, {
      name: 'Giảm Lon', scopeType: 'STORE',
      startsAt: '2026-12-20T08:00:00', endsAt: '2026-12-22T08:00:00',
      storeIds: ['s-1'],
      items: [{
        merchantProductId: 'p-1', unitCode: 'LON',
        pricingMethod: 'PERCENT_OFF', value: 20, minQuantity: 2,
      }],
      conflictPolicy: 'PRIORITY', priority: 5,
      concentratedProgram: false, budgetAmount: 500000,
    }).subscribe();
    expect(calls[0].url).toBe('/api/v1/catalog/prices/promotions');
    expect(calls[0].body).toMatchObject({
      scopeType: 'STORE', conflictPolicy: 'PRIORITY',
      items: [{ merchantProductId: 'p-1', unitCode: 'LON', value: 20 }],
    });

    api.action(WORKSPACE, 'promo-1', 'cancel', {
      expectedVersion: 3, reason: 'Hết hàng',
    }).subscribe();
    expect(calls[1].url)
      .toBe('/api/v1/catalog/prices/promotions/promo-1/cancel');
    expect(calls[1].body).toEqual({ expectedVersion: 3, reason: 'Hết hàng' });

    api.deleteDraft(WORKSPACE, 'promo-1', 3, '').subscribe();
    expect(calls[2].url)
      .toBe('/api/v1/catalog/prices/promotions/promo-1?expectedVersion=3');
    for (const call of calls) {
      expect(call.context?.get(WORKSPACE_CONTEXT_TARGET))
        .toEqual({ type: 'MERCHANT', id: 'm-1' });
    }
  });

  it('describes publish legal-cap and effective-price errors in Vietnamese', () => {
    const cap = describePromotionError({
      status: 400,
      error: { status: 'PROMOTION_EXCEEDS_LEGAL_CAP', message: 'cap' },
    });
    expect(cap).toContain('trần pháp lý 50%');
    expect(cap).toContain('giữ nguyên');
    const missing = describePromotionError({
      status: 400,
      error: { status: 'PROMOTION_EFFECTIVE_PRICE_REQUIRED' },
    });
    expect(missing).toContain('chưa cấu hình giá hiệu lực');
    expect(missing).toContain('giữ nguyên');
  });
});

describe('promotion form validation', () => {
  const base = {
    name: 'Giảm Lon', scopeType: 'MERCHANT' as const, storeIds: [],
    startsAt: '2026-12-20T08:00', endsAt: '2026-12-22T08:00',
    conflictPolicy: 'BEST_PRICE',
    items: [{
      merchantProductId: 'p-1', unitCode: 'LON',
      pricingMethod: 'PERCENT_OFF', value: 20, minQuantity: 1,
    }],
    concentratedProgram: false, legalReference: '', budgetAmount: null,
  };

  it('blocks endsAt <= startsAt and missing unit', () => {
    expect(validatePromotionForm({
      ...base, endsAt: '2026-12-20T08:00',
    })).toContain('kết thúc phải sau');
    expect(validatePromotionForm({
      ...base,
      items: [{ ...base.items[0], unitCode: '' }],
    })).toContain('đơn vị bán tường minh');
  });

  it('blocks PERCENT_OFF over 50 without concentrated program', () => {
    const blocked = validatePromotionForm({
      ...base,
      items: [{ ...base.items[0], value: 60 }],
    });
    expect(blocked).toContain('trần pháp lý');
    expect(blocked).toContain('50%');
    expect(validatePromotionForm({
      ...base,
      items: [{ ...base.items[0], value: 60 }],
      concentratedProgram: true,
      legalReference: 'Chương trình tập trung đã đăng ký',
    })).toBe('');
  });

  it('requires legalReference for concentrated program', () => {
    expect(validatePromotionForm({
      ...base, concentratedProgram: true, legalReference: '  ',
    })).toContain('căn cứ pháp lý');
  });

  it('cancel reason is required 1..500', () => {
    expect(validateCancelReason('')).toContain('lý do hủy');
    expect(validateCancelReason('x'.repeat(501))).toContain('500');
    expect(validateCancelReason(' Hết hàng ')).toBe('');
  });
});

describe('POS promotion snapshot display', () => {
  const item = (overrides: Partial<OrderItemResponse>): OrderItemResponse => ({
    id: 'line-1', merchantProductId: 'p-1', sku: 'CF-LON',
    productName: 'Cà phê lon', baseUnit: 'LON', sellingUnit: 'LON',
    quantity: 2, unitPrice: 7500, lineTotal: 15000,
    baseUnitPrice: 15000, lineDiscountTotal: 15000,
    promotionSnapshot: JSON.stringify([{
      promotionId: 'promo-1', name: 'Giảm Lon cuối tuần',
      pricingMethod: 'PERCENT_OFF', value: 60,
      unitPriceBefore: 15000, unitPriceAfter: 7500, unitCode: 'LON',
      nominalDiscount: 9000, appliedDiscount: 7500,
      cappedByLegalLimit: true, concentratedProgram: false,
      applied: true,
    }]),
    ...overrides,
  });

  it('shows name, scanned unit, base/discount/after and legal cap', () => {
    const display = posPromotionDisplay(item({}));
    expect(display?.name).toBe('Giảm Lon cuối tuần');
    expect(display?.unitCode).toBe('LON');
    expect(display?.baseUnitPrice).toBe(15000);
    expect(display?.discountTotal).toBe(15000);
    expect(display?.unitPriceAfter).toBe(7500);
    expect(display?.cappedByLegalLimit).toBe(true);
  });

  it('does not apply a Lon snapshot to a scanned Thung line', () => {
    expect(posPromotionDisplay(item({ sellingUnit: 'THUNG' }))).toBeNull();
  });

  it('old order without snapshot shows nothing, never fabricates', () => {
    expect(posPromotionDisplay(item({
      promotionSnapshot: null, lineDiscountTotal: null,
      baseUnitPrice: null,
    }))).toBeNull();
    expect(posPromotionDisplay(item({
      promotionSnapshot: '{hong-json',
    }))).toBeNull();
  });
});

/** API giả điều khiển bằng Subject để kiểm chứng guard FE. */
class FakePromotionListApi {
  readonly listCalls: unknown[] = [];
  readonly listRequests: Subject<PromotionPage<Promotion>>[] = [];
  readonly saveCalls: unknown[] = [];
  readonly saveRequests: Subject<Promotion>[] = [];
  readonly actionCalls: unknown[] = [];
  saveError: unknown = null;
  actionError: unknown = null;

  list(_workspace: unknown, query: unknown): Observable<PromotionPage<Promotion>> {
    this.listCalls.push(query);
    const subject = new Subject<PromotionPage<Promotion>>();
    this.listRequests.push(subject);
    return subject;
  }
  productOptions(): Observable<PromotionPage<PromotionProductOption>> {
    return of({
      rows: [{
        productId: 'p-1', name: 'Cà phê lon', sku: 'CF-LON',
        baseUomCode: 'LON', status: 'ACTIVE',
      }],
      total: 1,
    });
  }
  productUnits(): Observable<readonly PromotionUnitOption[]> {
    return of([{
      unitCode: 'LON', label: 'Lon (LON)', status: 'ACTIVE', isBase: true,
    }, {
      unitCode: 'THUNG', label: 'Thùng (THUNG)', status: 'ACTIVE',
      isBase: false,
    }]);
  }
  childMerchants(): Observable<PromotionPage<WorkspaceTarget>> {
    return of({
      rows: [{ id: 'm-1', name: 'Chuỗi 1' } as WorkspaceTarget], total: 1,
    });
  }
  childStores(): Observable<PromotionPage<WorkspaceTarget>> {
    return of<PromotionPage<WorkspaceTarget>>({ rows: [], total: 0 });
  }
  detail(): Observable<Promotion> { return of(DRAFT); }
  history(): Observable<PromotionPage<PromotionHistoryItem>> {
    return of<PromotionPage<PromotionHistoryItem>>({ rows: [], total: 0 });
  }
  create(_workspace: unknown, payload: unknown): Observable<Promotion> {
    this.saveCalls.push(payload);
    if (this.saveError) return throwError(() => this.saveError);
    const subject = new Subject<Promotion>();
    this.saveRequests.push(subject);
    return subject;
  }
  update(_workspace: unknown, _id: string, payload: unknown): Observable<Promotion> {
    return this.create(_workspace, payload);
  }
  action(
    _workspace: unknown, _id: string, mode: string, payload: unknown,
  ): Observable<Promotion> {
    this.actionCalls.push({ mode, payload });
    if (this.actionError) return throwError(() => this.actionError);
    const subject = new Subject<Promotion>();
    this.saveRequests.push(subject);
    return subject;
  }
  deleteDraft(): Observable<Promotion> {
    const subject = new Subject<Promotion>();
    this.saveRequests.push(subject);
    return subject;
  }
}

describe('PromotionListPage WorkingContext matrix and guards', () => {
  let api: FakePromotionListApi;
  let contextType: WritableSignal<string>;
  let workingContext: WritableSignal<unknown>;

  function createPage(
    type: 'GROUP' | 'MERCHANT' | 'STORE',
  ): PromotionListPage {
    api = new FakePromotionListApi();
    contextType = signal<string>(type);
    workingContext = signal<unknown>({
      contextType: type,
      groupId: type === 'GROUP' ? 'g-1' : null,
      merchantId: type === 'MERCHANT' ? 'm-1' : null,
      storeId: type === 'STORE' ? 's-1' : null,
    });
    TestBed.configureTestingModule({
      providers: [
        { provide: PromotionListApi, useValue: api },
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
    const page = TestBed.runInInjectionContext(() => new PromotionListPage());
    TestBed.flushEffects();
    return page;
  }

  it('MERCHANT loads rows; effect key guard does not loop (NG0101)', () => {
    const page = createPage('MERCHANT');
    expect(api.listCalls.length).toBe(1);
    TestBed.flushEffects();
    TestBed.flushEffects();
    expect(api.listCalls.length).toBe(1);
    api.listRequests[0].next({ rows: [DRAFT, PUBLISHED], total: 2 });
    expect(page.rows().length).toBe(2);
    expect(page.canCreate()).toBe(true);
    expect(page.budgetLabel(DRAFT)).toContain('1.000.000');
  });

  it('onLazyLoad ignores duplicate first event and size <= 0', () => {
    const page = createPage('MERCHANT');
    api.listRequests[0].next({ rows: [DRAFT], total: 60 });
    page.onLazyLoad({ first: 0, rows: 20 });
    page.onLazyLoad({ first: 20, rows: 0 });
    expect(api.listCalls.length).toBe(1);
    page.onLazyLoad({ first: 20, rows: 20 });
    expect(api.listCalls.length).toBe(2);
    expect(page.page()).toBe(1);
  });

  it('create DRAFT sends explicit unit and keepNotice survives reload', () => {
    const page = createPage('MERCHANT');
    api.listRequests[0].next({ rows: [], total: 0 });
    page.openCreate();
    expect(page.editorOpen()).toBe(true);
    page.formName = 'Giảm Lon';
    page.formStartsAt = '2026-12-20T08:00';
    page.formEndsAt = '2026-12-22T08:00';
    const item = page.formItems()[0];
    page.onItemProductChange(item, 'p-1');
    item.unitCode = 'LON';
    item.value = 20;
    page.saveEditor();
    expect(page.saving()).toBe(true);
    expect(api.saveCalls[0]).toMatchObject({
      name: 'Giảm Lon', scopeType: 'MERCHANT',
      conflictPolicy: 'BEST_PRICE',
      items: [{
        merchantProductId: 'p-1', unitCode: 'LON',
        pricingMethod: 'PERCENT_OFF', value: 20,
      }],
    });
    api.saveRequests[0].next({ ...DRAFT, name: 'Giảm Lon' });
    expect(page.editorOpen()).toBe(false);
    expect(page.notice()).toContain('Đã tạo bản nháp');
    api.listRequests[1].next({ rows: [DRAFT], total: 1 });
    expect(page.notice()).toContain('Đã tạo bản nháp');
  });

  it('publish legal-cap error keeps modal and reason input', () => {
    const page = createPage('MERCHANT');
    api.listRequests[0].next({ rows: [DRAFT], total: 1 });
    page.openAction(DRAFT, 'publish');
    page.actionReason = 'Chạy cuối tuần';
    api.actionError = {
      status: 400,
      error: { status: 'PROMOTION_EXCEEDS_LEGAL_CAP' },
    };
    page.confirmAction();
    expect(page.actionOpen()).toBe(true);
    expect(page.saving()).toBe(false);
    expect(page.actionReason).toBe('Chạy cuối tuần');
    expect(page.actionError()).toContain('trần pháp lý 50%');
  });

  it('cancel requires reason before calling Backend', () => {
    const page = createPage('MERCHANT');
    api.listRequests[0].next({ rows: [PUBLISHED], total: 1 });
    page.openAction(PUBLISHED, 'cancel');
    page.confirmAction();
    expect(api.actionCalls.length).toBe(0);
    expect(page.actionError()).toContain('lý do hủy');
    page.actionReason = 'Hết ngân sách';
    page.confirmAction();
    expect(api.actionCalls[0]).toMatchObject({
      mode: 'cancel',
      payload: { expectedVersion: 3, reason: 'Hết ngân sách' },
    });
  });

  it('PUBLISHED row has no edit path', () => {
    const page = createPage('MERCHANT');
    api.listRequests[0].next({ rows: [PUBLISHED], total: 1 });
    page.openEdit(PUBLISHED);
    expect(page.editorOpen()).toBe(false);
    expect(page.disabledReasonFor(PUBLISHED, 'editable'))
      .toContain('bất biến');
  });

  it('GROUP without child does not load and has no write buttons', () => {
    const page = createPage('GROUP');
    expect(page.needsChildMerchant()).toBe(true);
    expect(api.listCalls.length).toBe(0);
    expect(page.canCreate()).toBe(false);
    expect(page.canUpdate()).toBe(false);
    page.openCreate();
    page.openEdit(DRAFT);
    page.openAction(DRAFT, 'publish');
    expect(page.editorOpen()).toBe(false);
    expect(page.actionOpen()).toBe(false);
  });

  it('GROUP with child selected loads filtered but stays read-only', () => {
    const page = createPage('GROUP');
    page.selectChildMerchant('m-1');
    expect(page.needsChildMerchant()).toBe(false);
    expect(api.listCalls.length).toBeGreaterThan(0);
    const query = api.listCalls[api.listCalls.length - 1] as {
      merchantId?: string;
    };
    expect(query.merchantId).toBe('m-1');
    api.listRequests[api.listRequests.length - 1].next({
      rows: [DRAFT], total: 1,
    });
    expect(page.canWriteContext()).toBe(false);
    page.openCreate();
    expect(page.editorOpen()).toBe(false);
  });

  it('STORE is read-only: no create/edit/action modals', () => {
    const page = createPage('STORE');
    api.listRequests[0].next({ rows: [DRAFT], total: 1 });
    expect(page.canWriteContext()).toBe(false);
    expect(page.canCreate()).toBe(false);
    page.openCreate();
    page.openEdit(DRAFT);
    page.openAction(DRAFT, 'cancel');
    expect(page.editorOpen()).toBe(false);
    expect(page.actionOpen()).toBe(false);
  });

  it('workspace switch closes modal, cancels stale list, no stuck saving', () => {
    const page = createPage('MERCHANT');
    page.openCreate();
    expect(page.editorOpen()).toBe(true);
    contextType.set('STORE');
    workingContext.set({
      contextType: 'STORE', groupId: null, merchantId: null, storeId: 's-1',
    });
    TestBed.flushEffects();
    expect(page.editorOpen()).toBe(false);
    expect(page.saving()).toBe(false);
    expect(page.canCreate()).toBe(false);
    expect(page.rows()).toEqual([]);
    api.listRequests[0].next({ rows: [DRAFT], total: 1 });
    expect(page.rows()).toEqual([]);
    api.listRequests[1].next({ rows: [DRAFT], total: 1 });
    expect(page.rows()).toEqual([DRAFT]);
    // Đóng dialog khi đã đóng không ghi signal/không lỗi vòng effect.
    page.closeEditor();
    page.closeAction();
    page.closeDetail();
    TestBed.flushEffects();
    expect(page.editorOpen()).toBe(false);
  });

  it('clone PUBLISHED sends expectedVersion and name, notice survives reload', () => {
    // Commit 4 bổ sung Mục 7 FE: nhân bản chương trình đã xuất
    // bản thành DRAFT mới qua modal, không sửa tại chỗ.
    const page = createPage('MERCHANT');
    api.listRequests[0].next({ rows: [PUBLISHED], total: 1 });
    page.openAction(PUBLISHED, 'clone');
    expect(page.actionOpen()).toBe(true);
    page.cloneName = 'Khuyến mãi Lon đợt sau';
    page.confirmAction();
    expect(api.actionCalls[0]).toMatchObject({
      mode: 'clone',
      payload: {
        expectedVersion: 3,
        name: 'Khuyến mãi Lon đợt sau',
      },
    });
    api.saveRequests[0].next({
      ...DRAFT, name: 'Khuyến mãi Lon đợt sau',
    });
    expect(page.actionOpen()).toBe(false);
    expect(page.notice()).toContain('Đã nhân bản thành bản nháp');
    api.listRequests[1].next({ rows: [DRAFT], total: 1 });
    expect(page.notice()).toContain('Đã nhân bản thành bản nháp');
  });
});
