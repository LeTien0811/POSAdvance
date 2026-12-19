import { HttpErrorResponse, provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { Observable, Subject, of, throwError } from 'rxjs';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import { environment } from '../../core/environment';
import { SystemSessionService, SystemViewAction } from '../../core/system-session.service';
import { SystemCategoriesApi } from '../system-categories/system-categories.api';
import { SystemUnitsApi } from '../system-units/system-units.api';
import {
  SystemVatClassificationsApi,
} from '../system-vat-classifications/system-vat-classifications.api';
import {
  SystemProductItem,
  SystemProductPage,
  SystemProductsApi,
  collectAllPages,
  describeSystemProductError,
  systemProductAccess,
} from './system-products.api';
import {
  SystemProductsPageComponent,
  validateSystemProductForm,
  validateSystemProductReason,
} from './system-products.page';

const ITEM: SystemProductItem = {
  productId: 'tpl-1', templateCode: 'SYS_CA_PHE_SUA', name: 'Cà phê sữa đá',
  description: null, businessActivityCode: 'FNB',
  imageUrl: 'https://res.cloudinary.com/demo/image/upload/v1/posadvance/system/products/abc.jpg',
  categoryId: 'cat-1', categoryCode: 'SYS_DO_UONG', categoryName: 'Đồ uống',
  baseUomCode: null, baseUomName: null,
  vatClassificationCode: null, vatClassificationName: null,
  productKind: null, status: 'ACTIVE', version: 2,
  adoptionCount: 3, activeAdoptionCount: 2,
  createdAt: null, updatedAt: null,
};

describe('SystemProductsApi', () => {
  const base = environment.backendUrl + '/api/v1/system/products';
  let api: SystemProductsApi;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    api = TestBed.inject(SystemProductsApi);
    http = TestBed.inject(HttpTestingController);
  });
  afterEach(() => http.verify());

  it('lists with keyword/status/activity/page/size and unwraps page', () => {
    let page: SystemProductPage | undefined;
    api.list(' cà phê ', 'ACTIVE', 'FNB', 1, 20).subscribe((value) => page = value);
    const req = http.expectOne((request) => request.url === base);
    expect(req.request.params.get('keyword')).toBe('cà phê');
    expect(req.request.params.get('status')).toBe('ACTIVE');
    expect(req.request.params.get('businessActivityCode')).toBe('FNB');
    req.flush({ data: { content: [ITEM], totalElements: 21 } });
    expect(page?.rows).toEqual([ITEM]);
    expect(page?.total).toBe(21);
  });

  it('creates with ATTACH image and optional UOM/VAT/kind empty; status sends reason/version', () => {
    api.create({
      templateCode: 'SYS_CA_PHE_SUA', name: 'Cà phê sữa đá', description: null,
      businessActivityCode: 'FNB', categoryId: 'cat-1',
      baseUomCode: null, vatClassificationCode: null, productKind: null,
      imageAction: 'ATTACH', imagePublicId: 'posadvance/system/products/abc',
      imageSecureUrl: ITEM.imageUrl, reason: 'Bổ sung mẫu',
    }).subscribe();
    const create = http.expectOne(base);
    expect(create.request.method).toBe('POST');
    expect(create.request.body.imageAction).toBe('ATTACH');
    expect(create.request.body.baseUomCode).toBeNull();
    create.flush({ data: ITEM });

    api.changeStatus('tpl-1', {
      status: 'INACTIVE', reason: 'Ngưng mẫu', expectedVersion: 2,
    }).subscribe();
    const status = http.expectOne(base + '/tpl-1/status');
    expect(status.request.method).toBe('PATCH');
    expect(status.request.body.expectedVersion).toBe(2);
    status.flush({ data: { ...ITEM, status: 'INACTIVE', version: 3 } });
  });

  it('uploads image via SYSTEM media endpoint with Idempotency-Key', () => {
    let value: { publicId: string | null; secureUrl: string } | undefined;
    api.uploadImage(new File(['x'], 'a.jpg', { type: 'image/jpeg' }), 'key-1')
      .subscribe((uploaded) => value = uploaded);
    const req = http.expectOne(
      environment.backendUrl + '/api/v1/system/media/product-images');
    expect(req.request.method).toBe('POST');
    expect(req.request.headers.get('Idempotency-Key')).toBe('key-1');
    expect(req.request.body instanceof FormData).toBe(true);
    req.flush({
      data: {
        publicId: 'posadvance/system/products/abc', secureUrl: ITEM.imageUrl,
      },
    });
    expect(value?.publicId).toBe('posadvance/system/products/abc');
  });
});

