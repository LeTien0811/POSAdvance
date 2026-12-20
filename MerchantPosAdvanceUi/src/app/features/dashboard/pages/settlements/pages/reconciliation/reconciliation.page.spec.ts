import { TestBed } from '@angular/core/testing';
import { signal } from '@angular/core';
import { provideRouter } from '@angular/router';
import { provideNoopAnimations } from '@angular/platform-browser/animations';
import { of, Subject, throwError } from 'rxjs';
import { beforeEach, describe, expect, it, vi } from 'vitest';

import { AuthorizationFacade } from '../../../../../../core/authorization/authorization.facade';
import { SettlementEvidenceService } from '../../../../../../core/services/finance/settlement-evidence.service';
import { ReconciliationPage } from './reconciliation.page';
import { SettlementEvidence, SettlementQuery } from '../../../../../../shared/interfaces/settlement-evidence.interface';

const mixed: SettlementEvidence = {
  paymentId: '12345678-4455-4455-4455-123456789abc', orderId: 'order', orderCode: 'ORD-42', storeId: 'store',
  amount: '60000.00', orderAmount: '110000.0000', difference: '0.00', paymentMethod: 'CASH',
  paymentStatus: 'SUCCESS', orderStatus: 'COMPLETED', occurredAt: '2026-12-20T07:30:00Z',
  matchStatus: 'MATCHED_PAYMENT_ORDER', bankSettlementStatus: 'NOT_APPLICABLE_CASH', evidenceNote: 'Chưa có sao kê ngân hàng.',
  comparisonBasis: 'CHECKOUT_ALLOCATION', expectedPaymentAmount: '60000.00',
  orderAllocationTotal: '110000.00', allocatedDebtAmount: '50000.00',
};

describe('PrimeNG đối soát thanh toán', () => {
  const read = vi.fn((_query: SettlementQuery) => of({ content: [mixed], totalElements: 21, totalPages: 3 }));
  beforeEach(() => {
    read.mockClear();
    TestBed.configureTestingModule({
      imports: [ReconciliationPage],
      providers: [provideRouter([]), provideNoopAnimations(),
        { provide: AuthorizationFacade, useValue: { ready: () => true, can: () => true, context: { currentStoreId: () => 'store' } } },
        { provide: SettlementEvidenceService, useValue: { read } }],
    });
  });

  it('yêu cầu sắp xếp toàn bộ dữ liệu qua API và giữ sắp xếp khi chuyển trang', () => {
    const fixture = TestBed.createComponent(ReconciliationPage);
    fixture.detectChanges();
    const page = fixture.componentInstance;
    expect(read.mock.lastCall?.[0]).toMatchObject({ sort: 'createdAt,desc', page: 0, storeId: 'store' });
    page.lazy({ sortField: 'amount', sortOrder: 1, first: 10, rows: 10 });
    expect(read.mock.lastCall?.[0]).toMatchObject({ sort: 'amount,asc', page: 0 });
    page.lazy({ sortField: 'amount', sortOrder: 1, first: 10, rows: 10 });
    expect(read.mock.lastCall?.[0]).toMatchObject({ sort: 'amount,asc', page: 1 });
    page.lazy({ sortField: 'matchStatus', sortOrder: -1, first: 10, rows: 10 });
    expect(read.mock.lastCall?.[0]).toMatchObject({ sort: 'amount,asc', page: 1 });
  });

  it('render nhãn Việt thay mã thô và chỉ gắn cột sắp xếp được hỗ trợ', () => {
    const fixture = TestBed.createComponent(ReconciliationPage);
    fixture.detectChanges();
    const markup = fixture.nativeElement as HTMLElement;
    expect(markup.querySelectorAll('th[pSortableColumn]')).toHaveLength(5);
    const row = markup.querySelector('tbody')?.textContent ?? '';
    expect(row).toContain('60.000 ₫');
    expect(row).toContain('Tiền mặt');
    expect(row).toContain('Khớp chứng từ');
    expect(row).toContain('Không áp dụng (tiền mặt)');
    expect(row).not.toContain('MATCHED_PAYMENT_ORDER');
    expect(row).not.toContain('SUCCESS');
  });

  it('giữ giá trị tiền chính xác và phân biệt chú thích khoản phân bổ với tổng đơn', () => {
    const page = TestBed.createComponent(ReconciliationPage).componentInstance;
    expect(page.money('0.0000')).toBe('0 ₫');
    expect(page.money('-9999999999999999.5000')).toBe('−9.999.999.999.999.999,5 ₫');
    expect(page.basisLabel(mixed.comparisonBasis)).toContain('theo phân bổ');
    expect(page.matchLabel('AMOUNT_MISMATCH')).toBe('Lệch số tiền thu');
    expect(page.bankLabel('PENDING_RECONCILIATION')).toBe('Chưa có sao kê xác thực');
  });
});

