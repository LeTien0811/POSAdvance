import { TestBed } from '@angular/core/testing';
import { signal } from '@angular/core';
import { Subject, of, throwError } from 'rxjs';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { AuthorizationFacade } from '../../../../../../core/authorization/authorization.facade';
import { TaxProfileService } from '../../../../../../core/services/merchants/tax-profile.service';
import { TaxConfiguration } from '../../../../../../shared/interfaces/tax-profile.interface';
import { TaxProfilesPage } from './tax-profiles.page';

const SAVED: TaxConfiguration = {
  calculationMethod: 'CREDIT_METHOD',
  filingPeriod: 'QUARTERLY',
  effectiveFrom: '2026-12-20T00:00:00Z',
  posSellingEnabled: true,
  taxpayerType: 'ENTERPRISE',
  vatRegistered: true,
};

describe('Cấu hình thuế Chuỗi Kinh Doanh (TAX-UNLOCK-1)', () => {
  let api: Record<string, ReturnType<typeof vi.fn>>;
  const canView = signal(true);
  const canManage = signal(true);
  const contextType = signal('MERCHANT');
  const merchantId = signal<string|null>('merchant-1');

  beforeEach(() => {
    canView.set(true);
    canManage.set(true);
    contextType.set('MERCHANT');
    merchantId.set('merchant-1');
    api = {
      current: vi
        .fn()
        .mockReturnValue(of({ configured: false, configuration: null })),
      history: vi.fn().mockReturnValue(of({ content: [], totalElements: 0 })),
      saveConfiguration: vi.fn().mockReturnValue(of(SAVED)),
    };
    TestBed.configureTestingModule({
      imports: [TaxProfilesPage],
      providers: [
        { provide: TaxProfileService, useValue: api },
        {
          provide: AuthorizationFacade,
          useValue: {
            ready: signal(true),
            can: (code: string) =>
              code === 'TAX_PROFILE_VIEW' ? canView() : canManage(),
            context: {
              merchantId,
              contextType,
              currentStoreId: signal('store-1'),
            },
          },
        },
      ],
    });
  });

  function create() {
    const fixture = TestBed.createComponent(TaxProfilesPage);
    fixture.detectChanges();
    return fixture;
  }

  function fillCore(page: TaxProfilesPage) {
    page.form.calculationMethod = 'CREDIT_METHOD';
    page.form.filingPeriod = 'QUARTERLY';
    page.onFormEdit();
  }

  it('chưa cấu hình: phương pháp + kỳ kê khai đầu form, không ngôn ngữ duyệt/nháp, không thuế 0', () => {
    const fixture = create();
    const text = fixture.nativeElement.textContent as string;
    expect(text).toContain('Chưa cấu hình thuế');
    expect(text).toContain('Không dùng thuế 0');
    expect(text).not.toContain('Live Tax Checkout OFF');
    expect(text).not.toContain('draft');
    expect(text).not.toContain('phê duyệt cấu hình');
    expect(fixture.nativeElement.querySelector('option[value=NO_TAX]')).toBeNull();
    const questions = [...fixture.nativeElement.querySelectorAll('legend')].map((node) =>
      (node as HTMLElement).textContent.trim(),
    );
    expect(questions).toEqual(['1. Phương pháp tính thuế GTGT', '2. Kỳ kê khai']);
    expect(fixture.nativeElement.querySelectorAll('input[type="radio"]:checked')).toHaveLength(0);
    expect(text).toContain('Lịch sử cấu hình');
    expect(fixture.nativeElement.querySelector('[data-tax-field="legalName"]')).toBeNull();
  });

  it('không có quyền xem thì không query dữ liệu thuế', () => {
    canView.set(false);
    const fixture = create();
    expect(api['current']).not.toHaveBeenCalled();
    expect(api['history']).not.toHaveBeenCalled();
    expect(fixture.nativeElement.textContent).toContain('chưa có quyền xem');
  });

  it('chỉ có quyền xem thì không thấy form lưu', () => {
    canManage.set(false);
    const fixture = create();
    expect(fixture.nativeElement.querySelector('form')).toBeNull();
    expect(fixture.nativeElement.textContent).toContain('chỉ có quyền xem');
  });

  it('chọn trực tiếp giải thích bán theo điều kiện từ máy chủ', () => {
    const fixture = create();
    const page = fixture.componentInstance;
    page.form.calculationMethod = 'DIRECT_METHOD';
    page.onFormEdit();
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain(
      'Chỉ áp dụng bán POS cho cơ sở doanh thu khi hồ sơ có hiệu lực',
    );
  });

  it('hộ kinh doanh bị ép trực tiếp + cơ sở doanh thu', () => {
    const page = create().componentInstance;
    page.form.taxpayerType = 'HOUSEHOLD_BUSINESS';
    page.classification();
    expect(page.form.calculationMethod).toBe('DIRECT_METHOD');
    expect(page.form.directTaxBasis).toBe('TURNOVER');
  });

  it('áp dụng ngay gửi effectiveFrom null, không effectiveTo, bỏ trường tên pháp lý trống', () => {
    const page = create().componentInstance;
    fillCore(page);
    page.save();
    expect(api['saveConfiguration']).toHaveBeenCalledTimes(1);
    const [body, key] = api['saveConfiguration'].mock.calls[0];
    expect(body.calculationMethod).toBe('CREDIT_METHOD');
    expect(body.filingPeriod).toBe('QUARTERLY');
    expect(body).toEqual({
      calculationMethod: 'CREDIT_METHOD', filingPeriod: 'QUARTERLY',
      effectiveFrom: null, vatRegistered: true,
    });
    expect(body).not.toHaveProperty('effectiveTo');
    expect(body).not.toHaveProperty('taxCode');
    expect(body).not.toHaveProperty('taxpayerId');
    expect(body).not.toHaveProperty('legalName');
    expect(body).not.toHaveProperty('directTaxBasis');
    expect(typeof key).toBe('string');
    expect(page.notice()).toContain('Đã lưu cấu hình thuế');
  });

  it('áp dụng tương lai gửi effectiveFrom ISO; thời điểm quá khứ bị chặn tại form', () => {
    const page = create().componentInstance;
    fillCore(page);
    page.openDetails();
    page.form.taxpayerType = 'ENTERPRISE';
    page.form.vatRegistered = true;
    page.applyMode = 'FUTURE';
    page.futureAt = '2999-01-01T09:00';
    page.onFormEdit();
    page.save();
    const body = api['saveConfiguration'].mock.calls[0][0];
    expect(body.effectiveFrom).toBe(new Date('2999-01-01T09:00').toISOString());

    fillCore(page);
    page.form.taxpayerType = 'ENTERPRISE';
    page.form.vatRegistered = true;
    page.applyMode = 'FUTURE';
    page.futureAt = '2000-01-01T09:00';
    page.onFormEdit();
    page.save();
    expect(api['saveConfiguration']).toHaveBeenCalledTimes(1);
    expect(page.error()).toContain('phải ở tương lai');
  });

  it('exhaustMap bỏ qua bấm Lưu đúp khi request đang bay', () => {
    const pending = new Subject<TaxConfiguration>();
    api['saveConfiguration'].mockReturnValue(pending);
    const page = create().componentInstance;
    fillCore(page);
    page.save();
    page.save();
    page.save();
    expect(api['saveConfiguration']).toHaveBeenCalledTimes(1);
    expect(page.busy()).toBe(true);
    pending.next(SAVED);
    pending.complete();
    expect(page.busy()).toBe(false);
  });

  it('lỗi mạng/5xx giữ Idempotency-Key khi lưu lại nguyên trạng', () => {
    api['saveConfiguration']
      .mockReturnValueOnce(throwError(() => ({ status: 0, error: null })))
      .mockReturnValueOnce(of(SAVED));
    const page = create().componentInstance;
    fillCore(page);
    page.save();
    expect(page.error()).toContain('Chưa chắc chắn');
    page.save();
    const firstKey = api['saveConfiguration'].mock.calls[0][1];
    const secondKey = api['saveConfiguration'].mock.calls[1][1];
    expect(secondKey).toBe(firstKey);
  });

  it('lỗi 4xx reset key và hiện câu tiếng Việt theo mã', () => {
    api['saveConfiguration']
      .mockReturnValueOnce(
        throwError(() => ({
          status: 422,
          error: { status: 'TAX_CONFIGURATION_IDENTITY_REQUIRED' },
        })),
      )
      .mockReturnValueOnce(of(SAVED));
    const page = create().componentInstance;
    fillCore(page);
    page.save();
    expect(page.advanced()).toBe(true);
    expect(page.error()).toContain('Thiếu tên pháp lý');
    expect(page.error()).not.toContain('mã số thuế');
    expect(page.error()).not.toContain('TAX_CONFIGURATION_IDENTITY_REQUIRED');
    page.form.taxpayerType = 'ENTERPRISE';
    page.form.vatRegistered = true;
    page.form.legalName = 'Công ty ABC';
    page.onFormEdit();
    page.save();
    expect(api['saveConfiguration'].mock.calls[1][1]).not.toBe(
      api['saveConfiguration'].mock.calls[0][1],
    );
  });

  it('không tạo phiên bản mới nếu hai câu trả lời không thay đổi', () => {
    api['current'].mockReturnValue(of({ configured: true, configuration: SAVED }));
    const page = create().componentInstance;
    page.save();
    expect(api['saveConfiguration']).not.toHaveBeenCalled();
    expect(page.notice()).toContain('không có thay đổi');
  });

  it('đổi kỳ theo cấu hình trực tiếp hiện có chỉ gửi hai lựa chọn và thời điểm', () => {
    api['current'].mockReturnValue(of({ configured: true, configuration: {
      ...SAVED, calculationMethod: 'DIRECT_METHOD', directTaxBasis: 'TURNOVER',
    } }));
    const page = create().componentInstance;
    page.form.filingPeriod = 'MONTHLY';
    page.onFormEdit();
    page.save();
    expect(api['saveConfiguration'].mock.calls[0][0]).toEqual({
      calculationMethod: 'DIRECT_METHOD', filingPeriod: 'MONTHLY', effectiveFrom: null,
    });
  });

  it('chỉ hiện sẵn sàng Direct khi máy chủ xác nhận TURNOVER, giữ VALUE_ADDED bị chặn', () => {
    api['current'].mockReturnValue(of({ configured: true, configuration: {
      ...SAVED, calculationMethod: 'DIRECT_METHOD', directTaxBasis: 'TURNOVER', posSellingEnabled: true,
    } }));
    const fixture = create();
    const page = fixture.componentInstance;
    expect(fixture.nativeElement.textContent).toContain('POS đã bật phương pháp trực tiếp trên doanh thu');
    expect(page.directSellingReady({ ...SAVED, calculationMethod: 'DIRECT_METHOD', directTaxBasis: 'VALUE_ADDED' })).toBe(false);
    expect(page.directSellingReady({ ...SAVED, calculationMethod: 'DIRECT_METHOD', directTaxBasis: 'TURNOVER', posSellingEnabled: false })).toBe(false);
  });

  it('shows a server-confirmed next filing boundary, prefills only on explicit scheduling, and never silently resubmits', () => {
    api['current'].mockReturnValue(of({ configured: true, configuration: {
      ...SAVED, calculationMethod: 'DIRECT_METHOD', directTaxBasis: 'TURNOVER',
    } }));
    api['saveConfiguration'].mockReturnValueOnce(throwError(() => ({
      status: 409, error: { status: 'TAX_METHOD_CHANGE_PERIOD_LOCKED', details: {
        nextEffectiveFrom: '2999-04-01T00:00:00+07:00', filingPeriod: 'QUARTERLY',
      } },
    })));
    const fixture = create();
    const page = fixture.componentInstance;
    fillCore(page);
    page.save();
    fixture.detectChanges();
    expect(page.methodPeriodLock()?.filingPeriod).toBe('QUARTERLY');
    expect(fixture.nativeElement.textContent).toContain('Mốc chuyển phương pháp sớm nhất');
    expect(page.applyMode).toBe('NOW');
    expect(page.futureAt).toBe('');
    page.useNextPeriodBoundary();
    expect(page.applyMode).toBe('FUTURE');
    expect(new Date(page.futureAt).toISOString()).toBe('2999-03-31T17:00:00.000Z');
    expect(api['saveConfiguration']).toHaveBeenCalledTimes(1);
  });

  it('không tự bịa cơ sở tính thuế hay loại người nộp thuế cho lần lưu trực tiếp đầu tiên', () => {
    const page = create().componentInstance;
    page.form.calculationMethod = 'DIRECT_METHOD';
    page.form.filingPeriod = 'MONTHLY';
    page.onFormEdit();
    expect(page.quickNeedsDetails()).toBe(true);
    page.save();
    expect(api['saveConfiguration']).not.toHaveBeenCalled();
    page.openDetails();
    expect(page.form.taxpayerType).toBe('');
    expect(page.form.directTaxBasis).toBeNull();
    expect(page.form.filingPeriod).toBe('MONTHLY');
  });

  it('kết quả đọc sai Chuỗi hoặc đổi Chuỗi trước khi render không được lưu', () => {
    const page = create().componentInstance;
    fillCore(page);
    merchantId.set('merchant-2');
    page.save();
    expect(api['saveConfiguration']).not.toHaveBeenCalled();
    api['current'].mockReturnValue(of({ configured: true, merchantId: 'merchant-1', configuration: SAVED }));
    TestBed.tick();
    fillCore(page);
    page.save();
    expect(api['saveConfiguration']).not.toHaveBeenCalled();
    expect(page.current()).toBeNull();
  });

  it('đã có cấu hình thì điền sẵn phương pháp + kỳ kê khai và hiện trạng thái POS', () => {
    api['current'].mockReturnValue(
      of({ configured: true, configuration: SAVED }),
    );
    const fixture = create();
    const page = fixture.componentInstance;
    expect(page.form.calculationMethod).toBe('CREDIT_METHOD');
    expect(page.form.filingPeriod).toBe('QUARTERLY');
    expect(fixture.nativeElement.textContent).toContain(
      'POS bán được theo cấu hình này',
    );
  });

  it('ngữ cảnh Hệ Thống không gọi API; đổi sang Chuỗi thì nạp lại, đổi ngược thì ẩn form', () => {
    contextType.set('GROUP'); merchantId.set(null);
    const fixture=create();
    expect(api['current']).not.toHaveBeenCalled();
    expect(fixture.nativeElement.textContent).toContain('Hãy chọn Chuỗi Kinh Doanh');
    contextType.set('MERCHANT'); merchantId.set('merchant-2'); fixture.detectChanges();
    expect(api['current']).toHaveBeenCalled();
    contextType.set('GROUP'); merchantId.set(null); fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('form')).toBeNull();
  });

  it('thiếu trường bắt buộc gắn lỗi đúng trường và không gọi lưu', () => {
    const fixture=create(); const page=fixture.componentInstance; page.save(); fixture.detectChanges();
    expect(api['saveConfiguration']).not.toHaveBeenCalled();
    expect(page.fieldErrors().calculationMethod).toContain('phương pháp');
    expect(page.fieldErrors().filingPeriod).toContain('kỳ kê khai');
    expect(fixture.nativeElement.textContent).toContain('Chọn phương pháp tính thuế');
  });

  it('lỗi thiếu tên pháp lý chỉ gắn vào ô tên pháp lý khi đang trống', () => {
    api['saveConfiguration'].mockReturnValue(throwError(()=>({status:422,error:{status:'TAX_CONFIGURATION_IDENTITY_REQUIRED'}})));
    const page=create().componentInstance; fillCore(page); page.save();
    expect(page.fieldErrors()).not.toHaveProperty('taxCode');
    expect(page.fieldErrors().legalName).toBeTruthy();
    page.form.legalName='Công ty ABC'; page.form.taxpayerType='ENTERPRISE'; page.form.vatRegistered=true; page.onFormEdit(); page.save();
    expect(page.fieldErrors().legalName).toBeUndefined();
    expect(api['saveConfiguration'].mock.calls[1][0].legalName).toBe('Công ty ABC');
    expect(api['saveConfiguration'].mock.calls[1][0]).not.toHaveProperty('taxCode');
    expect(api['saveConfiguration'].mock.calls[1][0]).not.toHaveProperty('taxpayerId');
  });

  it('legalName đã lưu được điền sẵn và sửa tay được', () => {
    api['current'].mockReturnValue(
      of({ configured: true, configuration: { ...SAVED, legalName: 'Công ty XYZ' } }),
    );
    const page = create().componentInstance;
    expect(page.form.legalName).toBe('Công ty XYZ');
    page.openDetails();
    page.form.vatRegistered = true;
    page.form.legalName = 'Công ty ABC TNHH';
    page.onFormEdit();
    page.save();
    const body = api['saveConfiguration'].mock.calls[0][0];
    expect(body.legalName).toBe('Công ty ABC TNHH');
    expect(body).not.toHaveProperty('taxpayerId');
    expect(body).not.toHaveProperty('taxCode');
  });

  it('chưa cấu hình thì tên pháp lý trống, không tự điền mặc định', () => {
    const page = create().componentInstance;
    expect(page.form.legalName).toBe('');
  });

  it('lỗi hẹn tương lai từ Backend gắn dưới ô thời điểm', () => {
    api['saveConfiguration'].mockReturnValue(throwError(()=>({status:409,error:{status:'TAX_FUTURE_SCHEDULE_CONFLICT'}})));
    const page=create().componentInstance; fillCore(page); page.openDetails(); page.form.taxpayerType='ENTERPRISE'; page.form.vatRegistered=true; page.applyMode='FUTURE'; page.futureAt='2999-01-01T09:00'; page.save();
    expect(page.fieldErrors().futureAt).toBeTruthy();
  });
});
