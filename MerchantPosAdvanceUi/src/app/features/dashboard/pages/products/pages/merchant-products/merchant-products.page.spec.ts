import { HttpContext } from '@angular/common/http';
import { WritableSignal, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute } from '@angular/router';
import { Observable, Subject, of, throwError } from 'rxjs';
import { describe, expect, it } from 'vitest';
import { WORKSPACE_CONTEXT_TARGET } from '../../../../../../core/auth-http-context';
import { AuthorizationFacade } from '../../../../../../core/authorization/authorization.facade';
import { StoreContextService } from '../../../../../../core/services/merchants/store-context.service';
import { ApiService } from '../../../../../../core/services/systems/api.service';
import {
  MerchantProductCapability,
  MerchantProductDetail,
  MerchantProductItem,
  MerchantProductMode,
  MerchantProductPage,
  MerchantStoreSetting,
  MerchantProductTemplate,
  MerchantProductsApi,
  collectAllPages,
  describeMerchantProductError,
  generateInternalBarcode,
  generateMerchantProductSku,
  imageActionFor,
  merchantProductAccess,
  missingAdoptFields,
  uomSourceLabel,
  validateMerchantProductForm,
  validateMerchantProductUnit,
} from './merchant-products.api';
import {
  MerchantProductsPage,
  merchantProductContextAccess,
  merchantProductContextBanner,
  merchantProductStatusLabel,
} from './merchant-products.page';

const ITEM: MerchantProductItem = {
  productId: 'p-1', merchantId: 'm-1', name: 'Cà phê lon', description: null,
  sku: 'CF-1', barcode: '8931', categoryId: 'c-1', categoryName: 'Đồ uống',
  baseUomCode: 'LON', baseUomName: 'Lon', vatClassificationCode: 'VAT_10',
  productKind: 'GOODS', trackInventory: true, imageUrl: null,
  status: 'ACTIVE', sourceProductId: null, version: 3, conversionCount: 2,
};
const DETAIL: MerchantProductDetail = {
  ...ITEM,
  units: [{
    id: 'u-1', sellingUnitCode: 'LON', sellingUnitName: 'Lon',
    sellingUnitSymbol: null, baseUnitCode: 'LON', conversionFactor: 1,
    status: 'ACTIVE', version: 1, referencedByOrders: false, isBase: true,
    barcode: '8931', isDefaultSelling: true, isDefaultPurchasing: true,
    allowFractional: false,
  }],
  hasTransaction: false, baseUomLocked: false, productKindLocked: false,
  stockOnHand: 10,
};
const TEMPLATE: MerchantProductTemplate = {
  templateId: 't-1', templateCode: 'SYS_CA_PHE', name: 'Cà phê mẫu',
  description: 'Mẫu', categoryId: 'c-1', categoryName: 'Đồ uống',
  baseUomCode: null, baseUomName: null, vatClassificationCode: null,
  productKind: null, imageUrl: 'https://example.test/ca-phe.jpg',
  businessActivityCode: 'FNB', status: 'ACTIVE', alreadyAdopted: false,
};
const WORKSPACE = { type: 'MERCHANT', id: 'm-1' } as const;

