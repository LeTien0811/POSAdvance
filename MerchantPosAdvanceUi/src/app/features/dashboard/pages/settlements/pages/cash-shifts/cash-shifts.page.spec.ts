import { TestBed } from '@angular/core/testing';
import { signal } from '@angular/core';
import { of,Subject,throwError } from 'rxjs';
import { CashShiftsPage } from './cash-shifts.page';
import { CashShiftService } from '../../../../../../core/services/finance/cash-shift.service';
import { StoreManagementService } from '../../../../../../core/services/merchants/store-management.service';
import { PERMISSIONS as P } from '../../../../../../core/authorization/permissions';
import { AuthorizationFacade } from '../../../../../../core/authorization/authorization.facade';
import { TEST_SHIFT } from '../../../../../../shared/interfaces/cash-shift.fixture';
import { CashShift } from '../../../../../../shared/interfaces/cash-shift.interface';
describe('Cashier count/locked UI',()=>{
  let api:Record<string,ReturnType<typeof vi.fn>>;const allowed=signal(true);
  beforeEach(()=>{
    allowed.set(true);api={floatDefault:vi.fn().mockReturnValue(of(null)),funding:vi.fn().mockReturnValue(of([])),capability:vi.fn().mockReturnValue(of({enabled:true,zoneId:'Asia/Ho_Chi_Minh',businessDate:'2026-11-16',multipleShiftsPerDay:false,boundaryStatus:'CONFIGURED',warning:'CASH receipts only'})),list:vi.fn().mockReturnValue(of({content:[TEST_SHIFT],totalElements:1})),pending:vi.fn().mockReturnValue(of({content:[],totalElements:0})),reviews:vi.fn().mockReturnValue(of([])),count:vi.fn(),close:vi.fn(),open:vi.fn().mockReturnValue(of(TEST_SHIFT)),review:vi.fn().mockReturnValue(of({}))};
    TestBed.configureTestingModule({imports:[CashShiftsPage],providers:[{provide:CashShiftService,useValue:api},{provide:StoreManagementService,useValue:{}},{provide:AuthorizationFacade,useValue:{ready:signal(true),merchantId:signal('merchant'),membershipId:signal('cashier'),canAtStore:(p:string,s:string)=>allowed() && s==='store' && new Set<string>([P.FINANCE.PAYMENT_DIRECTORY,P.FINANCE.CASH_SHIFT_OPERATION]).has(p),can:(p:string)=>allowed() && new Set<string>([P.FINANCE.PAYMENT_DIRECTORY,P.FINANCE.CASH_SHIFT_OPERATION]).has(p),isOwner:signal(false),context:{currentStoreId:signal('store'),merchantId:signal('merchant')}}}]});
  });
  it('uses Store businessDate returned by backend',()=>{const f=TestBed.createComponent(CashShiftsPage);f.detectChanges();expect(f.componentInstance.businessDate).toBe('2026-11-16');expect(f.nativeElement.textContent).toContain('Asia/Ho_Chi_Minh');});
  it('keeps locked shift read-only without reopen or upload/count forms',()=>{
    const f=TestBed.createComponent(CashShiftsPage);f.detectChanges();f.componentInstance.select({...TEST_SHIFT,status:'LOCKED',counted:'32000'});f.detectChanges();
    expect(f.nativeElement.querySelector('input[type=file]')).toBeNull();expect(f.nativeElement.textContent).not.toContain('Lưu kiểm đếm');f.componentInstance.count();f.componentInstance.close();expect(api['count']).not.toHaveBeenCalled();expect(api['close']).not.toHaveBeenCalled();
  });
  it('only announces counted success after server confirms',()=>{
    const delayed=new Subject<CashShift>();api['count'].mockReturnValue(delayed);const f=TestBed.createComponent(CashShiftsPage);f.detectChanges();const c=f.componentInstance;c.select(TEST_SHIFT);c.counted='31900';c.reason='Đếm thực tế';c.count();expect(c.busy()).toBe(true);expect(c.notice()).toBeNull();
    delayed.next({...TEST_SHIFT,revision:1,counted:'31900',variance:'-100'});delayed.complete();expect(c.current()?.variance).toBe('-100');expect(c.notice()).toContain('server');
  });
  it('shows disabled capability honestly and never opens a shift',()=>{
    api['capability'].mockReturnValue(of({enabled:false,businessDate:null,boundaryStatus:'MIGRATION_PENDING'}));const f=TestBed.createComponent(CashShiftsPage);f.detectChanges();f.componentInstance.open();expect(api['open']).not.toHaveBeenCalled();expect(f.nativeElement.textContent).toContain('Chưa khả dụng');expect(f.nativeElement.textContent).not.toContain('Mở ca');expect(f.nativeElement.querySelector('p-table')).toBeNull();
  });
  it('handles 409 and does not claim success or mutate the snapshot',()=>{
    api['count'].mockReturnValue(throwError(()=>new Error('409')));const f=TestBed.createComponent(CashShiftsPage);f.detectChanges();const c=f.componentInstance;c.select(TEST_SHIFT);c.count();expect(c.error()).not.toBeNull();expect(c.current()?.revision).toBe(0);expect(c.notice()).toBeNull();
  });
  it('does not query cash data when permission is absent',()=>{allowed.set(false);const f=TestBed.createComponent(CashShiftsPage);f.detectChanges();expect(api['capability']).not.toHaveBeenCalled();expect(api['list']).not.toHaveBeenCalled();});
});
