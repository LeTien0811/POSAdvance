import { HttpErrorResponse, provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { Subject } from 'rxjs';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import { environment } from '../../core/environment';
import { SystemSessionService, SystemViewAction } from '../../core/system-session.service';
import {
  SystemUnitItem,
  SystemUnitPage,
  SystemUnitsApi,
  describeSystemUnitError,
  systemUnitAccess,
  unitDependencyBreakdown,
} from './system-units.api';
import {
  SystemUnitsPageComponent,
  validateSystemUnitForm,
  validateSystemUnitReason,
} from './system-units.page';

const ITEM: SystemUnitItem = {
  code: 'SYS_KET', displayName: 'Két', symbol: 'két', unitGroup: 'PACKAGING',
  status: 'ACTIVE', decimalPrecision: 0, allowFractional: false,
  standardBaseCode: null, standardFactor: null, version: 2,
  source: 'SYSTEM', description: null, fieldsLocked: true,
};

describe('SystemUnitsApi', () => {
  const base = environment.backendUrl + '/api/v1/system/units';
  let api: SystemUnitsApi;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    api = TestBed.inject(SystemUnitsApi);
    http = TestBed.inject(HttpTestingController);
  });
  afterEach(() => http.verify());

  it('lists with keyword/group/status/page/size and unwraps page', () => {
    let page: SystemUnitPage | undefined;
    api.list(' két ', 'PACKAGING', 'ACTIVE', 1, 20).subscribe(value => page = value);
    const req = http.expectOne(request => request.url === base);
    expect(req.request.params.get('keyword')).toBe('két');
    expect(req.request.params.get('unitGroup')).toBe('PACKAGING');
    expect(req.request.params.get('status')).toBe('ACTIVE');
    req.flush({ data: { content: [ITEM], totalElements: 21 } });
    expect(page?.rows).toEqual([ITEM]);
    expect(page?.total).toBe(21);
  });

  it('creates/updates/status send reason and expectedVersion', () => {
    api.create({
      code: 'SYS_KET', displayName: 'Két', symbol: 'két', unitGroup: 'PACKAGING',
      decimalPrecision: 0, allowFractional: false, standardBaseCode: null,
      standardFactor: null, description: '', reason: 'Bổ sung đơn vị',
    }).subscribe();
    const create = http.expectOne(base);
    expect(create.request.method).toBe('POST');
    expect(create.request.body.reason).toBe('Bổ sung đơn vị');
    create.flush({ data: ITEM });

    api.changeStatus('SYS_KET', {
      status: 'INACTIVE', reason: 'Ngưng dùng', expectedVersion: 2,
    }).subscribe();
    const status = http.expectOne(base + '/SYS_KET/status');
    expect(status.request.method).toBe('PATCH');
    expect(status.request.body.expectedVersion).toBe(2);
    status.flush({ data: { ...ITEM, status: 'INACTIVE', version: 3 } });
  });
});

describe('systemUnitAccess and validation', () => {
  const views = (actions: readonly string[]): readonly SystemViewAction[] =>
    [{ id: 'SYSTEM_UOM', actions }];

  it('READ read-only, MANAGE (incl. legacy) can write, no view no access', () => {
    expect(systemUnitAccess(views(['READ']))).toEqual({ canRead: true, canManage: false });
    expect(systemUnitAccess(views(['MANAGE']))).toEqual({ canRead: true, canManage: true });
    expect(systemUnitAccess([])).toEqual({ canRead: false, canManage: false });
  });

  it('requires SYS_ prefix max 32 on create and precision rule', () => {
    const base = {
      displayName: 'Két', symbol: 'két', allowFractional: false,
      decimalPrecision: 0, reason: 'Lý do',
    };
    expect(validateSystemUnitForm({ ...base, creating: true, code: 'KET' }))
      .toContain('SYS_');
    expect(validateSystemUnitForm({ ...base, creating: true, code: 'SYS_' + 'A'.repeat(21) }))
      .toBe('');
    expect(validateSystemUnitForm({ ...base, creating: true, code: 'SYS_' + 'A'.repeat(28) }))
      .toBe('');
    expect(validateSystemUnitForm({ ...base, creating: true, code: 'SYS_' + 'A'.repeat(29) }))
      .toContain('32');
    expect(validateSystemUnitForm({
      ...base, creating: true, code: 'SYS_KET', decimalPrecision: 2,
    })).toContain('thập phân');
    expect(validateSystemUnitForm({ ...base, creating: false, code: 'KG' })).toBe('');
    expect(validateSystemUnitReason('   ')).not.toBe('');
  });

  it('chặn lệch dimension CM/AREA với đơn vị chuẩn METER ngay trên form', () => {
    const base = {
      creating: false, code: 'CM', displayName: 'Centimét', symbol: 'cm',
      allowFractional: false, decimalPrecision: 0, reason: 'TESST',
    };
    const mismatch = validateSystemUnitForm({
      ...base, unitGroup: 'AREA', standardBaseCode: 'METER',
      standardFactor: 0.01, standardBaseGroup: 'LENGTH',
    });
    expect(mismatch).toContain('Diện tích');
    expect(mismatch).toContain('METER');
    expect(mismatch).toContain('Chiều dài');
    expect(validateSystemUnitForm({
      ...base, unitGroup: 'LENGTH', standardBaseCode: 'METER',
      standardFactor: 0.01, standardBaseGroup: 'LENGTH',
    })).toBe('');
    expect(validateSystemUnitForm({
      ...base, unitGroup: 'AREA', standardBaseCode: 'METER',
      standardFactor: null, standardBaseGroup: 'LENGTH',
    })).toContain('hệ số quy đổi');
    expect(validateSystemUnitForm({
      ...base, unitGroup: 'AREA', standardBaseCode: '',
      standardFactor: 0.01, standardBaseGroup: null,
    })).toContain('mã đơn vị chuẩn');
  });

  it('diễn giải INCOMPATIBLE_UNIT_DIMENSION ở message thành tiếng Việt rõ', () => {
    const message = describeSystemUnitError(new HttpErrorResponse({
      status: 400,
      error: { message: 'INCOMPATIBLE_UNIT_DIMENSION', status: 'BAD_REQ_001' },
    }));
    expect(message).toContain('Chiều dài');
    expect(message).toContain('METER');
    expect(message).toContain('Diện tích');
  });

  it('extracts dependency breakdown from 409 details', () => {
    const error = new HttpErrorResponse({
      status: 409,
      error: {
        code: 'UNIT_HAS_DEPENDENCIES',
        details: {
          productBaseCount: 2, conversionCount: 1, orderItemCount: 3, totalCount: 6,
        },
      },
    });
    expect(unitDependencyBreakdown(error)?.totalCount).toBe(6);
    expect(unitDependencyBreakdown(new HttpErrorResponse({ status: 409, error: {} })))
      .toBeNull();
  });
});

