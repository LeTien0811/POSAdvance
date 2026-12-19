import { HttpErrorResponse, provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { Subject } from 'rxjs';
import { environment } from '../../core/environment';
import { SystemSessionService, SystemViewAction } from '../../core/system-session.service';
import {
  SystemCategoriesApi,
  SystemCategoryItem,
  SystemCategoryPage,
  dependencyBreakdown,
  systemCategoryAccess,
} from './system-categories.api';
import {
  SystemCategoriesPageComponent,
  validateCategoryForm,
  validateCategoryReason,
} from './system-categories.page';

const ITEM: SystemCategoryItem = {
  categoryId: 'cat-1', code: 'SYS_DO_UONG', activityCode: 'FNB',
  name: 'Đồ uống', description: null, status: 'ACTIVE',
  sortOrder: 1, initialCategory: true, version: 3,
};

describe('SystemCategoriesApi', () => {
  const base = environment.backendUrl + '/api/v1/categories/system';
  let api: SystemCategoriesApi;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    api = TestBed.inject(SystemCategoriesApi);
    http = TestBed.inject(HttpTestingController);
  });
  afterEach(() => http.verify());

  it('lists with keyword/status/page/size/sort and unwraps ApiResponse page', () => {
    let page: SystemCategoryPage | undefined;
    api.list(' đồ uống ', 'ACTIVE', 1, 20).subscribe(value => page = value);
    const req = http.expectOne(request => request.url === base);
    expect(req.request.method).toBe('GET');
    expect(req.request.params.get('keyword')).toBe('đồ uống');
    expect(req.request.params.get('status')).toBe('ACTIVE');
    expect(req.request.params.get('page')).toBe('1');
    expect(req.request.params.get('size')).toBe('20');
    expect(req.request.params.get('sort')).toBe('sortOrder,asc');
    req.flush({ success: true, message: 'OK', data: { content: [ITEM], totalElements: 21 } });
    expect(page?.rows).toEqual([ITEM]);
    expect(page?.total).toBe(21);
  });

  it('omits empty keyword/status so Backend returns every status', () => {
    api.list('', '', 0, 20).subscribe();
    const req = http.expectOne(request => request.url === base);
    expect(req.request.params.has('keyword')).toBeFalse();
    expect(req.request.params.has('status')).toBeFalse();
    req.flush({ data: { content: [], totalElements: 0 } });
  });

  it('creates without expectedVersion, updates/status send expectedVersion', () => {
    api.create({
      code: 'SYS_DO_UONG', activityCode: 'FNB', name: 'Đồ uống',
      description: '', sortOrder: 1,
    }).subscribe();
    const create = http.expectOne(base);
    expect(create.request.method).toBe('POST');
    expect(create.request.body).toEqual({
      code: 'SYS_DO_UONG', activityCode: 'FNB', name: 'Đồ uống',
      description: '', sortOrder: 1,
    });
    create.flush({ data: ITEM });

    api.update('cat-1', {
      code: 'SYS_DO_UONG', activityCode: '', name: 'Đồ uống lạnh',
      description: '', sortOrder: 2, expectedVersion: 3,
    }).subscribe();
    const update = http.expectOne(base + '/cat-1');
    expect(update.request.method).toBe('PUT');
    expect(update.request.body.expectedVersion).toBe(3);
    update.flush({ data: ITEM });

    api.changeStatus('cat-1', {
      status: 'INACTIVE', reason: 'Chuẩn hóa danh mục', expectedVersion: 3,
    }).subscribe();
    const status = http.expectOne(base + '/cat-1/status');
    expect(status.request.method).toBe('PATCH');
    expect(status.request.body).toEqual({
      status: 'INACTIVE', reason: 'Chuẩn hóa danh mục', expectedVersion: 3,
    });
    status.flush({ data: { ...ITEM, status: 'INACTIVE', version: 4 } });
  });

  it('reads detail by encoded id for a fresh expectedVersion', () => {
    let item: SystemCategoryItem | undefined;
    api.detail('cat 1').subscribe(value => item = value);
    const req = http.expectOne(base + '/cat%201');
    expect(req.request.method).toBe('GET');
    req.flush({ data: ITEM });
    expect(item).toEqual(ITEM);
  });
});