describe('MerchantProductsApi contract Backend 2c', () => {
  it('calls new endpoints with workspace target, never old template endpoint', () => {
    const calls: {
      method: string; url: string; body?: unknown;
      params?: unknown; context?: HttpContext;
    }[] = [];
    const record = (method: string) =>
      (url: string, a?: unknown, _h?: unknown, o?: { context?: HttpContext }) => {
        calls.push({
          method, url,
          body: method === 'GET' ? undefined : a,
          params: method === 'GET' ? a : undefined,
          context: o?.context,
        });
        // GET danh sách trả mảng; POST đơn vị và PUT cài đặt Điểm trả
        // đối tượng đơn lẻ đúng hợp đồng toItem, tránh lỗi unhandled.
        return of({ data: method === 'GET' && (url.endsWith('/templates')
            || url.endsWith('/units')
            || url.endsWith('/store-selling-settings')
            || url === '/api/v1/units' || url === '/api/v1/vat-classifications')
          ? []
          : url.endsWith('/capabilities')
            ? {
              mode: 'GOODS_ONLY', configured: true, allowedKinds: ['GOODS'],
              defaultKind: 'GOODS', activityGroupCodes: ['SALES'],
              message: null,
            }
            : url.endsWith('/status') && !url.includes('/units/')
            ? { product: ITEM, stockOnHand: 1, stockWarning: null }
            : url.includes('/units')
              ? { sellingUnitCode: 'THUNG' }
              : url.endsWith('/store-selling-settings')
                ? {
                  storeId: 's-1', productId: 'p-1', sellingEnabled: true,
                  posVisible: true, displayOrder: 2, localNote: 'Quầy chính',
                  version: 1,
                }
                : url === '/api/v1/media/product-images'
                  ? { publicId: 'pub-1', secureUrl: 'https://example.test/a.jpg' }
                  : method === 'GET' && url === '/api/v1/products'
                    ? { content: [ITEM], totalElements: 1 }
                    : ITEM });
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
    const api = TestBed.inject(MerchantProductsApi);
    api.list(WORKSPACE, {
      keyword: 'cà phê', categoryId: '', status: 'ACTIVE',
      productKind: '', page: 0, size: 20,
    }).subscribe();
    api.capabilities(WORKSPACE).subscribe();
    api.templates(WORKSPACE, '').subscribe();
    api.adopt(WORKSPACE, {
      templateId: 't-1', name: 'Cà phê', description: null, sku: 'CF-1',
      barcode: null, categoryId: 'c-1', baseUomCode: 'LON',
      vatClassificationCode: 'VAT_10', productKind: 'GOODS',
      trackInventory: true, imageAction: 'KEEP', imagePublicId: null,
      imageSecureUrl: TEMPLATE.imageUrl,
    }).subscribe();
    api.update(WORKSPACE, 'p-1', {
      name: 'Cà phê', description: null, sku: 'CF-1', barcode: null,
      categoryId: 'c-1', baseUomCode: 'LON',
      vatClassificationCode: 'VAT_10', productKind: 'GOODS',
      trackInventory: true, imageAction: 'KEEP', imagePublicId: null,
      imageSecureUrl: null, expectedVersion: 3,
    }).subscribe();
    api.createUnit(WORKSPACE, 'p-1', {
      uomCode: 'THUNG_CHUOI_32_KY_TU_TOI_DA', conversionFactor: 24,
      barcode: '8932', isDefaultSelling: true, isDefaultPurchasing: false,
      expectedVersion: 3,
    }).subscribe();
    api.updateStoreSetting(WORKSPACE, {
      storeId: 's-1', productId: 'p-1', sellingEnabled: false,
      posVisible: true, displayOrder: 2, localNote: 'Quầy chính',
      expectedVersion: 0,
    }).subscribe();
    api.selectableUnits(WORKSPACE).subscribe();
    api.uploadImage(
      WORKSPACE, new File(['x'], 'a.jpg'), 'key-1').subscribe();

    const urls = calls.map((call) => call.method + ' ' + call.url);
    expect(urls).toContain('GET /api/v1/products');
    expect(urls).toContain('GET /api/v1/products/capabilities');
    expect(urls).toContain('GET /api/v1/products/templates');
    expect(urls).toContain('POST /api/v1/products/adopt');
    expect(urls).toContain('PUT /api/v1/products/p-1');
    expect(urls).toContain('POST /api/v1/products/p-1/units');
    expect(urls).toContain('PUT /api/v1/products/store-selling-settings');
    expect(urls).toContain('GET /api/v1/units');
    expect(urls).toContain('POST /api/v1/media/product-images');
    expect(urls.join(' ')).not.toContain('/api/v1/product-templates');
    for (const call of calls) {
      expect(call.context?.get(WORKSPACE_CONTEXT_TARGET))
        .toEqual({ type: 'MERCHANT', id: 'm-1' });
    }
    const adopt = calls.find((call) => call.url.endsWith('/adopt'));
    expect(adopt?.body).toMatchObject({
      imageAction: 'KEEP', imagePublicId: null, sku: 'CF-1',
    });
    const update = calls.find((call) => call.method === 'PUT'
      && call.url === '/api/v1/products/p-1');
    expect(update?.body).toMatchObject({ expectedVersion: 3 });
    const upload = calls.find(
      (call) => call.url === '/api/v1/media/product-images');
    expect(upload?.body).toBeInstanceOf(FormData);
  });

  it('maps permissions and three-context matrix', () => {
    const access = merchantProductAccess([
      'PRODUCT_READ', 'PRODUCT_MANAGE', 'STORE_PRODUCT_OVERRIDE',
    ]);
    expect(access).toEqual({
      canRead: true, canCreate: true, canAdopt: true, canManage: true,
      canStoreSellingRead: true, canStoreSellingWrite: true,
    });
    expect(merchantProductAccess(['PRODUCT_CATALOG']).canRead).toBe(true);
    expect(merchantProductAccess(['PRODUCT_ADOPTION']).canAdopt).toBe(true);
    expect(merchantProductContextAccess('GROUP', access)).toMatchObject({
      readOnlyCatalog: true, canCreate: false, canAdopt: false,
      canManageCatalog: false, canWriteStoreSetting: false,
    });
    expect(merchantProductContextAccess('MERCHANT', access)).toMatchObject({
      readOnlyCatalog: false, canCreate: true, canManageCatalog: true,
      canWriteStoreSetting: true,
    });
    expect(merchantProductContextAccess('STORE', access)).toMatchObject({
      readOnlyCatalog: true, canCreate: false, canManageCatalog: false,
      canWriteStoreSetting: true,
    });
    for (const type of ['GROUP', 'MERCHANT', 'STORE'] as const) {
      const banner = merchantProductContextBanner(type, 'list');
      expect(banner).not.toMatch(/\b(GROUP|MERCHANT|STORE)\b/);
    }
    expect(merchantProductContextBanner('GROUP', 'list'))
      .toContain('Hệ Thống Kinh Doanh');
    expect(merchantProductContextBanner('STORE', 'store-selling'))
      .toContain('chính điểm này');
  });

  it('validates adopt missing fields, form, unit factor and image states', () => {
    expect(missingAdoptFields(TEMPLATE)).toEqual([
      'đơn vị cơ sở', 'phân loại thuế VAT', 'loại sản phẩm',
    ]);
    expect(validateMerchantProductForm({
      name: 'Cà phê', sku: '', barcode: '', categoryId: 'c-1',
      baseUomCode: 'LON', vatClassificationCode: 'VAT_10',
      productKind: 'GOODS', reason: '',
    })).toBe(''); // SKU trống: Backend tự sinh
    expect(validateMerchantProductForm({
      name: 'Cà phê', sku: 'CF-1', barcode: '', categoryId: 'c-1',
      baseUomCode: 'X'.repeat(33), vatClassificationCode: 'VAT_10',
      productKind: 'GOODS', reason: '',
    })).toContain('32');
    expect(validateMerchantProductUnit({
      uomCode: 'THUNG', conversionFactor: 0.5, barcode: '',
      baseAllowFractional: true, isBase: false,
    })).toContain('nhỏ hơn 1');
    expect(validateMerchantProductUnit({
      uomCode: 'THUNG', conversionFactor: 1.5, barcode: '',
      baseAllowFractional: false, isBase: false,
    })).toContain('số nguyên');
    expect(validateMerchantProductUnit({
      uomCode: 'THUNG', conversionFactor: 24, barcode: '',
      baseAllowFractional: false, isBase: false,
    })).toBe('');
    expect(imageActionFor({ publicId: 'p', secureUrl: 'u' }, 'create'))
      .toBe('ATTACH');
    expect(imageActionFor({ publicId: null, secureUrl: 'u' }, 'adopt'))
      .toBe('KEEP');
    expect(imageActionFor({ publicId: null, secureUrl: 'u' }, 'create'))
      .toBe('REMOVE');
    expect(imageActionFor(null, 'edit')).toBe('REMOVE');
    expect(uomSourceLabel('SYSTEM')).toBe('Hệ thống');
    expect(uomSourceLabel('MERCHANT')).toBe('Chuỗi Kinh Doanh');
    expect(merchantProductStatusLabel('ACTIVE')).toBe('Đang hoạt động');
    expect(merchantProductStatusLabel('INACTIVE')).toBe('Đã ngưng');
    expect(describeMerchantProductError({
      status: 409, error: { code: 'PRODUCT_ALREADY_ADOPTED' },
    })).toContain('đã nhận Sản phẩm mẫu');
    expect(describeMerchantProductError({
      status: 409, error: { code: 'PRODUCT_INACTIVE_CANNOT_ENABLE_SELLING' },
    })).toContain('đã ngưng');
    // Backend trả mã lỗi ở field status, không phải code.
    expect(describeMerchantProductError({
      status: 400,
      error: { status: 'PRODUCT_KIND_NOT_ALLOWED_BY_CAPABILITY' },
    })).toContain('hoạt động kinh doanh');
    expect(generateMerchantProductSku('Cà Phê Pha Máy'))
      .toMatch(/^CA-PHE-PHA-MAY-[A-Z0-9]{6}$/);
    const barcode = generateInternalBarcode();
    expect(barcode).toMatch(/^200\d{10}$/);
    expect(merchantProductContextBanner(null, 'list'))
      .toContain('Chuỗi Kinh Doanh');
  });

  it('collectAllPages stops at total and rejects incomplete loads', () => {
    const pages = [
      { rows: [{ id: 'a' }, { id: 'b' }], total: 3 },
      { rows: [{ id: 'b' }, { id: 'c' }], total: 3 },
    ];
    let seen: readonly { id: string }[] = [];
    collectAllPages((page) => of(pages[page]), (row) => row.id)
      .subscribe((rows) => { seen = rows; });
    expect(seen.map((row) => row.id)).toEqual(['a', 'b', 'c']);
    let failed = false;
    collectAllPages(
      () => of({ rows: [{ id: 'a' }], total: 3 }), (row) => row.id,
    ).subscribe({ error: () => { failed = true; } });
    // Trang đầu chưa đủ tổng nên collectAllPages nạp tiếp trang sau;
    // fake trả cùng trang nên khử trùng và cuối cùng báo thiếu.
    expect(failed).toBe(true);
    let networkFailed = false;
    collectAllPages(
      () => throwError(() => new Error('mạng')), (row: { id: string }) => row.id,
    ).subscribe({ error: () => { networkFailed = true; } });
    expect(networkFailed).toBe(true);
  });
});

class FakeMerchantProductsApi {
  capabilityResult: MerchantProductCapability = {
    mode: 'MIXED', configured: true,
    allowedKinds: ['GOODS', 'SERVICE'], defaultKind: null,
    activityGroupCodes: ['SALES', 'SERVICE'], message: null,
  };
  capabilityFails = false;
  capabilityCalls = 0;
  listCalls: unknown[] = [];
  listRequests: Subject<MerchantProductPage<MerchantProductItem>>[] = [];
  adoptCalls: unknown[] = [];
  createCalls: unknown[] = [];
  settingCalls: unknown[] = [];
  detailCalls = 0;

  list(_workspace: unknown, query: unknown):
    Observable<MerchantProductPage<MerchantProductItem>> {
    this.listCalls.push(query);
    const subject = new Subject<MerchantProductPage<MerchantProductItem>>();
    this.listRequests.push(subject);
    return subject;
  }
  capabilities(): Observable<MerchantProductCapability> {
    this.capabilityCalls++;
    return this.capabilityFails
      ? throwError(() => new Error('capability down'))
      : of(this.capabilityResult);
  }
  templates(): Observable<readonly MerchantProductTemplate[]> {
    return of([TEMPLATE]);
  }
  storeSettings(): Observable<readonly MerchantStoreSetting[]> { return of([]); }
  categories(_w: unknown, source: string): Observable<unknown> {
    return of({
      rows: [{
        categoryId: 'c-1', name: 'Đồ uống', scope: source, status: 'ACTIVE',
      }],
      total: 1,
    });
  }
  selectableUnits(): Observable<unknown> {
    return of([
      {
        code: 'LON', displayName: 'Lon', symbol: null, source: 'SYSTEM',
        status: 'ACTIVE', allowFractional: false,
      },
      {
        code: 'THUNG_RIENG', displayName: 'Thùng riêng', symbol: null,
        source: 'MERCHANT', status: 'ACTIVE', allowFractional: false,
      },
    ]);
  }
  vatClassifications(): Observable<unknown> {
    return of([{ code: 'VAT_10', name: 'VAT 10%', ratePercent: 10, status: 'ACTIVE' }]);
  }
  childMerchants(): Observable<unknown> {
    return of({ rows: [{ id: 'm-1', name: 'Chuỗi một', type: 'MERCHANT', merchantId: null, merchantName: null }], total: 1 });
  }
  childStores(): Observable<unknown> {
    return of({ rows: [{ id: 's-1', name: 'Điểm một', type: 'STORE', merchantId: 'm-1', merchantName: 'Chuỗi một' }], total: 1 });
  }
  detail(): Observable<MerchantProductDetail> {
    this.detailCalls++;
    return of(DETAIL);
  }
  create(_w: unknown, payload: unknown): Observable<MerchantProductItem> {
    this.createCalls.push(payload);
    return of(ITEM);
  }
  adopt(_w: unknown, payload: unknown): Observable<MerchantProductItem> {
    this.adoptCalls.push(payload);
    return of(ITEM);
  }
  update(): Observable<MerchantProductItem> { return of(ITEM); }
  changeStatus(): Observable<unknown> {
    return of({ product: ITEM, stockOnHand: 10, stockWarning: null });
  }
  createUnit(): Observable<unknown> { return of(DETAIL.units[0]); }
  updateUnit(): Observable<unknown> { return of(DETAIL.units[0]); }
  changeUnitStatus(): Observable<unknown> { return of(DETAIL.units[0]); }
  updateStoreSetting(_w: unknown, payload: unknown): Observable<unknown> {
    this.settingCalls.push(payload);
    return of({
      storeId: 's-1', productId: 'p-1', sellingEnabled: false,
      posVisible: true, displayOrder: null, localNote: '', version: 1,
    });
  }
  uploadImage(): Observable<unknown> {
    return of({ publicId: 'pub-1', secureUrl: 'https://example.test/a.jpg' });
  }
}

describe('MerchantProductsPage three contexts and guards', () => {
  let api: FakeMerchantProductsApi;
  let contextType: WritableSignal<string>;
  let workingContext: WritableSignal<unknown>;

  function createPage(
    type: 'GROUP' | 'MERCHANT' | 'STORE',
    mode: MerchantProductMode = 'list',
    codes: readonly string[] = [
      'PRODUCT_READ', 'PRODUCT_MANAGE', 'STORE_PRODUCT_OVERRIDE',
    ],
  ): MerchantProductsPage {
    api = new FakeMerchantProductsApi();
    contextType = signal<string>(type);
    workingContext = signal<unknown>({
      contextType: type,
      groupId: type === 'GROUP' ? 'g-1' : null,
      merchantId: type === 'MERCHANT' ? 'm-1' : null,
      storeId: type === 'STORE' ? 's-1' : null,
    });
    TestBed.configureTestingModule({
      providers: [
        { provide: MerchantProductsApi, useValue: api },
        {
          provide: ActivatedRoute,
          useValue: { snapshot: { data: { merchantProductMode: mode } } },
        },
        {
          provide: AuthorizationFacade,
          useValue: {
            ready: signal(true),
            canAny: (list: readonly string[]) =>
              list.some((code) => codes.includes(code)),
          },
        },
        {
          provide: StoreContextService,
          useValue: {
            contextType,
            workingContext,
            groupId: signal('g-1'),
            merchantId: signal('m-1'),
            currentStoreId: signal('s-1'),
            currentStoreName: signal('Điểm một'),
            stores: signal([{ storeId: 's-1', storeName: 'Điểm một' }]),
          },
        },
      ],
    });
    const page = TestBed.runInInjectionContext(() => new MerchantProductsPage());
    TestBed.flushEffects();
    return page;
  }

  it('GROUP is read-only and waits for a child chain before listing', () => {
    const page = createPage('GROUP');
    expect(page.needsChildMerchant()).toBe(true);
    expect(api.listCalls.length).toBe(0);
    expect(page.canCreate()).toBe(false);
    expect(page.canManageCatalog()).toBe(false);
    expect(page.banner()).toContain('Hệ Thống Kinh Doanh');
    page.selectChildMerchant('m-1');
    expect(api.listCalls.length).toBe(1);
    expect(api.listCalls[0]).toMatchObject({ merchantId: 'm-1' });
  });

  it('MERCHANT adopts one step with pre-fill, missing fields and KEEP image', () => {
    const page = createPage('MERCHANT', 'templates');
    expect(page.templates()).toEqual([TEMPLATE]);
    page.openAdopt(TEMPLATE);
    expect(page.formOpen()).toBe(true);
    expect(page.formName).toBe('Cà phê mẫu');
    expect(page.formCategoryId).toBe('c-1');
    expect(page.formBaseUomCode).toBe('');
    expect(page.imageValue()).toEqual({
      publicId: null, secureUrl: TEMPLATE.imageUrl,
    });
    page.submitForm();
    expect(api.adoptCalls.length).toBe(0);
    // SKU trống hợp lệ (Backend tự sinh); thiếu đơn vị cơ sở mới chặn.
    expect(page.formError()).toContain('đơn vị cơ sở');
    page.formSku = 'CF-1';
    page.formBaseUomCode = 'LON';
    page.formVatCode = 'VAT_10';
    page.onKindChange('GOODS');
    page.submitForm();
    expect(api.adoptCalls.length).toBe(1);
    expect(api.adoptCalls[0]).toMatchObject({
      templateId: 't-1', sku: 'CF-1', baseUomCode: 'LON',
      vatClassificationCode: 'VAT_10', productKind: 'GOODS',
      imageAction: 'KEEP', imagePublicId: null,
    });
    expect(page.formOpen()).toBe(false);
    expect(page.notice()).toContain('Đã nhận Sản phẩm mẫu');
  });

  it('SERVICE hides multi-unit and forces inventory tracking off', () => {
    const page = createPage('MERCHANT');
    api.listRequests[0].next({ rows: [ITEM], total: 1 });
    page.openUnits({ ...ITEM, productKind: 'SERVICE' });
    expect(api.detailCalls).toBe(0);
    expect(page.unitsOpen()).toBe(false);
    page.openCreate();
    page.onKindChange('SERVICE');
    expect(page.formTrackInventory).toBe(false);
  });

  it('creates lot-tracked goods with an explicitly selected picking policy only', () => {
    const page = createPage('MERCHANT');
    page.openCreate();
    page.formName = 'Lô trà';
    page.formSku = 'TRA-LO';
    page.formCategoryId = 'c-1';
    page.formBaseUomCode = 'LON';
    page.formVatCode = 'VAT_10';
    page.onKindChange('GOODS');
    page.setNewInventoryMode('LOT');
    page.submitForm();
    expect(api.createCalls).toHaveLength(0);
    expect(page.formError()).toContain('Chọn cách xuất lô');
    page.formPickingPolicy = 'FEFO';
    page.submitForm();
    expect(api.createCalls[0]).toMatchObject({
      trackInventory: true, inventoryTrackingMode: 'LOT_TRACKED', pickingPolicy: 'FEFO',
    });
  });

  it('only sends a turnover activity when explicitly assigned to GOODS', () => {
    const page = createPage('MERCHANT');
    page.openCreate();
    page.formName = 'Hàng trực tiếp';
    page.formSku = 'VAT-DIRECT';
    page.formCategoryId = 'c-1';
    page.formBaseUomCode = 'LON';
    page.formVatCode = 'VAT_10';
    page.onKindChange('GOODS');
    page.formTurnoverActivity = 'DISTRIBUTION_GOODS';
    page.submitForm();
    expect(api.createCalls[0]).toMatchObject({ turnoverActivityCode: 'DISTRIBUTION_GOODS' });
  });

  it('uploading locks save; lazy load does not double-fire', () => {
    const page = createPage('MERCHANT');
    api.listRequests[0].next({ rows: [ITEM], total: 30 });
    page.openCreate();
    page.formName = 'Cà phê';
    page.formSku = 'CF-2';
    page.formCategoryId = 'c-1';
    page.formBaseUomCode = 'LON';
    page.formVatCode = 'VAT_10';
    page.onKindChange('GOODS');
    page.onUploadingChange(true);
    expect(page.formLocked()).toBe(true);
    page.submitForm();
    expect(api.createCalls.length).toBe(0);
    page.onUploadingChange(false);
    page.submitForm();
    expect(api.createCalls.length).toBe(1);
    const before = api.listCalls.length;
    page.onLazyLoad({ first: 0, rows: 20 });
    expect(api.listCalls.length).toBe(before);
    page.onLazyLoad({ first: 20, rows: 20 });
    expect(api.listCalls.length).toBe(before + 1);
    page.onLazyLoad({ first: 20, rows: 0 });
    expect(api.listCalls.length).toBe(before + 1);
  });

  it('capability GOODS_ONLY pre-fills kind and disables SERVICE', () => {
    const page = createPage('MERCHANT');
    api.capabilityResult = {
      mode: 'GOODS_ONLY', configured: true, allowedKinds: ['GOODS'],
      defaultKind: 'GOODS', activityGroupCodes: ['SALES'], message: null,
    };
    page.openCreate();
    expect(api.capabilityCalls).toBe(1);
    expect(page.formKind).toBe('GOODS');
    expect(page.kindAllowed('GOODS')).toBe(true);
    expect(page.kindAllowed('SERVICE')).toBe(false);
    expect(page.capabilityHint()).toContain('bán Hàng hóa');
    expect(page.capabilityBlocksSave()).toBe(false);
    page.onKindChange('SERVICE');
    expect(page.capabilityBlocksSave()).toBe(true);
    expect(page.formLocked()).toBe(true);
    expect(page.capabilityHint()).toContain('Bổ sung hoạt động');
  });

  it('adopt SERVICE template is blocked when chain only sells goods', () => {
    const page = createPage('MERCHANT', 'templates');
    api.capabilityResult = {
      mode: 'GOODS_ONLY', configured: true, allowedKinds: ['GOODS'],
      defaultKind: 'GOODS', activityGroupCodes: ['SALES'], message: null,
    };
    page.openAdopt({ ...TEMPLATE, productKind: 'SERVICE' });
    expect(page.formKind).toBe('SERVICE');
    expect(page.capabilityBlocksSave()).toBe(true);
    expect(page.formLocked()).toBe(true);
    page.formSku = 'DV-1';
    page.formBaseUomCode = 'LON';
    page.formVatCode = 'VAT_10';
    page.submitForm();
    expect(api.adoptCalls.length).toBe(0);
  });

  it('capability load failure warns but does not hard-lock the form', () => {
    const page = createPage('MERCHANT');
    api.capabilityFails = true;
    page.openCreate();
    expect(page.capability()).toBeNull();
    expect(page.capabilityError()).toContain('vẫn lưu được');
    expect(page.capabilityBlocksSave()).toBe(false);
    expect(page.kindAllowed('SERVICE')).toBe(true);
  });

  it('STORE reads catalog and edits only its own store setting', () => {
    const page = createPage('STORE', 'store-selling');
    expect(page.canManageCatalog()).toBe(false);
    expect(page.canWriteStoreSetting()).toBe(true);
    expect(page.selectedStoreId()).toBe('s-1');
    expect(page.storeOptions()).toEqual([{ id: 's-1', name: 'Điểm một' }]);
    api.listRequests[0].next({ rows: [ITEM], total: 1 });
    // Draft được tạo sẵn khi nạp dữ liệu, template [(ngModel)] chỉ
    // đọc cùng một object, không tạo/ghi Map trong lúc render.
    const draft = page.settingDraft(ITEM);
    expect(draft).toMatchObject({
      sellingEnabled: true, posVisible: true, version: 0,
    });
    expect(page.settingDraft(ITEM)).toBe(draft);
    draft.sellingEnabled = false;
    page.submitStoreSetting(ITEM);
    expect(api.settingCalls[0]).toMatchObject({
      storeId: 's-1', productId: 'p-1', sellingEnabled: false,
      posVisible: true, expectedVersion: 0,
    });
  });

  it('workspace switch closes modal and resets stale data', () => {
    const page = createPage('MERCHANT');
    api.listRequests[0].next({ rows: [ITEM], total: 1 });
    page.openCreate();
    expect(page.formOpen()).toBe(true);
    contextType.set('STORE');
    workingContext.set({
      contextType: 'STORE', groupId: null, merchantId: null, storeId: 's-1',
    });
    TestBed.flushEffects();
    expect(page.formOpen()).toBe(false);
    expect(page.rows()).toEqual([]);
    expect(page.canCreate()).toBe(false);
    expect(page.banner()).toContain('Điểm Kinh Doanh');
  });
});
