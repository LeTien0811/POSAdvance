import { HttpContext } from '@angular/common/http';
import { WritableSignal, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute } from '@angular/router';
import { Observable, Subject, of, throwError } from 'rxjs';
import { WORKSPACE_CONTEXT_TARGET } from '../../../../../../core/auth-http-context';
import { AuthorizationFacade } from '../../../../../../core/authorization/authorization.facade';
import { StoreContextService } from '../../../../../../core/services/merchants/store-context.service';
import { ApiService } from '../../../../../../core/services/systems/api.service';
import {
  CategoryListApi,
  CategoryProductOption,
  CategoryReplacementPreview,
  MerchantCategoryItem,
  MerchantCategoryPage,
  describeMerchantCategoryError,
} from './category-list.api';
import {
  CategoryListPage,
  validateMerchantCategoryForm,
  validateMerchantCategoryReason,
} from './category-list.page';

const OWN: MerchantCategoryItem = {
  categoryId: 'own-1', code: 'DO_UONG', scope: 'MERCHANT', merchantId: 'm-1',
  activityCode: 'FNB', name: 'Đồ uống', description: null, status: 'ACTIVE',
  sortOrder: 1, version: 3, productCount: 5,
  editable: true, copyable: false, statusEditable: true, disabledReason: null,
};
const SYSTEM: MerchantCategoryItem = {
  categoryId: 'sys-1', code: 'SYS_DO_UONG', scope: 'SYSTEM', merchantId: null,
  activityCode: 'FNB', name: 'Đồ uống hệ thống', description: null,
  status: 'ACTIVE', sortOrder: 1, version: 1, productCount: null,
  editable: false, copyable: true, statusEditable: false,
  disabledReason: 'Danh mục hệ thống chỉ tùy chỉnh bản sao.',
};
const WORKSPACE = { type: 'MERCHANT', id: 'm-1' } as const;