describe('systemCategoryAccess', () => {
  const views = (actions: readonly string[]): readonly SystemViewAction[] =>
    [{ id: 'SYSTEM_CATALOG', actions }];

  it('READ alone is read-only, MANAGE (incl. legacy MANAGEMENT) can write', () => {
    expect(systemCategoryAccess(views(['READ']))).toEqual({ canRead: true, canManage: false });
    expect(systemCategoryAccess(views(['MANAGE']))).toEqual({ canRead: true, canManage: true });
    expect(systemCategoryAccess(views(['READ', 'MANAGE']))).toEqual({ canRead: true, canManage: true });
  });

  it('no SYSTEM_CATALOG view means no access: menu hidden, guard blocks', () => {
    expect(systemCategoryAccess([])).toEqual({ canRead: false, canManage: false });
    expect(systemCategoryAccess([{ id: 'SYSTEM_ROLES', actions: ['MANAGE'] }]))
      .toEqual({ canRead: false, canManage: false });
  });
});

describe('category form validation', () => {
  it('requires SYS_ prefix on create but not when editing immutable code', () => {
    const base = { name: 'Đồ uống', activityCode: '', sortOrder: 0 };
    expect(validateCategoryForm({ ...base, creating: true, code: 'DO_UONG' }))
      .toContain('SYS_');
    expect(validateCategoryForm({ ...base, creating: true, code: 'SYS_' }))
      .toContain('SYS_');
    expect(validateCategoryForm({ ...base, creating: true, code: 'sys_do_uong' })).toBe('');
    expect(validateCategoryForm({ ...base, creating: false, code: 'LEGACY_CODE' })).toBe('');
    expect(validateCategoryForm({ ...base, creating: true, code: 'SYS_X', name: ' ' }))
      .toContain('tên');
  });

  it('requires reason 1..500 after trim', () => {
    expect(validateCategoryReason('   ')).not.toBe('');
    expect(validateCategoryReason('x'.repeat(501))).not.toBe('');
    expect(validateCategoryReason('  Chuẩn hóa danh mục  ')).toBe('');
  });

  it('extracts only the aggregate breakdown from a 409 details payload', () => {
    const error = new HttpErrorResponse({
      status: 409,
      error: {
        code: 'CATEGORY_HAS_ACTIVE_DEPENDENCIES',
        details: { activeProductCount: 2, publishedTemplateCount: 1, totalCount: 3 },
      },
    });
    expect(dependencyBreakdown(error))
      .toEqual({ activeProductCount: 2, publishedTemplateCount: 1, totalCount: 3 });
    expect(dependencyBreakdown(new HttpErrorResponse({ status: 409, error: {} }))).toBeNull();
  });
});

/** API giả điều khiển bằng Subject để kiểm chứng guard FE mục 5.3. */
class FakeCategoriesApi {
  readonly listRequests: Subject<SystemCategoryPage>[] = [];
  readonly detailRequests: Subject<SystemCategoryItem>[] = [];
  readonly statusRequests: Subject<SystemCategoryItem>[] = [];
  readonly updateRequests: Subject<SystemCategoryItem>[] = [];
  list(): Subject<SystemCategoryPage> {
    const subject = new Subject<SystemCategoryPage>();
    this.listRequests.push(subject);
    return subject;
  }
  detail(): Subject<SystemCategoryItem> {
    const subject = new Subject<SystemCategoryItem>();
    this.detailRequests.push(subject);
    return subject;
  }
  update(): Subject<SystemCategoryItem> {
    const subject = new Subject<SystemCategoryItem>();
    this.updateRequests.push(subject);
    return subject;
  }
  changeStatus(): Subject<SystemCategoryItem> {
    const subject = new Subject<SystemCategoryItem>();
    this.statusRequests.push(subject);
    return subject;
  }
}

