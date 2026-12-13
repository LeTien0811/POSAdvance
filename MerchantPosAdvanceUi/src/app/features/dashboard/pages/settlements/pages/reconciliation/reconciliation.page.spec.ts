import { TestBed } from '@angular/core/testing';
import { signal } from '@angular/core';
import { provideRouter } from '@angular/router';
import { of, throwError, Subject } from 'rxjs';
import { ReconciliationPage } from './reconciliation.page';
import { SettlementEvidenceService } from '../../../../../../core/services/finance/settlement-evidence.service';
import { AuthorizationFacade } from '../../../../../../core/authorization/authorization.facade';
describe('Reconciliation UI',()=>{
  const store=signal('store');const allowed=signal(true);let api: {read:ReturnType<typeof vi.fn>;export:ReturnType<typeof vi.fn>};
  beforeEach(()=>{
    store.set('store');allowed.set(true);api={read:vi.fn().mockReturnValue(of({content: [],totalElements: 0,totalPages: 0})),export:vi.fn()};
    TestBed.configureTestingModule({imports:[ReconciliationPage],providers:[provideRouter([]),
      {provide:SettlementEvidenceService,useValue:api},{provide:AuthorizationFacade,useValue:{ready:signal(true),can:()=>allowed(),context:{currentStoreId:store}}}]});
  });
  it('shows empty state and honest bank warning with live API binding',()=>{
    const f=TestBed.createComponent(ReconciliationPage);f.detectChanges();
    expect(api.read).toHaveBeenCalled();expect(f.nativeElement.textContent).toContain('Chưa có sao kê');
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