describe('systemProductAccess, validation, collectAllPages, errors', () => {
  const views = (actions: readonly string[]): readonly SystemViewAction[] =>
    [{ id: 'SYSTEM_PRODUCTS', actions }];

  it('READ read-only, MANAGE can write, no view no access', () => {
    expect(systemProductAccess(views(['READ'])))
      .toEqual({ canRead: true, canManage: false });
    expect(systemProductAccess(views(['MANAGE'])))
      .toEqual({ canRead: true, canManage: true });
    expect(systemProductAccess([])).toEqual({ canRead: false, canManage: false });
  });

  it('requires SYS_ code max 64 + category + reason on create; edit code grandfathered', () => {
    const base = {
      name: 'Cà phê sữa đá', categoryId: 'cat-1', description: '',
      businessActivityCode: 'FNB', reason: 'Lý do',
    };
    expect(validateSystemProductForm({ ...base, creating: true, templateCode: 'CA_PHE' }))
      .toContain('SYS_');
    expect(validateSystemProductForm({
      ...base, creating: true, templateCode: 'SYS_' + 'A'.repeat(61),
    })).toContain('64');
    expect(validateSystemProductForm({ ...base, creating: true, templateCode: 'SYS_CA_PHE', categoryId: '' }))
      .toContain('danh mục');
    expect(validateSystemProductForm({ ...base, creating: false, templateCode: 'MA_CU' }))
      .toBe('');
    expect(validateSystemProductReason('   ')).not.toBe('');
  });

  it('collectAllPages stops at total, dedups, errors when incomplete', () => {
    const pages = [
      { rows: [{ id: 'a' }, { id: 'b' }], total: 3 },
      { rows: [{ id: 'b' }, { id: 'c' }], total: 3 },
    ];
    let rows: readonly { id: string }[] | undefined;
    collectAllPages((page) => of(pages[page]), (row) => row.id, 2)
      .subscribe((value) => rows = value);
    expect(rows?.map((row) => row.id)).toEqual(['a', 'b', 'c']);

    let failed = '';
    collectAllPages(
      (page) => of(page === 0
        ? { rows: [{ id: 'a' }], total: 3 }
        : { rows: [] as { id: string }[], total: 3 }),
      (row) => row.id, 1,
    ).subscribe({ error: (e: Error) => failed = e.message });
    expect(failed).toContain('chưa đủ');
  });

  it('diễn giải 409 trùng mã mẫu ở message thành tiếng Việt', () => {
    const message = describeSystemProductError(new HttpErrorResponse({
      status: 409,
      error: {
        message: 'PRODUCT_TEMPLATE_CODE_ALREADY_EXISTS', status: 'CONFLICT_001',
      },
    }));
    expect(message).toContain('409');
    expect(message).toContain('SYS_');
  });
});

