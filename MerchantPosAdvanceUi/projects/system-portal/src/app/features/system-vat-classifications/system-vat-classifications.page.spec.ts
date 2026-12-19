import { HttpErrorResponse, provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { Subject } from 'rxjs';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import { environment } from '../../core/environment';
import { SystemSessionService, SystemViewAction } from '../../core/system-session.service';
import {
  SystemVatClassificationsApi,
  SystemVatItem,
  SystemVatPage,
  VAT_IMMUTABLE_NOTE,
  systemVatAccess,
  vatDependencyCount,
} from './system-vat-classifications.api';
import {
  SystemVatClassificationsPageComponent,
  validateSystemVatForm,
} from './system-vat-classifications.page';

const ITEM: SystemVatItem = {
  code: 'VAT_8', legacyEnumCode: 'RATE_8', name: 'Thuế GTGT 8%',
  description: null, taxTreatment: 'TAXABLE', ratePercent: 8, rateFraction: 0.08,
  einvoiceTaxCode: null, effectiveFrom: '2026-01-01', effectiveTo: null,
  status: 'ACTIVE', version: 1, hasDependencies: true, effectiveFromEditable: false,
};

describe('SystemVatClassificationsApi', () => {
  const base = environment.backendUrl + '/api/v1/system/vat-classifications';
  let api: SystemVatClassificationsApi;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    api = TestBed.inject(SystemVatClassificationsApi);
    http = TestBed.inject(HttpTestingController);
  });
  afterEach(() => http.verify());

  it('lists with filters and unwraps page incl. dependency flags', () => {
    let page: SystemVatPage | undefined;
    api.list(' thuế ', 'ACTIVE', 'TAXABLE', 0, 20).subscribe(value => page = value);
    const req = http.expectOne(request => request.url === base);
    expect(req.request.params.get('keyword')).toBe('thuế');
    expect(req.request.params.get('taxTreatment')).toBe('TAXABLE');
    req.flush({ data: { content: [ITEM], totalElements: 1 } });
    expect(page?.rows[0].effectiveFromEditable).toBe(false);
    expect(page?.rows[0].hasDependencies).toBe(true);
  });

  it('update sends metadata only, never immutable fields', () => {
    api.update('VAT_8', {
      name: 'Thuế GTGT 8%', description: '', einvoiceTaxCode: '',
      effectiveFrom: '2026-01-01', effectiveTo: '2026-12-31',
      clearEffectiveFrom: false, clearEffectiveTo: false,
      reason: 'Gia hạn hiệu lực', expectedVersion: 1,
    }).subscribe();
    const req = http.expectOne(base + '/VAT_8');
    expect(req.request.method).toBe('PUT');
    expect(req.request.body.code).toBeUndefined();
    expect(req.request.body.taxTreatment).toBeUndefined();
    expect(req.request.body.ratePercent).toBeUndefined();
    req.flush({ data: ITEM });
  });
});

describe('systemVatAccess and validation', () => {
  const views = (actions: readonly string[]): readonly SystemViewAction[] =>
    [{ id: 'SYSTEM_VAT', actions }];

  it('READ read-only, MANAGE can write, no view no access', () => {
    expect(systemVatAccess(views(['READ']))).toEqual({ canRead: true, canManage: false });
    expect(systemVatAccess(views(['MANAGE']))).toEqual({ canRead: true, canManage: true });
    expect(systemVatAccess([])).toEqual({ canRead: false, canManage: false });
  });

  it('immutable note matches Owner wording', () => {
    expect(VAT_IMMUTABLE_NOTE).toBe(
      'Mã, loại thuế và thuế suất bất biến sau khi tạo; nếu chính sách đổi thuế suất hãy tạo mã mới');
  });

  it('validates rate by treatment and effective window', () => {
    const base = {
      creating: true, code: 'VAT_X', name: 'Thuế X',
      effectiveFrom: '', effectiveTo: '', reason: 'Lý do',
    };
    expect(validateSystemVatForm({
      ...base, taxTreatment: 'EXEMPT', ratePercent: 5,
    })).toContain('không có thuế suất');
    expect(validateSystemVatForm({
      ...base, taxTreatment: 'TAXABLE', ratePercent: null,
    })).toContain('thuế suất');
    expect(validateSystemVatForm({
      ...base, taxTreatment: 'TAXABLE', ratePercent: 8,
      effectiveFrom: '2026-12-31', effectiveTo: '2026-01-01',
    })).toContain('hiệu lực');
    expect(validateSystemVatForm({
      ...base, taxTreatment: 'TAXABLE', ratePercent: 8,
    })).toBe('');
  });

  it('extracts dependency count from 409 details', () => {
    const error = new HttpErrorResponse({
      status: 409,
      error: { code: 'VAT_HAS_DEPENDENCIES', details: { dependencyCount: 4 } },
    });
    expect(vatDependencyCount(error)).toBe(4);
    expect(vatDependencyCount(new HttpErrorResponse({ status: 409, error: {} })))
      .toBeNull();
  });
});

class FakeVatApi {
  readonly listRequests: Subject<SystemVatPage>[] = [];
  readonly updateRequests: Subject<SystemVatItem>[] = [];
  list(): Subject<SystemVatPage> {
    const subject = new Subject<SystemVatPage>();
    this.listRequests.push(subject);
    return subject;
  }
  update(): Subject<SystemVatItem> {
    const subject = new Subject<SystemVatItem>();
    this.updateRequests.push(subject);
    return subject;
  }
}

describe('SystemVatClassificationsPageComponent guards', () => {
  let api: FakeVatApi;

  function createPage(actions: readonly string[] = ['READ', 'MANAGE']): SystemVatClassificationsPageComponent {
    api = new FakeVatApi();
    // Một test tạo hai page với quyền khác nhau: reset module đã instantiate
    // trước khi cấu hình lại, tránh lỗi configureTestingModule lần hai.
    TestBed.resetTestingModule();
    TestBed.configureTestingModule({
      providers: [
        { provide: SystemVatClassificationsApi, useValue: api },
        {
          provide: SystemSessionService,
          useValue: { views: signal<readonly SystemViewAction[]>([{ id: 'SYSTEM_VAT', actions }]) },
        },
      ],
    });
    return TestBed.runInInjectionContext(
      () => new SystemVatClassificationsPageComponent());
  }

  it('does not load without SYSTEM_VAT view; read-only cannot write', () => {
    const denied = createPage([]);
    expect(api.listRequests.length).toBe(0);
    const readOnly = createPage(['READ']);
    expect(api.listRequests.length).toBe(1);
    readOnly.openCreate();
    readOnly.openEdit(ITEM);
    expect(readOnly.editorOpen()).toBe(false);
  });

  it('effectiveFrom locked by Backend flag; onLazyLoad no double-fire', () => {
    const page = createPage();
    api.listRequests[0].next({ rows: [ITEM], total: 1 });
    page.onLazyLoad({ first: 0, rows: 20 });
    expect(api.listRequests.length).toBe(1);
    page.openEdit(ITEM);
    expect(page.effectiveFromLocked()).toBe(true);
    expect(page.immutableNote).toContain('bất biến');
  });

  it('keepNotice survives save reload', () => {
    const page = createPage();
    api.listRequests[0].next({ rows: [ITEM], total: 1 });
    page.openEdit(ITEM);
    page.formReason = 'Cập nhật mô tả';
    page.save();
    api.updateRequests[0].next({ ...ITEM, version: 2 });
    expect(page.notice()).toContain('Đã lưu');
    api.listRequests[1].next({ rows: [ITEM], total: 1 });
    expect(page.notice()).toContain('Đã lưu');
  });
});