describe('CategoryListApi contract 2c', () => {
  let api: CategoryListApi;
  let calls: { method: string; url: string; body?: unknown; params?: unknown; context?: HttpContext }[];

  beforeEach(() => {
    calls = [];
    const record = (method: string) => (url: string, a?: unknown, _h?: unknown, o?: { context?: HttpContext }) => {
      calls.push({
        method,
        url,
        body: method === 'GET' ? undefined : a,
        params: method === 'GET' ? a : undefined,
        context: o?.context,
      });
      return of({ data: url.endsWith('/replacement-preview')
        ? { categoryId: 'own-1', affectedProductCount: 2, activeCount: 1, inactiveCount: 1, totalCount: 2 }
        : url.endsWith('/replace-and-inactivate')
          ? 2
          : method === 'GET' && url === '/api/v1/categories'
            ? { content: [OWN], totalElements: 1 }
            : OWN });
    };
    TestBed.configureTestingModule({
      providers: [{
        provide: ApiService,
        useValue: {
          get: record('GET'), post: record('POST'),
          put: record('PUT'), patch: record('PATCH'),
        },
      }],
    });
    api = TestBed.inject(CategoryListApi);
  });

  it('list sends keyword/status/source/merchantId/page/size/sort with context target', () => {
    let page: MerchantCategoryPage<MerchantCategoryItem> | undefined;
    api.list({ type: 'GROUP', id: 'g-1' }, {
      keyword: ' đồ uống ', status: 'ACTIVE', source: 'SYSTEM',
      merchantId: 'm-2', page: 1, size: 20,
    }).subscribe((value) => page = value);
    expect(calls[0].method).toBe('GET');
    expect(calls[0].url).toBe('/api/v1/categories');
    expect(calls[0].params).toEqual({
      source: 'SYSTEM', page: 1, size: 20, sort: 'sortOrder,asc',
      keyword: 'đồ uống', status: 'ACTIVE', merchantId: 'm-2',
    });
    expect(calls[0].context?.get(WORKSPACE_CONTEXT_TARGET))
      .toEqual({ type: 'GROUP', id: 'g-1' });
    expect(page?.rows).toEqual([OWN]);
    expect(page?.total).toBe(1);
  });

  it('detail/create/update/status/copy send expectedVersion and productIds', () => {
    api.detail(WORKSPACE, 'own 1', 'm-2').subscribe();
    expect(calls[0].url).toBe('/api/v1/categories/own%201');
    expect(calls[0].params).toEqual({ merchantId: 'm-2' });

    api.create(WORKSPACE, {
      code: 'DO_UONG', activityCode: '', name: 'Đồ uống',
      description: '', sortOrder: 1,
    }).subscribe();
    expect(calls[1].method).toBe('POST');
    expect(calls[1].body).not.toHaveProperty('expectedVersion');

    api.update(WORKSPACE, 'own-1', {
      code: 'DO_UONG', activityCode: '', name: 'Đồ uống lạnh',
      description: '', sortOrder: 2, expectedVersion: 3,
    }).subscribe();
    expect(calls[2].method).toBe('PUT');
    expect((calls[2].body as { expectedVersion: number }).expectedVersion).toBe(3);

    api.changeStatus(WORKSPACE, 'own-1', {
      status: 'ACTIVE', expectedVersion: 3,
    }).subscribe();
    expect(calls[3].method).toBe('PATCH');
    expect(calls[3].url).toBe('/api/v1/categories/own-1/status');
    expect(calls[3].body).toEqual({ status: 'ACTIVE', expectedVersion: 3 });

    api.copyCustomize(WORKSPACE, 'sys-1', {
      code: 'DO_UONG_RIENG', name: 'Đồ uống', description: '',
      activityCode: 'FNB', sortOrder: 1, productIds: ['p-1', 'p-2'],
    }).subscribe();
    expect(calls[4].url).toBe('/api/v1/categories/sys-1/copy-customize');
    expect((calls[4].body as { productIds: string[] }).productIds)
      .toEqual(['p-1', 'p-2']);
  });

  it('replace trims replacement id, empty becomes undefined, never ""', () => {
    api.replaceAndInactivate(WORKSPACE, 'own-1', '  sys-1  ', 3, ' chuẩn hóa ')
      .subscribe();
    expect(calls[0].body).toEqual({
      expectedVersion: 3, replacementCategoryId: 'sys-1', reason: 'chuẩn hóa',
    });
    api.replaceAndInactivate(WORKSPACE, 'own-1', '   ', 3, '').subscribe();
    expect(calls[1].body).toEqual({ expectedVersion: 3 });
    expect(calls[1].body).not.toHaveProperty('replacementCategoryId');
  });

  it('describes errorCode in Vietnamese keeping 400/403/404/409 apart', () => {
    expect(describeMerchantCategoryError({
      status: 409, error: { code: 'CATEGORY_CODE_ALREADY_EXISTS' },
    })).toContain('409');
    expect(describeMerchantCategoryError({
      status: 404, error: { code: 'CATEGORY_NOT_FOUND' },
    })).toContain('404');
    expect(describeMerchantCategoryError({
      status: 403, error: { message: 'Hệ Thống Kinh Doanh chỉ đọc' },
    } )).toContain('Chuỗi Kinh Doanh');
  });
});

describe('merchant category form validation', () => {
  it('blocks SYS_ code on create/copy but not immutable edit code', () => {
    const base = { name: 'Đồ uống', activityCode: '', sortOrder: 0 };
    expect(validateMerchantCategoryForm({ ...base, creating: true, code: 'SYS_DO_UONG' }))
      .toContain('SYS_');
    expect(validateMerchantCategoryForm({ ...base, creating: true, code: 'sys_x' }))
      .toContain('SYS_');
    expect(validateMerchantCategoryForm({ ...base, creating: true, code: 'DO_UONG' }))
      .toBe('');
    expect(validateMerchantCategoryForm({ ...base, creating: false, code: 'SYS_OLD' }))
      .toBe('');
  });

  it('reason is optional but capped at 500 after trim', () => {
    expect(validateMerchantCategoryReason('')).toBe('');
    expect(validateMerchantCategoryReason('x'.repeat(501))).not.toBe('');
  });
});