describe('SystemCategoriesPageComponent guards (5.3)', () => {
  let api: FakeCategoriesApi;

  function createPage(actions: readonly string[] = ['READ', 'MANAGE']): SystemCategoriesPageComponent {
    api = new FakeCategoriesApi();
    TestBed.configureTestingModule({
      providers: [
        { provide: SystemCategoriesApi, useValue: api },
        {
          provide: SystemSessionService,
          useValue: { views: signal<readonly SystemViewAction[]>([{ id: 'SYSTEM_CATALOG', actions }]) },
        },
      ],
    });
    return TestBed.runInInjectionContext(() => new SystemCategoriesPageComponent());
  }

  it('does not load or allow writes without SYSTEM_CATALOG view', () => {
    const page = createPage([]);
    expect(page.canRead()).toBeFalse();
    expect(api.listRequests.length).toBe(0);
    page.openCreate();
    expect(page.editorOpen()).toBeFalse();
  });

  it('read-only actor loads the list but cannot open write modals', () => {
    const page = createPage(['READ']);
    expect(api.listRequests.length).toBe(1);
    api.listRequests[0].next({ rows: [ITEM], total: 1 });
    expect(page.rows()).toEqual([ITEM]);
    page.openCreate();
    page.openEdit(ITEM);
    page.openStatus(ITEM);
    expect(page.editorOpen()).toBeFalse();
    expect(page.statusOpen()).toBeFalse();
    expect(api.detailRequests.length).toBe(0);
  });

  it('onLazyLoad ignores duplicate first event and size <= 0, syncs page', () => {
    const page = createPage();
    api.listRequests[0].next({ rows: [ITEM], total: 40 });
    page.onLazyLoad({ first: 0, rows: 20 });
    page.onLazyLoad({ first: 20, rows: 0 });
    expect(api.listRequests.length).toBe(1);
    page.onLazyLoad({ first: 20, rows: 20 });
    expect(page.page()).toBe(1);
    expect(api.listRequests.length).toBe(2);
  });

  it('filter change closes modal, cancels stale list and resets page', () => {
    const page = createPage();
    api.listRequests[0].next({ rows: [ITEM], total: 40 });
    page.onLazyLoad({ first: 20, rows: 20 });
    page.openCreate();
    expect(page.editorOpen()).toBeTrue();
    page.selectStatus('ACTIVE');
    expect(page.editorOpen()).toBeFalse();
    expect(page.page()).toBe(0);
    expect(page.saving()).toBeFalse();
    // Response của request trang 2 về muộn bị switchMap hủy, không ghi đè.
    api.listRequests[1].next({ rows: [], total: 0 });
    expect(page.rows()).toEqual([ITEM]);
    api.listRequests[2].next({ rows: [], total: 0 });
    expect(page.rows()).toEqual([]);
  });

  it('keeps success notice after save reload (keepNotice)', () => {
    const page = createPage();
    api.listRequests[0].next({ rows: [ITEM], total: 1 });
    page.openEdit(ITEM);
    api.detailRequests[0].next(ITEM);
    expect(page.editorOpen()).toBeTrue();
    expect(page.formCode).toBe('SYS_DO_UONG');
    page.formName = 'Đồ uống lạnh';
    page.save();
    expect(page.saving()).toBeTrue();
    api.updateRequests[0].next({ ...ITEM, name: 'Đồ uống lạnh', version: 4 });
    expect(page.editorOpen()).toBeFalse();
    expect(page.notice()).toContain('Đã lưu');
    api.listRequests[1].next({ rows: [{ ...ITEM, name: 'Đồ uống lạnh' }], total: 1 });
    expect(page.notice()).toContain('Đã lưu');
  });

  it('409 dependency block keeps modal, reason and shows breakdown', () => {
    const page = createPage();
    api.listRequests[0].next({ rows: [ITEM], total: 1 });
    page.openStatus(ITEM);
    api.detailRequests[0].next(ITEM);
    expect(page.statusOpen()).toBeTrue();
    page.confirmStatus();
    expect(page.statusError()).toContain('lý do');
    expect(api.statusRequests.length).toBe(0);
    page.reason.set('Chuẩn hóa danh mục');
    page.confirmStatus();
    api.statusRequests[0].error(new HttpErrorResponse({
      status: 409,
      error: {
        code: 'CATEGORY_HAS_ACTIVE_DEPENDENCIES',
        details: { activeProductCount: 2, publishedTemplateCount: 1, totalCount: 3 },
      },
    }));
    expect(page.statusOpen()).toBeTrue();
    expect(page.reason()).toBe('Chuẩn hóa danh mục');
    expect(page.saving()).toBeFalse();
    expect(page.breakdown())
      .toEqual({ activeProductCount: 2, publishedTemplateCount: 1, totalCount: 3 });
  });
});