class FakeProductsApi {
  readonly listRequests: Subject<SystemProductPage>[] = [];
  readonly updateRequests: Subject<SystemProductItem>[] = [];
  readonly statusRequests: Subject<SystemProductItem>[] = [];
  readonly createPayloads: unknown[] = [];
  list(): Subject<SystemProductPage> {
    const subject = new Subject<SystemProductPage>();
    this.listRequests.push(subject);
    return subject;
  }
  create(payload: unknown): Observable<SystemProductItem> {
    this.createPayloads.push(payload);
    return of(ITEM);
  }
  update(): Subject<SystemProductItem> {
    const subject = new Subject<SystemProductItem>();
    this.updateRequests.push(subject);
    return subject;
  }
  changeStatus(): Subject<SystemProductItem> {
    const subject = new Subject<SystemProductItem>();
    this.statusRequests.push(subject);
    return subject;
  }
  adoptions(): Observable<unknown> {
    return of({
      productId: ITEM.productId, adoptionCount: 3,
      activeAdoptionCount: 2, inactiveAdoptionCount: 1,
    });
  }
  uploadImage(): Observable<unknown> {
    return of({ publicId: 'posadvance/system/products/abc', secureUrl: ITEM.imageUrl });
  }
}

const fakeCategories = {
  list: () => of({
    rows: [{
      categoryId: 'cat-1', code: 'SYS_DO_UONG', name: 'Đồ uống',
    }],
    total: 1,
  }),
};
const fakeUnits = {
  list: () => of({
    rows: [{ code: 'SYS_LY', displayName: 'Ly' }],
    total: 1,
  }),
};
const fakeVat = {
  list: () => of({
    rows: [{ code: 'VAT_8', name: 'Thuế GTGT 8%' }],
    total: 1,
  }),
};