/** API giả điều khiển bằng Subject để kiểm chứng guard FE mục 5.3. */
class FakeCategoryListApi {
  readonly listCalls: unknown[] = [];
  readonly listRequests: Subject<MerchantCategoryPage<MerchantCategoryItem>>[] = [];
  readonly detailRequests: Subject<MerchantCategoryItem>[] = [];
  readonly copyRequests: Subject<MerchantCategoryItem>[] = [];
  readonly replaceRequests: Subject<number>[] = [];
  childRows: readonly { id: string; name: string; type: string; merchantId: string; merchantName: string }[] = [];
  products: readonly CategoryProductOption[] = [];
  productsError = false;
  preview: CategoryReplacementPreview = {
    categoryId: 'own-1', affectedProductCount: 2,
    activeCount: 1, inactiveCount: 1, totalCount: 2,
  };
  options: readonly MerchantCategoryItem[] = [SYSTEM];

  list(_workspace: unknown, query: unknown): Observable<MerchantCategoryPage<MerchantCategoryItem>> {
    this.listCalls.push(query);
    // Đích thay thế nạp list ACTIVE đa trang: trả ngay options giả.
    if ((query as { status?: string }).status === 'ACTIVE') {
      return of({ rows: this.options, total: this.options.length });
    }
    const subject = new Subject<MerchantCategoryPage<MerchantCategoryItem>>();
    this.listRequests.push(subject);
    return subject;
  }
  detail(): Observable<MerchantCategoryItem> {
    const subject = new Subject<MerchantCategoryItem>();
    this.detailRequests.push(subject);
    return subject;
  }
  create(): Observable<MerchantCategoryItem> { return of(OWN); }
  update(): Observable<MerchantCategoryItem> { return of(OWN); }
  changeStatus(): Observable<MerchantCategoryItem> { return of(OWN); }
  copyCustomize(): Observable<MerchantCategoryItem> {
    const subject = new Subject<MerchantCategoryItem>();
    this.copyRequests.push(subject);
    return subject;
  }
  replacementPreview(): Observable<CategoryReplacementPreview> {
    return of(this.preview);
  }
  replaceAndInactivate(): Observable<number> {
    const subject = new Subject<number>();
    this.replaceRequests.push(subject);
    return subject;
  }
  productsOfCategory(): Observable<MerchantCategoryPage<CategoryProductOption>> {
    if (this.productsError) {
      return throwError(() => ({ error: { errorCode: 'NETWORK_ERROR' } }));
    }
    return of({ rows: this.products, total: this.products.length });
  }
  childMerchants(): Observable<MerchantCategoryPage<never>> {
    return of({ rows: this.childRows as never[], total: this.childRows.length });
  }
}

