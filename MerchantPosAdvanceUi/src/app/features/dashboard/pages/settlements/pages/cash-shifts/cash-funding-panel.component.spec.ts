import { TestBed, ComponentFixture } from '@angular/core/testing';
import { signal } from '@angular/core';
import { of, Subject, throwError } from 'rxjs';
import { CashFundingPanelComponent } from './cash-funding-panel.component';
import { CashShiftService } from '../../../../../../core/services/finance/cash-shift.service';
import { PERMISSIONS as P } from '../../../../../../core/authorization/permissions';
import { AuthorizationFacade } from '../../../../../../core/authorization/authorization.facade';
import { TEST_SHIFT } from '../../../../../../shared/interfaces/cash-shift.fixture';
import { CashFunding, CashShift } from '../../../../../../shared/interfaces/cash-shift.interface';

const funding:CashFunding={id:'fund',shiftId:'shift',merchantId:'merchant',storeId:'store',cashierId:'cashier',kind:'OPENING_FLOAT',amount:50000,currencyCode:'VND',giverId:'manager',giverMembershipId:'manager-member',sourceKey:'stable-key',note:'Handover',proposedAt:'2026-11-21T09:00:00Z'};
describe('Real cash funding UI contract (offline)',()=>{
  let f:ComponentFixture<CashFundingPanelComponent>,c:CashFundingPanelComponent;
  const store=signal('store'),merchant=signal('merchant'),user=signal('cashier');const permissions=new Set<string>();
  const api={read:vi.fn().mockReturnValue(of(TEST_SHIFT)),floatDefault:vi.fn(),funding:vi.fn(),proposeFunding:vi.fn(),confirmFunding:vi.fn(),configureFloat:vi.fn()};
  beforeEach(()=>{
    vi.clearAllMocks();store.set('store');merchant.set('merchant');user.set('cashier');permissions.clear();[P.FINANCE.PAYMENT_DIRECTORY,'CASH_SHIFT_FUND','CASH_SHIFT_FLOAT_CONFIGURE'].forEach(p=>permissions.add(p));
    api.floatDefault.mockReturnValue(of(null));api.funding.mockReturnValue(of([funding]));api.proposeFunding.mockReturnValue(of(funding));
    TestBed.configureTestingModule({imports:[CashFundingPanelComponent],providers:[{provide:CashShiftService,useValue:api},{provide:AuthorizationFacade,useValue:{context:{currentStoreId:store,merchantId:merchant},merchantId:merchant,membershipId:user,ready:signal(true),canAtStore:(p:string,s:string)=>s===store()&&permissions.has(p)}}]});
    f=TestBed.createComponent(CashFundingPanelComponent);c=f.componentInstance;f.componentRef.setInput('shift',TEST_SHIFT);f.detectChanges();
  });
  it('shows missing default without inventing funds or currency',()=>{expect(c.configuration()).toBeNull();expect(c.amount).toBe('');expect(c.currency).toBe('');expect(f.nativeElement.textContent).toContain('không phải doanh thu');});
  it('keeps a stable key for the same proposal and never books receipt locally',()=>{
    c.amount='50000';c.currency='VND';c.note='Handover';c.propose();c.propose();
    expect(api.proposeFunding).toHaveBeenCalledTimes(2);expect(api.proposeFunding.mock.calls[0][2]).toBe(api.proposeFunding.mock.calls[1][2]);expect(c.shift()?.expected).toBe('32000');expect(api.confirmFunding).not.toHaveBeenCalled();
  });
  it('blocks duplicate in-flight proposal',()=>{api.proposeFunding.mockReturnValue(new Subject());c.amount='50000';c.currency='VND';c.note='Handover';c.propose();c.propose();expect(api.proposeFunding).toHaveBeenCalledTimes(1);});
  it('locks unknown proposal outcomes rather than minting a new key',()=>{api.proposeFunding.mockReturnValue(throwError(()=>({status:0})));c.amount='50000';c.currency='VND';c.note='Handover';c.propose();c.amount='60000';c.propose();expect(api.proposeFunding).toHaveBeenCalledTimes(1);expect(c.proposalUncertain()).toBe(true);});
  it('requires specific Store funding permission and actual document scope',()=>{
    permissions.delete('CASH_SHIFT_FUND');c.amount='50000';c.currency='VND';c.note='Handover';c.propose();expect(api.proposeFunding).not.toHaveBeenCalled();
    permissions.add('CASH_SHIFT_FUND');f.componentRef.setInput('shift',{...TEST_SHIFT,storeId:'foreign'});f.detectChanges();expect(c.canFund()).toBe(false);
  });
  it('does not permit foreign Merchant or locked shift funding',()=>{
    f.componentRef.setInput('shift',{...TEST_SHIFT,merchantId:'foreign'});f.detectChanges();expect(c.canFund()).toBe(false);
    f.componentRef.setInput('shift',{...TEST_SHIFT,status:'LOCKED'});f.detectChanges();expect(c.canFund()).toBe(false);expect(c.canConfirm(funding)).toBe(false);
  });
  it('only own cashier confirms an explicitly counted matching receipt',()=>{
    user.set('manager');expect(c.canConfirm(funding)).toBe(false);user.set('cashier');
    expect(c.canConfirm({...funding,cashierId:'other-cashier'})).toBe(false);
    expect(c.canConfirm({...funding,merchantId:'foreign'})).toBe(false);
    c.beginConfirm(funding);c.receivedAmount='40000';c.confirmationAccepted=true;c.confirm();expect(api.confirmFunding).not.toHaveBeenCalled();
    const result=new Subject<CashShift>();api.confirmFunding.mockReturnValue(result);c.receivedAmount='50000';c.confirm();expect(api.confirmFunding).toHaveBeenCalledWith('shift','fund',50000);expect(c.notice()).toBeNull();result.next({...TEST_SHIFT,revision:1,expected:'82000'});result.complete();expect(c.notice()).toContain('Server đã xác nhận');
  });
  it('identifies confirmed journal by FUND:<fundingId>, not by the proposal key',()=>{
    const entry={id:'entry',shiftId:'shift',kind:'OPENING_FLOAT',amount:'50000',currencyCode:'VND',giverId:'manager',recipientId:'cashier',actorMembershipId:'member',confirmedAt:'now',refundTransactionId:null,sourceKey:'FUND:fund',note:'receipt'};
    f.componentRef.setInput('shift',{...TEST_SHIFT,cashPosition:{openingCashFloat:'50000',cashSales:'32000',authorizedCashIn:'0',cashRefunds:'0',otherCashOut:'0',cashTransfersOut:'0',expectedCash:'82000',currencyCode:'VND',evidenceHash:'hash',entries:[entry]}});f.detectChanges();expect(c.isConfirmed(funding)).toBe(true);expect(c.canConfirm(funding)).toBe(false);
  });
  it('sends actual default revision, while a load failure cannot become revision zero',()=>{
    api.configureFloat.mockReturnValue(of({merchantId:'merchant',storeId:'store',revision:4,amount:50000,currencyCode:'VND',actorMembershipId:'member',configuredAt:'now'}));
    c.configuration.set({merchantId:'merchant',storeId:'store',revision:3,amount:40000,currencyCode:'VND',actorMembershipId:'member',configuredAt:'now'});c.defaultAmount='50000';c.defaultCurrency='VND';c.configure();expect(api.configureFloat).toHaveBeenCalledWith('store',3,50000,'VND');
    c.configurationLoaded.set(false);c.configure();expect(api.configureFloat).toHaveBeenCalledTimes(1);
  });
  it('clears financial data on Store switch',()=>{store.set('different');f.detectChanges();expect(c.shift()?.storeId).not.toBe(store());expect(c.funding()).toEqual([]);expect(c.canConfirm(funding)).toBe(false);});
});