describe('SystemProductsPageComponent guards', () => {
  let api: FakeProductsApi;

  function createPage(
    actions: readonly string[] = ['READ', 'MANAGE'],
    categories: unknown = fakeCategories,
  ): SystemProductsPageComponent {
    api = new FakeProductsApi();
    TestBed.resetTestingModule();
    TestBed.configureTestingModule({
      providers: [
        { provide: SystemProductsApi, useValue: api },
        { provide: SystemCategoriesApi, useValue: categories },
        { provide: SystemUnitsApi, useValue: fakeUnits },
        { provide: SystemVatClassificationsApi, useValue: fakeVat },
        {
          provide: SystemSessionService,
          useValue: {
            views: signal<readonly SystemViewAction[]>(
              [{ id: 'SYSTEM_PRODUCTS', actions }]),
          },
        },
      ],
    });
    return TestBed.runInInjectionContext(() => new SystemProductsPageComponent());
  }

  it('does not load without SYSTEM_PRODUCTS view; read-only cannot write', () => {
    const denied = createPage([]);
    expect(api.listRequests.length).toBe(0);
    denied.openCreate();
    expect(denied.editorOpen()).toBe(false);

    const readOnly = createPage(['READ']);
    expect(api.listRequests.length).toBe(1);
    readOnly.openCreate();
    readOnly.openEdit(ITEM);
    readOnly.openStatus(ITEM);
    expect(readOnly.editorOpen()).toBe(false);
    expect(readOnly.statusOpen()).toBe(false);
  });

  it('suggests SYS_ code from name, never overwrites manual code; thumbnail via helper', () => {
    const page = createPage();
    api.listRequests[0].next({ rows: [ITEM], total: 1 });
    expect(page.thumbnailUrl(ITEM)).toContain('c_fill,w_96,h_96');
    expect(page.missingHints(ITEM)).toContain('bổ sung dần');
    page.openCreate();
    page.formName = 'Cà phê sữa đá';
    page.onFormNameBlur();
    expect(page.formTemplateCode).toBe('SYS_CA_PHE_SUA_DA');
    page.formTemplateCode = 'SYS_MA_RIENG';
    page.onFormCodeInput();
    page.formName = 'Trà đào';
    page.onFormNameBlur();
    expect(page.formTemplateCode).toBe('SYS_MA_RIENG');
  });

  it('uploading locks save; options incomplete locks save with retry error', () => {
    const page = createPage();
    api.listRequests[0].next({ rows: [ITEM], total: 1 });
    page.openCreate();
    expect(page.optionsReady()).toBe(true);
    expect(page.saveLocked()).toBe(false);
    page.onUploadingChange(true);
    expect(page.saveLocked()).toBe(true);
    page.formName = 'Mẫu mới';
    page.formTemplateCode = 'SYS_MAU_MOI';
    page.formCategoryId = 'cat-1';
    page.formReason = 'Lý do';
    page.save();
    expect(api.createPayloads.length).toBe(0);
    page.onUploadingChange(false);
    page.save();
    expect(api.createPayloads.length).toBe(1);

    const broken = createPage(['READ', 'MANAGE'], {
      list: () => throwError(() => new HttpErrorResponse({ status: 403, error: {} })),
    });
    api.listRequests[0].next({ rows: [ITEM], total: 1 });
    broken.openCreate();
    expect(broken.optionsReady()).toBe(false);
    expect(broken.optionsError()).toContain('chưa lưu được');
    expect(broken.saveLocked()).toBe(true);
  });

  it('loadOptions dedupes in-flight request instead of aborting it', () => {
    let categoryCalls = 0;
    const pending = new Subject<{ rows: unknown[]; total: number }>();
    const page = createPage(['READ', 'MANAGE'], {
      list: () => {
        categoryCalls++;
        return pending;
      },
    });
    api.listRequests[0].next({ rows: [ITEM], total: 1 });
    page.openCreate();
    page.loadOptions();
    page.loadOptions();
    expect(categoryCalls).toBe(1);
    expect(page.optionsLoading()).toBe(true);
    pending.next({
      rows: [{ categoryId: 'cat-1', code: 'SYS_DO_UONG', name: 'Đồ uống' }],
      total: 1,
    });
    pending.complete();
    expect(page.optionsReady()).toBe(true);
    expect(page.optionsLoading()).toBe(false);
  });

  it('onLazyLoad no double-fire; 409 keeps modal+reason; keepNotice after save', () => {
    const page = createPage();
    api.listRequests[0].next({ rows: [ITEM], total: 1 });
    page.onLazyLoad({ first: 0, rows: 20 });
    page.onLazyLoad({ first: 0, rows: 0 });
    expect(api.listRequests.length).toBe(1);
    page.openEdit(ITEM);
    expect(page.formTemplateCode).toBe('SYS_CA_PHE_SUA');
    expect(page.imageValue()?.publicId).toBeNull();
    page.formReason = 'Cập nhật mô tả';
    page.save();
    api.updateRequests[0].error(new HttpErrorResponse({
      status: 409,
      error: { message: 'PRODUCT_VERSION_CONFLICT' },
    }));
    expect(page.editorOpen()).toBe(true);
    expect(page.formReason).toBe('Cập nhật mô tả');
    expect(page.formError()).toContain('409');
    page.save();
    api.updateRequests[1].next({ ...ITEM, version: 3 });
    expect(page.editorOpen()).toBe(false);
    expect(page.notice()).toContain('Đã lưu mẫu');
    expect(api.listRequests.length).toBe(2);
    api.listRequests[1].next({ rows: [ITEM], total: 1 });
    expect(page.notice()).toContain('Đã lưu mẫu');
  });

  it('status modal: adoption counts are info only, reason required, no cascade block', () => {
    const page = createPage();
    api.listRequests[0].next({ rows: [ITEM], total: 1 });
    page.openStatus(ITEM);
    expect(page.statusAdoptions()?.adoptionCount).toBe(3);
    page.confirmStatus();
    expect(api.statusRequests.length).toBe(0);
    expect(page.statusError()).toContain('lý do');
    page.reason.set('Ngưng mẫu cũ');
    page.confirmStatus();
    expect(api.statusRequests.length).toBe(1);
    api.statusRequests[0].next({ ...ITEM, status: 'INACTIVE', version: 3 });
    expect(page.statusOpen()).toBe(false);
    expect(page.notice()).toContain('không bị ảnh hưởng');
  });
});