describe('CategoryListPage WorkingContext matrix and guards (5.3)', () => {
  let api: FakeCategoryListApi;
  let contextType: WritableSignal<string>;
  let workingContext: WritableSignal<unknown>;

  function createPage(
    type: 'GROUP' | 'MERCHANT' | 'STORE',
    mode: 'MERCHANT' | 'SYSTEM' = 'MERCHANT',
  ): CategoryListPage {
    api = new FakeCategoryListApi();
    contextType = signal<string>(type);
    workingContext = signal<unknown>({
      contextType: type,
      groupId: type === 'GROUP' ? 'g-1' : null,
      merchantId: type === 'MERCHANT' ? 'm-1' : null,
      storeId: type === 'STORE' ? 's-1' : null,
    });
    TestBed.configureTestingModule({
      providers: [
        { provide: CategoryListApi, useValue: api },
        {
          provide: ActivatedRoute,
          useValue: { snapshot: { data: { categorySourceMode: mode } } },
        },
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
          },
        },
      ],
    });
    const page = TestBed.runInInjectionContext(() => new CategoryListPage());
    TestBed.flushEffects();
    return page;
  }

  it('MERCHANT loads own tab and can create; SYS_ blocked in form', () => {
    const page = createPage('MERCHANT');
    expect(api.listCalls.length).toBe(1);
    expect((api.listCalls[0] as { source: string }).source).toBe('MERCHANT');
    api.listRequests[0].next({ rows: [OWN], total: 1 });
    expect(page.rows()).toEqual([OWN]);
    expect(page.canCreate()).toBeTrue();
    page.openCreate();
    page.formCode = 'SYS_X';
    page.formName = 'X';
    page.save();
    expect(page.formError()).toContain('SYS_');
    expect(page.editorOpen()).toBeTrue();
  });

  it('suggests code on name blur, never overwrites manual code', () => {
    const page = createPage('MERCHANT');
    api.listRequests[0].next({ rows: [OWN], total: 1 });
    page.openCreate();
    page.formName = 'Đồ uống lạnh';
    page.onFormNameBlur();
    expect(page.formCode).toBe('DO_UONG_LANH');
    page.formCode = 'MA_RIENG';
    page.onFormCodeInput();
    page.formName = 'Thực phẩm';
    page.onFormNameBlur();
    expect(page.formCode).toBe('MA_RIENG');
    expect(page.activityCodeOptions.map((option) => option.code)).toContain('FNB');
  });

  it('GROUP merchant page without child does not call list', () => {
    const page = createPage('GROUP');
    expect(page.pageMode).toBe('MERCHANT');
    expect(page.needsChildMerchant()).toBeTrue();
    expect(api.listCalls.length).toBe(0);
    expect(page.canWriteContext()).toBeFalse();
    // Nguồn khóa theo route: không chuyển sang SYSTEM trong trang này.
    page.selectTab('SYSTEM');
    expect(page.sourceTab()).toBe('MERCHANT');
    expect(api.listCalls.length).toBe(0);
  });

  it('GROUP system template page loads SYSTEM, productCount unknown until child chosen', () => {
    const page = createPage('GROUP', 'SYSTEM');
    expect(page.isSystemTemplatePage).toBeTrue();
    expect(api.listCalls.length).toBe(1);
    expect((api.listCalls[0] as { source: string }).source).toBe('SYSTEM');
    expect(page.productCountUnknown()).toBeTrue();
    api.listRequests[0].next({ rows: [SYSTEM], total: 1 });
    expect(page.rows()[0].productCount).toBeNull();
    page.selectChildMerchant('m-2');
    expect((api.listCalls[1] as { merchantId?: string }).merchantId).toBe('m-2');
  });

  it('STORE is read-only: no create, row actions blocked by flags/context', () => {
    const page = createPage('STORE');
    api.listRequests[0].next({ rows: [OWN], total: 1 });
    expect(page.canWriteContext()).toBeFalse();
    expect(page.canCreate()).toBeFalse();
    page.openCreate();
    expect(page.editorOpen()).toBeFalse();
  });

  it('source is locked by route: selectTab to other source is a no-op', () => {
    const page = createPage('MERCHANT');
    api.listRequests[0].next({ rows: [OWN], total: 40 });
    page.onLazyLoad({ first: 20, rows: 20 });
    expect(page.page()).toBe(1);
    page.openCreate();
    expect(page.editorOpen()).toBeTrue();
    page.selectTab('SYSTEM');
    expect(page.sourceTab()).toBe('MERCHANT');
    expect(page.editorOpen()).toBeTrue();
    expect(page.page()).toBe(1);
  });

  it('onLazyLoad ignores duplicate first event and size <= 0', () => {
    const page = createPage('MERCHANT');
    api.listRequests[0].next({ rows: [OWN], total: 40 });
    page.onLazyLoad({ first: 0, rows: 20 });
    page.onLazyLoad({ first: 20, rows: 0 });
    expect(api.listCalls.length).toBe(1);
    page.onLazyLoad({ first: 20, rows: 20 });
    expect(api.listCalls.length).toBe(2);
  });

  it('copy modal loads products, keeps notice after copy reload', () => {
    const page = createPage('MERCHANT', 'SYSTEM');
    api.products = [
      { productId: 'p-1', name: 'Trà', sku: 'SKU1', status: 'ACTIVE' },
      { productId: 'p-2', name: 'Cà phê', sku: null, status: 'INACTIVE' },
    ];
    api.listRequests[0].next({ rows: [SYSTEM], total: 1 });
    page.openCopy(SYSTEM);
    api.detailRequests[0].next(SYSTEM);
    expect(page.copyOpen()).toBeTrue();
    expect(page.copyCode).toBe('DO_UONG_HE_THONG');
    expect(page.copyProducts().length).toBe(2);
    page.copyCode = 'DO_UONG_RIENG';
    page.toggleProduct('p-1', true);
    page.confirmCopy();
    expect(page.saving()).toBeTrue();
    api.copyRequests[0].next({ ...OWN, movedProductCount: 1 });
    expect(page.copyOpen()).toBeFalse();
    expect(page.notice()).toContain('chuyển 1 sản phẩm');
    api.listRequests[1].next({ rows: [SYSTEM], total: 1 });
    expect(page.notice()).toContain('chuyển 1 sản phẩm');
  });

  it('replace requires target when totalCount > 0 and keeps notice', () => {
    const page = createPage('MERCHANT');
    api.listRequests[0].next({ rows: [OWN], total: 1 });
    page.openReplace(OWN);
    api.detailRequests[0].next(OWN);
    expect(page.replaceOpen()).toBeTrue();
    expect(page.replacementRequired()).toBeTrue();
    expect(page.canConfirmReplace()).toBeFalse();
    page.replacementId.set('sys-1');
    expect(page.canConfirmReplace()).toBeTrue();
    page.confirmReplace();
    api.replaceRequests[0].next(2);
    expect(page.replaceOpen()).toBeFalse();
    expect(page.notice()).toContain('chuyển 2 sản phẩm');
  });

  it('workspace switch closes modal, cancels stale list, no stuck saving', () => {
    const page = createPage('MERCHANT');
    page.openCreate();
    expect(page.editorOpen()).toBeTrue();
    contextType.set('STORE');
    workingContext.set({
      contextType: 'STORE', groupId: null, merchantId: null, storeId: 's-1',
    });
    TestBed.flushEffects();
    expect(page.editorOpen()).toBeFalse();
    expect(page.saving()).toBeFalse();
    expect(page.canWriteContext()).toBeFalse();
    expect(page.rows()).toEqual([]);
    // Response của request MERCHANT cũ về muộn không đổ dữ liệu cũ.
    api.listRequests[0].next({ rows: [OWN], total: 1 });
    expect(page.rows()).toEqual([]);
    api.listRequests[1].next({ rows: [OWN], total: 1 });
    expect(page.rows()).toEqual([OWN]);
  });

  it('copy products load error locks save until retry succeeds', () => {
    const page = createPage('MERCHANT', 'SYSTEM');
    api.productsError = true;
    api.listRequests[0].next({ rows: [SYSTEM], total: 1 });
    page.openCopy(SYSTEM);
    api.detailRequests[0].next(SYSTEM);
    expect(page.copyOpen()).toBeTrue();
    expect(page.copyProductsError()).not.toBe('');
    page.copyCode = 'DO_UONG_RIENG';
    page.confirmCopy();
    // Nạp đa trang lỗi: khóa Lưu, không gửi copy với danh sách thiếu.
    expect(api.copyRequests.length).toBe(0);
    expect(page.saving()).toBeFalse();
    api.productsError = false;
    api.products = [
      { productId: 'p-1', name: 'Trà', sku: 'SKU1', status: 'ACTIVE' },
    ];
    page.retryCopyProducts();
    expect(page.copyProductsError()).toBe('');
    expect(page.copyProducts().length).toBe(1);
    page.confirmCopy();
    expect(api.copyRequests.length).toBe(1);
  });
});
