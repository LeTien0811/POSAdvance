import { TestBed, ComponentFixture } from '@angular/core/testing';
import { signal } from '@angular/core';
import { of, Subject, throwError } from 'rxjs';
import { SalesReturnManagementPage } from './sales-return-management.page';
import { RETURN_CASE } from './sales-return-contract.fixture';
import { SalesReturnService } from '../../../../../../core/services/orders/sales-return.service';
import { PERMISSIONS as P } from '../../../../../../core/authorization/permissions';
import { MoneyService, MoneyAccount } from '../../../../../../core/services/finance/money.service';
import { AuthorizationFacade } from '../../../../../../core/authorization/authorization.facade';
import { StoreContextService } from '../../../../../../core/services/merchants/store-context.service';
import { NotificationService } from '../../../../../../core/notifications/notification.service';
import { NGXLogger } from '../../../../../../core/services/systems/logger.service';
import { ReturnCaseResponse } from '../../../../../../shared/interfaces/sales-return.interface';

describe('Live Sales Return management (offline contract)', () => {
  let c: SalesReturnManagementPage;
  let fixture: ComponentFixture<SalesReturnManagementPage>;
  const store = signal('store-1');
  const permissions = new Set<string>();
  const merchant = signal('merchant-1');
  const api = { getReturnCases: vi.fn(), getReturnCaseById: vi.fn(), approveRefund: vi.fn(), rejectRefund: vi.fn(), inspectItem: vi.fn(), disburseRefund: vi.fn() };
  const notifications = { success: vi.fn(), info: vi.fn() };
  const money = { listAccounts: vi.fn() };
  const bank: MoneyAccount = { id: 'bank-1', merchantId: 'merchant-1', storeId: 'store-1', accountType: 'BANK', name: 'Bank', currency: 'VND', status: 'ACTIVE', balance: 50000, version: 1 };
  beforeEach(async () => {
    vi.clearAllMocks(); store.set('store-1'); merchant.set('merchant-1'); permissions.clear();
    permissions.add(P.FINANCE.REFUND_APPROVAL); permissions.add(P.ORDER.RETURN_INSPECTION);
    api.getReturnCases.mockReturnValue(of({content:[RETURN_CASE],totalElements:31,totalPages:4,number:0,size:10}));
    api.getReturnCaseById.mockReturnValue(of(RETURN_CASE));
    money.listAccounts.mockReturnValue(of([bank, {...bank,id:'foreign',merchantId:'foreign-merchant'}, {...bank,id:'foreign-store',storeId:'other-store'}]));
    await TestBed.configureTestingModule({ imports:[SalesReturnManagementPage], providers:[
      {provide:SalesReturnService,useValue:api},
      {provide:MoneyService,useValue:money},
      {provide:AuthorizationFacade,useValue:{merchantId:merchant,canAtStore:(p:string,s:string)=>s==='store-1' && permissions.has(p)}},
      {provide:StoreContextService,useValue:{currentStoreId:store,merchantId:signal('merchant-1')}},
      {provide:NotificationService,useValue:notifications},
      {provide:NGXLogger,useValue:{info:vi.fn(),error:vi.fn()}},
    ]}).compileComponents();
    fixture=TestBed.createComponent(SalesReturnManagementPage); c=fixture.componentInstance; fixture.detectChanges();
  });
  it('renders real template with server page total, never demo reports',()=>{
    expect(c.total()).toBe(31); expect(c.returnCases()).toEqual([RETURN_CASE]);
    expect(fixture.nativeElement.textContent).toContain('RET-TEST');
    expect(fixture.nativeElement.textContent).not.toContain('Lê Quản Lý (Mô phỏng)');
  });
  it('renders each real source lot even when the singular lot ID is null', () => {
    c.selectedCase.set({
      ...RETURN_CASE,
      items: [{
        ...RETURN_CASE.items[0], lotId: null, lotAllocations: [
          { lotId: 'lot-soon', baseQuantity: 2 },
          { lotId: 'lot-later', baseQuantity: 1 },
        ],
      }],
    });
    fixture.detectChanges();
    const rows = fixture.nativeElement.querySelector('ul[aria-label="Phân bổ lô gốc"]');
    expect(rows.textContent).toContain('lot-soon');
    expect(rows.textContent).toContain('lot-later');
    expect(rows.children).toHaveLength(2);
    expect(fixture.nativeElement.textContent).not.toContain('Không ghi nhận lô trên dòng trả.');
  });
  it('sends server pagination and Store',()=>{
    c.onCreated(); expect(api.getReturnCases).toHaveBeenLastCalledWith({storeId:'store-1',page:0,size:10,sort:'requestedAt,desc'});
    c.onPage({first:20,rows:10}); expect(api.getReturnCases).toHaveBeenLastCalledWith({storeId:'store-1',page:2,size:10,sort:'requestedAt,desc'});
  });
  it('denies cashier approval even via direct handler',()=>{
    permissions.delete(P.FINANCE.REFUND_APPROVAL); permissions.add('SALES_RETURN_REFUND_APPROVE'); c.selectedCase.set(RETURN_CASE); c.action.set('approve');c.amount.set(16000);c.executeAction();
    expect(api.approveRefund).not.toHaveBeenCalled();
  });
  it.each([{...RETURN_CASE,storeId:'other'},{...RETURN_CASE,merchantId:'foreign'}])('denies foreign scope',target=>{
    expect(c.canApprove(target)).toBe(false); c.selectedCase.set(target); c.action.set('approve');c.executeAction();expect(api.approveRefund).not.toHaveBeenCalled();
  });
  it('approves with exact payload and refreshes canonical detail without claiming payout',()=>{
    const approved={...RETURN_CASE,refundStatus:'APPROVED',approvedRefundAmount:16000};
    api.approveRefund.mockReturnValue(of(approved));api.getReturnCaseById.mockReturnValue(of(approved));
    c.selectedCase.set(RETURN_CASE); c.openAction('approve'); c.notes.set('Reviewed'); c.executeAction();
    expect(api.approveRefund).toHaveBeenCalledWith('ret-1',{approvedRefundAmount:16000,notes:'Reviewed'});
    expect(api.getReturnCaseById).toHaveBeenCalledWith('ret-1');expect(c.selectedCase()?.actualRefundedAmount).toBe(0);
  });
  it.each([401,403,404,409,422,500])('HTTP %i never fabricates success',status=>{
    api.approveRefund.mockReturnValue(throwError(()=>({status}))); c.selectedCase.set(RETURN_CASE); c.openAction('approve');c.executeAction();
    expect(c.selectedCase()).toEqual(RETURN_CASE);expect(notifications.success).not.toHaveBeenCalled(); expect(c.actionError()).toBeTruthy();
  });
  it('requires rejection reason and sends rejectionReason only',()=>{
    c.selectedCase.set(RETURN_CASE);c.openAction('reject');c.executeAction();expect(api.rejectRefund).not.toHaveBeenCalled();
    api.rejectRefund.mockReturnValue(of({...RETURN_CASE,refundStatus:'REJECTED'}));c.notes.set('Reason');c.executeAction();
    expect(api.rejectRefund).toHaveBeenCalledWith('ret-1',{rejectionReason:'Reason'});
  });
  it('blocks duplicate in-flight approval and uncertain retry',()=>{
    const result=new Subject<ReturnCaseResponse>();api.approveRefund.mockReturnValue(result);
    c.selectedCase.set(RETURN_CASE);c.openAction('approve');c.executeAction();c.executeAction();expect(api.approveRefund).toHaveBeenCalledTimes(1);
    result.error({status:0});c.executeAction();expect(api.approveRefund).toHaveBeenCalledTimes(1);
  });
  it('does not use cashier inspection or reinspect an already processed item',()=>{
    permissions.delete(P.ORDER.RETURN_INSPECTION);c.selectedCase.set(RETURN_CASE);c.openAction('inspect',RETURN_CASE.items[0]);expect(c.action()).toBeNull();
    permissions.add(P.ORDER.RETURN_INSPECTION);c.openAction('inspect',{...RETURN_CASE.items[0],inspection:{id:'i',condition:'GOOD',faultType:'UNKNOWN'}});expect(c.action()).toBeNull();
  });
  it('manager inspection uses persisted ReturnCaseItem ID, not OrderItem ID',()=>{
    api.inspectItem.mockReturnValue(of(RETURN_CASE)); c.selectedCase.set(RETURN_CASE);c.openAction('inspect',RETURN_CASE.items[0]);c.executeAction();
    expect(api.inspectItem).toHaveBeenCalledWith('ret-1','return-item-1',{condition:'UNKNOWN',faultType:'UNKNOWN',disposition:'QUARANTINE',receivedQty:1,notes:''});
  });
  it('blocks MOLDY restock before HTTP',()=>{
    c.selectedCase.set(RETURN_CASE);c.openAction('inspect',RETURN_CASE.items[0]);c.condition.set('MOLDY');c.disposition.set('RESTOCK');c.executeAction();expect(api.inspectItem).not.toHaveBeenCalled();
  });
  it('blocks requested cash without canonical allocation even with execute permission',()=>{
    const approved: ReturnCaseResponse={...RETURN_CASE,refundStatus:'APPROVED',approvedRefundAmount:16000};
    permissions.add(P.FINANCE.REFUND_DISBURSEMENT);
    c.selectedCase.set(approved);c.openAction('disburse');c.refundMethod.set('CASH');c.executeAction();
    expect(c.actionError()).toContain('chưa xác nhận phân bổ');
    expect(api.disburseRefund).not.toHaveBeenCalled();
  });
  it.each([60_000, 0])('finalizes canonical return with cash amount %i without bank evidence',cash=>{
    permissions.add(P.FINANCE.REFUND_DISBURSEMENT);
    const debt=110_000-cash;
    const refundAllocations=[{sequenceNo:1,refundMethod:'DEBT_ADJUSTMENT',amount:debt,status:'SETTLED'},
      ...(cash ? [{sequenceNo:2,refundMethod:'CASH',amount:cash,status:'PENDING'}] : [])];
    const approved={...RETURN_CASE,refundStatus:'APPROVED',approvedRefundAmount:110_000,debtAdjustedAmount:debt,remainingRefundAmount:cash,refundAllocations};
    const settled={...approved,refundStatus:'REFUNDED',actualRefundedAmount:110_000,disbursedBy:'test-actor',disbursedAt:'2026-12-20',
      refundAllocations:refundAllocations.map(row=>row.refundMethod==='CASH'?{...row,status:'SETTLED',refundTransactionId:'tx',shiftId:'shift'}:row)};
    api.getReturnCaseById.mockReturnValue(of(settled)); api.disburseRefund.mockReturnValue(of(settled));
    c.selectedCase.set(approved); c.openAction('disburse'); c.executeAction();
    expect(money.listAccounts).not.toHaveBeenCalled();
    expect(api.disburseRefund).toHaveBeenCalledWith('ret-1',{amount:cash,paymentMethod:cash?'CASH':'MANUAL_BANK_TRANSFER',notes:''});
    expect(c.cashPaid(settled)).toBe(cash); expect(notifications.success).toHaveBeenCalledOnce();
    expect(c.remainingRefund(settled)).toBe(cash); // Existing command amount, not display.
    fixture.detectChanges();
    const line = document.body.textContent ?? '';
    expect(line).toMatch(/Còn chi 0 · Thực chi/);
  });
  it('preserves a draft while permissions refresh, without permitting commands',()=>{
    c.isCreateModalOpen.set(true);c.selectedCase.set(RETURN_CASE);merchant.set('');fixture.detectChanges();expect(c.isCreateModalOpen()).toBe(true);expect(c.selectedCase()?.id).toBe('ret-1');expect(c.canApprove(RETURN_CASE)).toBe(false);
  });
  it('clears stale tenant rows and detail when Store changes',()=>{
    c.selectedCase.set(RETURN_CASE);store.set('other');api.getReturnCases.mockReturnValue(of({content:[],totalElements:0}));fixture.detectChanges();expect(c.selectedCase()).toBeNull();expect(c.returnCases()).toEqual([]);
  });
  it('rejects unsafe evidence URLs',()=>{expect(c.evidenceUrl('javascript:alert(1)')).toBeNull();expect(c.evidenceUrl('blob:x')).toBeNull();expect(c.evidenceUrl('https://example.test/e.jpg')).toContain('https://');});
  it('UI button and textarea actually dispatch rejection to the real service contract',async()=>{
    c.selectedCase.set(RETURN_CASE);c.openAction('reject');fixture.detectChanges();await fixture.whenStable();
    const textarea=fixture.nativeElement.querySelector('textarea') as HTMLTextAreaElement;
    expect(textarea).toBeTruthy();textarea.value='Reviewed in UI';textarea.dispatchEvent(new Event('input'));fixture.detectChanges();await fixture.whenStable();
    api.rejectRefund.mockReturnValue(of({...RETURN_CASE,refundStatus:'REJECTED'}));
    const confirm=Array.from(fixture.nativeElement.querySelectorAll('button')).find((b:unknown)=>(b as HTMLElement).textContent?.includes('Xác nhận thực hiện')) as HTMLButtonElement;
    expect(confirm).toBeTruthy();confirm.click();expect(api.rejectRefund).toHaveBeenCalledWith('ret-1',{rejectionReason:'Reviewed in UI'});
  });
  it('does not accept business failure hidden in HTTP 200',()=>{
    api.approveRefund.mockReturnValue(of(RETURN_CASE));c.selectedCase.set(RETURN_CASE);c.openAction('approve');c.executeAction();
    expect(notifications.success).not.toHaveBeenCalled();expect(c.actionError()).toContain('chưa xác nhận');
  });
  it('ignores late list/detail from previous Store',()=>{
    const list=new Subject<unknown>(),detail=new Subject<ReturnCaseResponse>();api.getReturnCases.mockReturnValue(list);c.loadReturnCases();
    api.getReturnCaseById.mockReturnValue(detail);c.openReview(RETURN_CASE);store.set('other');api.getReturnCases.mockReturnValue(of({content:[],totalElements:0}));fixture.detectChanges();
    list.next({content:[RETURN_CASE],totalElements:1});detail.next(RETURN_CASE);expect(c.returnCases()).toEqual([]);expect(c.selectedCase()).toBeNull();
  });
  it('manual bank disbursement requires eligible account and external evidence; legacy permission is insufficient',()=>{
    const approved: ReturnCaseResponse={...RETURN_CASE,refundStatus:'APPROVED',approvedRefundAmount:16000};
    permissions.add('SALES_REFUND_EXECUTE');
    expect(c.canDisburse(approved)).toBe(false);
    permissions.add(P.FINANCE.REFUND_DISBURSEMENT);
    c.selectedCase.set(approved);c.openAction('disburse');expect(c.refundAccounts().map(a=>a.id)).toEqual([bank.id]);c.refundMoneyAccountId.set('foreign');
    c.executeAction();expect(api.disburseRefund).not.toHaveBeenCalled();
    c.refundMoneyAccountId.set(bank.id);c.executeAction();expect(api.disburseRefund).not.toHaveBeenCalled();
    expect(c.actionError()).toContain('mã giao dịch ngân hàng');
  });
  it('submits only the outstanding manual bank amount with explicit evidence and does not claim an unconfirmed payout',()=>{
    const approved: ReturnCaseResponse={...RETURN_CASE,refundStatus:'APPROVED',approvedRefundAmount:16000,debtAdjustedAmount:6000,remainingRefundAmount:10000};
    permissions.add(P.FINANCE.REFUND_DISBURSEMENT);c.selectedCase.set(approved);c.openAction('disburse');
    c.refundExternalReference.set('bank-evidence-1');api.disburseRefund.mockReturnValue(of(approved));c.executeAction();
    expect(api.disburseRefund).toHaveBeenCalledWith('ret-1',{amount:10000,paymentMethod:'MANUAL_BANK_TRANSFER',moneyAccountId:bank.id,externalReference:'bank-evidence-1',notes:''});
    expect(notifications.success).not.toHaveBeenCalled();expect(c.actionError()).toContain('chưa xác nhận');
  });

});