class FakeUnitsApi {
  readonly listRequests: Subject<SystemUnitPage>[] = [];
  readonly updateRequests: Subject<SystemUnitItem>[] = [];
  list(): Subject<SystemUnitPage> {
    const subject = new Subject<SystemUnitPage>();
    this.listRequests.push(subject);
    return subject;
  }
  update(): Subject<SystemUnitItem> {
    const subject = new Subject<SystemUnitItem>();
    this.updateRequests.push(subject);
    return subject;
  }
}

describe('SystemUnitsPageComponent guards', () => {
  let api: FakeUnitsApi;

  function createPage(actions: readonly string[] = ['READ', 'MANAGE']): SystemUnitsPageComponent {
    api = new FakeUnitsApi();
    // Một test tạo hai page với quyền khác nhau: reset module đã instantiate
    // trước khi cấu hình lại, tránh lỗi configureTestingModule lần hai.
    TestBed.resetTestingModule();
    TestBed.configureTestingModule({
      providers: [
        { provide: SystemUnitsApi, useValue: api },
        {
          provide: SystemSessionService,
          useValue: { views: signal<readonly SystemViewAction[]>([{ id: 'SYSTEM_UOM', actions }]) },
        },
      ],
    });
    return TestBed.runInInjectionContext(() => new SystemUnitsPageComponent());
  }

  it('does not load without SYSTEM_UOM view; read-only cannot write', () => {
    const denied = createPage([]);
    expect(api.listRequests.length).toBe(0);
    denied.openCreate();
    expect(denied.editorOpen()).toBe(false);

    const readOnly = createPage(['READ']);
    expect(api.listRequests.length).toBe(1);
    readOnly.openCreate();
    readOnly.openEdit(ITEM);
    expect(readOnly.editorOpen()).toBe(false);
  });

  it('suggests SYS_ code from name, never overwrites manual code', () => {
    const page = createPage();
    api.listRequests[0].next({ rows: [ITEM], total: 1 });
    page.openCreate();
    page.formDisplayName = 'Két bia';
    page.onFormNameBlur();
    expect(page.formCode).toBe('SYS_KET_BIA');
    page.formCode = 'SYS_MA_RIENG';
    page.onFormCodeInput();
    page.formDisplayName = 'Thùng giấy';
    page.onFormNameBlur();
    expect(page.formCode).toBe('SYS_MA_RIENG');
  });

  it('khóa nhóm đo lường khi còn đơn vị chuẩn, xóa chuẩn thì mở khóa', () => {
    const page = createPage();
    const cm: SystemUnitItem = {
      ...ITEM, code: 'CM', displayName: 'Centimét', symbol: 'cm',
      unitGroup: 'LENGTH', standardBaseCode: 'METER', standardFactor: 0.01,
      fieldsLocked: false, version: 0,
    };
    api.listRequests[0].next({ rows: [cm], total: 1 });
    page.openEdit(cm);
    expect(page.groupLocked()).toBe(true);
    page.onStandardBaseCodeChange('');
    expect(page.formStandardFactor).toBeNull();
    expect(page.groupLocked()).toBe(false);
  });

  it('onLazyLoad does not double-fire and keepNotice survives save reload', () => {
    const page = createPage();
    api.listRequests[0].next({ rows: [ITEM], total: 1 });
    page.onLazyLoad({ first: 0, rows: 20 });
    expect(api.listRequests.length).toBe(1);
    page.openEdit(ITEM);
    expect(page.fieldsLocked()).toBe(true);
    page.formReason = 'Cập nhật mô tả';
    page.save();
    api.updateRequests[0].next({ ...ITEM, version: 3 });
    expect(page.notice()).toContain('Đã lưu');
    expect(api.listRequests.length).toBe(2);
    api.listRequests[1].next({ rows: [ITEM], total: 1 });
    expect(page.notice()).toContain('Đã lưu');
  });
});
