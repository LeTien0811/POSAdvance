import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { Subject } from 'rxjs';
import { describe, expect, it } from 'vitest';
import { AuthorizationFacade } from '../../../../../../core/authorization/authorization.facade';
import { StoreContextService } from '../../../../../../core/services/merchants/store-context.service';
import {
  UOM_READ_PERMISSIONS,
  UomItem,
  UomListApi,
  UomPage,
} from './uom-list.api';
import {
  UomListPage,
  validateMerchantUomForm,
  validateMerchantUomReason,
} from './uom-list.page';

const ITEM: UomItem = {
  code: 'KET_BIA', displayName: 'Két bia', symbol: 'két',
  unitGroup: 'PACKAGING', status: 'ACTIVE', decimalPrecision: 0,
  allowFractional: false, standardBaseCode: null, standardFactor: null,
  version: 1, source: 'MERCHANT', description: null, fieldsLocked: false,
};

class FakeUomApi {
  readonly listRequests: Subject<UomPage<UomItem>>[] = [];
  readonly listQueries: unknown[] = [];
  readonly updateRequests: Subject<UomItem>[] = [];
  list(_workspace: unknown, query: unknown): Subject<UomPage<UomItem>> {
    const subject = new Subject<UomPage<UomItem>>();
    this.listRequests.push(subject);
    this.listQueries.push(query);
    return subject;
  }
  update(): Subject<UomItem> {
    const subject = new Subject<UomItem>();
    this.updateRequests.push(subject);
    return subject;
  }
  childMerchants(): Subject<UomPage<never>> {
    return new Subject<UomPage<never>>();
  }
}

function createPage(
  contextType: 'GROUP' | 'MERCHANT' | 'STORE',
  permissions: readonly string[] = ['UOM_READ', 'UOM_MANAGE'],
): { page: UomListPage; api: FakeUomApi } {
  const api = new FakeUomApi();
  TestBed.configureTestingModule({
    providers: [
      { provide: UomListApi, useValue: api },
      {
        provide: AuthorizationFacade,
        useValue: {
          ready: signal(true),
          canAny: (codes: readonly string[]) =>
            codes.some((code) => permissions.includes(code)),
        },
      },
      {
        provide: StoreContextService,
        useValue: {
          contextType: signal(contextType),
          workingContext: signal({
            groupId: 'group-1', merchantId: 'merchant-1', storeId: 'store-1',
          }),
          groupId: signal('group-1'),
          merchantId: signal('merchant-1'),
          currentStoreId: signal('store-1'),
        },
      },
    ],
  });
  const page = TestBed.runInInjectionContext(() => new UomListPage());
  TestBed.flushEffects();
  return { page, api };
}

describe('uom-list read permissions', () => {
  it('matches Backend GET /api/v1/units/manage @RequirePermission 1-1', () => {
    expect([...UOM_READ_PERMISSIONS]).toEqual([
      'UOM_READ', 'UOM_MANAGE',
      'PRODUCT_CATALOG', 'PRODUCT_MANAGEMENT', 'POS_OPERATION', 'PRICE_CATALOG',
    ]);
  });
});

describe('validateMerchantUomForm', () => {
  const base = {
    creating: true, code: 'KET_BIA', displayName: 'Két bia', symbol: 'két',
    unitGroup: 'PACKAGING', decimalPrecision: 0, allowFractional: false,
  };

  it('blocks SYS_ prefix and code longer than 32 on create, allows 25-32', () => {
    expect(validateMerchantUomForm({ ...base, code: 'SYS_KET' }))
      .toContain('SYS_');
    expect(validateMerchantUomForm({ ...base, code: 'sys_ket' }))
      .toContain('SYS_');
    expect(validateMerchantUomForm({ ...base, code: 'A'.repeat(25) })).toBe('');
    expect(validateMerchantUomForm({ ...base, code: 'A'.repeat(32) })).toBe('');
    expect(validateMerchantUomForm({ ...base, code: 'A'.repeat(33) }))
      .toContain('32');
    expect(validateMerchantUomForm(base)).toBe('');
    expect(validateMerchantUomForm({ ...base, creating: false, code: 'SYS_KET' }))
      .toBe('');
  });

  it('blocks precision without fractional and reason over 500', () => {
    expect(validateMerchantUomForm({ ...base, decimalPrecision: 2 }))
      .toContain('thập phân');
    expect(validateMerchantUomForm({
      ...base, decimalPrecision: 5, allowFractional: true,
    })).toContain('0 đến 4');
    expect(validateMerchantUomReason('x'.repeat(501))).not.toBe('');
    expect(validateMerchantUomReason('')).toBe('');
  });
});

describe('UomListPage contexts', () => {
  it('GROUP merchant tab without child does not call list', () => {
    const { page, api } = createPage('GROUP');
    expect(page.needsChildMerchant()).toBe(true);
    expect(page.canWrite()).toBe(false);
    page.openCreate();
    expect(page.editorOpen()).toBe(false);
    // load() vẫn phát nhưng bị skip, không gọi API list thật:
    // FakeUomApi chỉ ghi nhận khi api.list được gọi.
    expect(api.listRequests.length).toBe(0);
    page.selectTab('SYSTEM');
    expect(api.listRequests.length).toBe(1);
  });

  it('STORE is read-only and forces ACTIVE filter', () => {
    const { page, api } = createPage('STORE');
    expect(page.canWrite()).toBe(false);
    page.openCreate();
    page.openEdit(ITEM);
    page.openStatus(ITEM);
    expect(page.editorOpen()).toBe(false);
    expect(page.statusOpen()).toBe(false);
    expect(api.listQueries[0]).toMatchObject({ status: 'ACTIVE' });
  });

  it('MERCHANT suggests code from name, never overwrites manual code', () => {
    const { page, api } = createPage('MERCHANT');
    api.listRequests[0].next({ rows: [ITEM], total: 1 });
    page.openCreate();
    page.formDisplayName = 'Két bia';
    page.onFormNameBlur();
    expect(page.formCode).toBe('KET_BIA');
    page.formCode = 'MA_RIENG';
    page.onFormCodeInput();
    page.formDisplayName = 'Thùng giấy';
    page.onFormNameBlur();
    expect(page.formCode).toBe('MA_RIENG');
  });

  it('MERCHANT form blocks SYS_ code before calling API', () => {
    const { page, api } = createPage('MERCHANT');
    api.listRequests[0].next({ rows: [ITEM], total: 1 });
    page.openCreate();
    page.formCode = 'SYS_KET';
    page.formDisplayName = 'Két';
    page.formSymbol = 'két';
    page.save();
    expect(page.formError()).toContain('SYS_');
    expect(page.saving()).toBe(false);
  });

  it('onLazyLoad does not double-fire; keepNotice survives save reload', () => {
    const { page, api } = createPage('MERCHANT');
    api.listRequests[0].next({ rows: [ITEM], total: 1 });
    page.onLazyLoad({ first: 0, rows: 20 });
    expect(api.listRequests.length).toBe(1);
    page.openEdit(ITEM);
    page.formReason = 'Cập nhật mô tả';
    page.save();
    api.updateRequests[0].next({ ...ITEM, version: 2 });
    expect(page.notice()).toContain('Đã lưu');
    expect(api.listRequests.length).toBe(2);
    api.listRequests[1].next({ rows: [ITEM], total: 1 });
    expect(page.notice()).toContain('Đã lưu');
  });
});
