import { signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { Subject, of, throwError } from 'rxjs';
import { AuthorizationFacade } from '../../../../../../core/authorization/authorization.facade';
import { AccountingTaxService } from '../../../../../../core/services/finance/accounting-tax.service';
import {
  TaxAggregation, TaxAggregationConfig,
} from '../../../../../../shared/interfaces/accounting-tax.interface';
import { TaxAggregationPage } from './tax-aggregation.page';

const mime = 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet';

function report(period: string, merchantId = 'merchant-a'): TaxAggregation {
  return {
    period, merchantId, merchantName: 'Chuỗi QA', status: 'OK',
    periodFrom: '2026-10-01', periodToExclusive: '2027-01-01',
    periodWindowLabel: 'Từ 01/10/2026 00:00:00 đến trước 01/01/2027 00:00:00 (Asia/Ho_Chi_Minh)',
    periodStatus: 'IN_PROGRESS', periodAsOf: '2026-12-20T10:04:00+07:00',
    calculationMethod: 'CREDIT_METHOD', filingPeriod: 'QUARTERLY', exceptionCount: 0,
    classifications: [],
    totals: {
      taxableRevenue: 0, vatAmount: 0, nonTaxableAmount: 0,
      outsideScopeAmount: 0, customerPayable: 0, orderCount: 0,
    },
    completeness: {
      warnings: [], eligibleOrderCount: 0, unclassifiedOrderCount: 0,
      unclassifiedOrderIds: [], missingTaxPointCount: 0, returnedOrAdjustedOrderCount: 0,
    },
  };
}

describe('TaxAggregationPage ACC-2', () => {
  const merchant = signal('merchant-a');
  const store = signal('store-a');
  const allowed = signal(true);
  const config = vi.fn();
  const load = vi.fn();
  const excel = vi.fn();
  const csv = vi.fn();
  const reconcile = vi.fn();
  let fixture: ComponentFixture<TaxAggregationPage>;
  let vm: TaxAggregationPage;
  let root: HTMLElement;

  beforeEach(async () => {
    merchant.set('merchant-a');
    store.set('store-a');
    allowed.set(true);
    config.mockReset().mockReturnValue(of({
      filingPeriod: 'QUARTERLY', calculationMethod: 'CREDIT_METHOD',
    } satisfies TaxAggregationConfig));
    load.mockReset().mockImplementation((period: string) => of(report(period)));
    excel.mockReset();
    csv.mockReset();
    reconcile.mockReset();
    await TestBed.configureTestingModule({
      imports: [TaxAggregationPage],
      providers: [
        provideRouter([]),
        {
          provide: AuthorizationFacade,
          useValue: {
            ready: signal(true), can: allowed, merchantId: merchant, membershipId: signal('member-a'),
            subjectId: signal('user-a'), membershipDomain: signal('MERCHANT'), context: { currentStoreId: store },
          },
        },
        {
          provide: AccountingTaxService,
          useValue: {
            taxAggregationConfig: config, taxAggregation: load, exportTaxExcel: excel,
            exportTaxCsv: csv, taxReconciliation: reconcile,
          },
        },
      ],
    }).compileComponents();
  });

  function start(): void {
    fixture = TestBed.createComponent(TaxAggregationPage);
    vm = fixture.componentInstance;
    root = fixture.nativeElement;
    fixture.detectChanges();
  }

  function excelButton(): HTMLButtonElement {
    return [...root.querySelectorAll('button')].find(button => button.textContent.includes('Xuất Excel'))!;
  }

  it('defaults to configured quarter, renders server cutoff/status/as-of, and never auto-loads Journal', () => {
    start();
    expect(vm.mode()).toBe('QUARTERLY');
    expect(root.querySelector('#tax-report-quarter')).not.toBeNull();
    expect(excelButton().disabled).toBe(true);
    vm.onYearChange('2026');
    vm.onQuarterChange('4');
    root.querySelector('form')?.dispatchEvent(new Event('submit', { cancelable: true }));
    fixture.detectChanges();
    expect(load).toHaveBeenCalledWith('2026-Q4');
    expect(root.textContent).toContain('đến trước 01/01/2027 00:00:00 (Asia/Ho_Chi_Minh)');
    expect(root.textContent).toContain('Đang diễn ra (số liệu tạm tính)');
    expect(root.textContent).toContain('20/12/2026 10:04:00');
    expect(excelButton().disabled).toBe(false);
    expect(reconcile).not.toHaveBeenCalled();
    reconcile.mockReturnValue(of({ period: '2026-Q4', merchantId: 'merchant-a', warnings: [] }));
    vm.loadReconciliation();
    expect(reconcile).toHaveBeenCalledExactlyOnceWith('2026-Q4');
  });

  it.each([
    ['DIRECT_METHOD', 'phương pháp Trực tiếp'],
    [null, 'Cần cấu hình phương pháp Khấu trừ'],
  ] as const)('blocks Excel for %s while preserving the CSV route', (method, reason) => {
    config.mockReturnValue(of({ filingPeriod: null, calculationMethod: method }));
    load.mockImplementation((period: string) => of({ ...report(period), calculationMethod: method }));
    start();
    expect(vm.mode()).toBe('MONTHLY');
    vm.load();
    fixture.detectChanges();
    expect(excelButton().disabled).toBe(true);
    expect(root.textContent).toContain(reason);
    expect([...root.querySelectorAll('button')].find(button => button.textContent.includes('Xuất CSV'))?.disabled).toBe(false);
    vm.exportExcel();
    expect(excel).not.toHaveBeenCalled();
  });

  it('ignores reports and XLSX responses after updating the WorkingContext or period', () => {
    start();
    const staleReport = new Subject<TaxAggregation>();
    load.mockReturnValueOnce(staleReport);
    const initial = vm.period();
    vm.load();
    merchant.set('merchant-b');
    staleReport.next(report(initial));
    expect(vm.data()).toBeNull();
    merchant.set('merchant-a');
    fixture.detectChanges();
    vm.load();
    const staleDownload = new Subject<Blob>();
    excel.mockReturnValue(staleDownload);
    vm.exportExcel();
    expect(excel).toHaveBeenCalledExactlyOnceWith(vm.period());
    const other = vm.selectedQuarter() === '1' ? '2' : '1';
    vm.onQuarterChange(other);
    staleDownload.next(new Blob(['xlsx'], { type: mime }));
    expect(vm.notice()).toBeNull();
    expect(vm.data()).toBeNull();
    expect(vm.exporting()).toBeNull();
  });

  it('blocks same-Merchant workspace changes before the view refreshes', () => {
    start();
    vm.load();
    store.set('store-b');
    vm.exportExcel();
    vm.loadReconciliation();
    expect(excel).not.toHaveBeenCalled();
    expect(reconcile).not.toHaveBeenCalled();
    fixture.detectChanges();
    expect(vm.data()).toBeNull();
  });

  it('rejects a non-workbook success response and localizes the Core 422 cap error', async () => {
    start();
    vm.load();
    excel.mockReturnValueOnce(of(new Blob(['<html>Login</html>'], { type: 'text/html' })));
    vm.exportExcel();
    expect(vm.exportError()).toContain('không trả về tệp hợp lệ');
    const errorBlob = new Blob(['error'], { type: 'application/json' });
    Object.defineProperty(errorBlob, 'text', { value: async () => JSON.stringify({
      status: 'TAX_EXPORT_DETAIL_LIMIT_EXCEEDED', message: 'Kỳ này vượt giới hạn 20.000 dòng chi tiết.',
    }) });
    excel.mockReturnValueOnce(throwError(() => ({ status: 422, error: errorBlob })));
    vm.exportExcel();
    await vi.waitFor(() => expect(vm.exportError()).toContain('20.000 dòng chi tiết'));
  });

  it('downloads only the selected report as the approved XLSX filename', () => {
    start();
    vm.onYearChange('2026');
    vm.onQuarterChange('4');
    vm.load();
    fixture.detectChanges();
    const baseUrl = URL;
    const create = vi.fn(() => 'blob:https://example.test/workbook');
    const revoke = vi.fn();
    let filename: string | undefined;
    const click = vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(function (this: HTMLAnchorElement) {
      filename = this.download;
    });
    vi.stubGlobal('URL', class extends baseUrl {
      static override createObjectURL = create;
      static override revokeObjectURL = revoke;
    });
    const workbook = new Blob(['xlsx'], { type: mime });
    excel.mockReturnValueOnce(of(workbook));
    try {
      excelButton().click();
      expect(excel).toHaveBeenCalledExactlyOnceWith('2026-Q4');
      expect(create).toHaveBeenCalledExactlyOnceWith(workbook);
      expect(revoke).toHaveBeenCalledExactlyOnceWith('blob:https://example.test/workbook');
      expect(filename).toBe('bang-ke-ban-ra-2026-Q4.xlsx');
      expect(vm.notice()).toContain('không phải tờ khai chính thức');
    } finally {
      vi.unstubAllGlobals();
      click.mockRestore();
    }
  });

  it('does not issue requests without TAX_REPORT', () => {
    allowed.set(false);
    start();
    vm.load();
    vm.exportExcel();
    expect(config).not.toHaveBeenCalled();
    expect(load).not.toHaveBeenCalled();
    expect(excel).not.toHaveBeenCalled();
    expect(root.textContent).toContain('chưa có quyền xem báo cáo thuế');
  });
});