describe('Reconciliation UI',()=>{
  const store=signal('store');const allowed=signal(true);let api: {read:ReturnType<typeof vi.fn>;export:ReturnType<typeof vi.fn>};
  beforeEach(()=>{
    store.set('store');allowed.set(true);api={read:vi.fn().mockReturnValue(of({content: [],totalElements: 0,totalPages: 0})),export:vi.fn()};
    TestBed.configureTestingModule({imports:[ReconciliationPage],providers:[provideRouter([]),provideNoopAnimations(),
      {provide:SettlementEvidenceService,useValue:api},{provide:AuthorizationFacade,useValue:{ready:signal(true),can:()=>allowed(),context:{currentStoreId:store}}}]});
  });
  it('shows empty state and honest bank warning with live API binding',()=>{
    const f=TestBed.createComponent(ReconciliationPage);f.detectChanges();
    expect(api.read).toHaveBeenCalled();expect(f.nativeElement.textContent).toContain('không thay cho sao kê');
    expect(f.nativeElement.textContent).toContain('Không có giao dịch');
  });
  it('does not query or export without permission',()=>{
    allowed.set(false);const f=TestBed.createComponent(ReconciliationPage);f.detectChanges();f.componentInstance.export();
    expect(api.read).not.toHaveBeenCalled();expect(api.export).not.toHaveBeenCalled();
  });
  it('shows errors and permits filter/retry',()=>{
    api.read.mockReturnValue(throwError(()=>new Error('403')));const f=TestBed.createComponent(ReconciliationPage);f.detectChanges();
    expect(f.componentInstance.error()).not.toBeNull();expect(f.componentInstance.rows()).toEqual([]);
    api.read.mockReturnValue(of({content: [],totalElements: 0,totalPages: 0}));f.componentInstance.fromDate='2026-11-01';f.componentInstance.filter();
    expect(api.read.mock.lastCall?.[0].fromDate).toBe('2026-11-01');expect(f.componentInstance.error()).toBeNull();
  });
  it('cancels a delayed response when Store changes',()=>{
    const delayed=new Subject<unknown>();api.read.mockReturnValue(delayed);const f=TestBed.createComponent(ReconciliationPage);f.detectChanges();
    store.set('next');f.detectChanges();delayed.next({content: [],totalElements: 0,totalPages: 0});expect(f.componentInstance.selected()).toBeNull();
  });
  it('replaces an in-flight read when a filter changes and ignores the old response',()=>{
    const oldRequest=new Subject<unknown>(),newRequest=new Subject<unknown>();api.read.mockReturnValueOnce(oldRequest).mockReturnValueOnce(newRequest);
    const f=TestBed.createComponent(ReconciliationPage);f.detectChanges();const c=f.componentInstance;c.status='PENDING';c.filter();
    expect(api.read).toHaveBeenCalledTimes(2);expect(api.read.mock.lastCall?.[0].status).toBe('PENDING');
    newRequest.next({content:[],totalElements:7});newRequest.complete();oldRequest.next({content:[],totalElements:99});oldRequest.complete();expect(c.total()).toBe(7);
  });
});
