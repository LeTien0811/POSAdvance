import { TestBed, ComponentFixture } from '@angular/core/testing';
import { of, Subject, throwError } from 'rxjs';
import { SalesReturnModalComponent } from './sales-return-modal.component';
import { SalesReturnService } from '../../../../../../core/services/orders/sales-return.service';
import { StoreContextService } from '../../../../../../core/services/merchants/store-context.service';
import { AuthorizationFacade } from '../../../../../../core/authorization/authorization.facade';
import { NotificationService } from '../../../../../../core/notifications/notification.service';
import { NGXLogger } from '../../../../../../core/services/systems/logger.service';
import { RETURN_CASE } from '../../pages/sales-return-management/sales-return-contract.fixture';
import { OrderResponse } from '../../../../../../shared/interfaces/order.interface';
import { ReturnCaseResponse } from '../../../../../../shared/interfaces/sales-return.interface';

describe('Sales Return wizard live contract (offline)',()=>{
  let c:SalesReturnModalComponent;let fixture:ComponentFixture<SalesReturnModalComponent>;
  const allowed=vi.fn();const api={lookupOrder:vi.fn(),createReturnCase:vi.fn(),inspectItem:vi.fn(),preliminaryInspection:vi.fn(),uploadEvidence:vi.fn(),getReturnCaseById:vi.fn()};
  const notice={info:vi.fn(),success:vi.fn()};
  const order:OrderResponse={id:'order-1',orderCode:'ORD-TEST',storeId:'store-1',status:'PAID',paymentMethod:'CASH',totalAmount:16000,createdAt:'2026-11-20T08:00:00',items:[{id:'order-item-1',merchantProductId:'product-1',productName:'Synthetic',sku:'TEST',baseUnit:'pcs',quantity:2,unitPrice:16000,lineTotal:32000}]};
  beforeEach(async()=>{
    vi.clearAllMocks();allowed.mockReturnValue(true);api.lookupOrder.mockReturnValue(of(order));api.createReturnCase.mockReturnValue(of(RETURN_CASE));api.preliminaryInspection.mockReturnValue(of(RETURN_CASE));api.getReturnCaseById.mockReturnValue(of(RETURN_CASE));
    await TestBed.configureTestingModule({imports:[SalesReturnModalComponent],providers:[
      {provide:SalesReturnService,useValue:api},{provide:StoreContextService,useValue:{currentStoreId:()=> 'store-1'}},
      {provide:AuthorizationFacade,useValue:{canAtStore:allowed}}, {provide:NotificationService,useValue:notice},
      {provide:NGXLogger,useValue:{error:vi.fn(),info:vi.fn()}}
    ]}).compileComponents();fixture=TestBed.createComponent(SalesReturnModalComponent);c=fixture.componentInstance;fixture.componentRef.setInput('isOpen',true);fixture.detectChanges();
  });
  function choose(){c.searchInput.set('11111111-1111-4111-8111-111111111111');c.lookupOrder();c.updateItemQuantity(0,1);}
  it('renders five-step template and loads paid Order snapshot',()=>{choose();fixture.detectChanges();expect(c.step()).toBe(2);expect(c.returnItems()[0].proposedDisposition).toBe('PENDING');expect(c.returnItems()[0].faultAssessment).toBe('UNKNOWN');expect(fixture.nativeElement.textContent).toContain('sơ bộ');});
  it.each(['AWAITING_PAYMENT','CANCELLED'])('denies unpaid %s',status=>{api.lookupOrder.mockReturnValue(of({...order,status}));choose();expect(c.step()).toBe(1);});
  it('denies missing Store capability and foreign Store',()=>{allowed.mockReturnValue(false);choose();expect(c.matchedOrder()).toBeNull();allowed.mockReturnValue(true);api.lookupOrder.mockReturnValue(of({...order,storeId:'foreign'}));choose();expect(c.matchedOrder()).toBeNull();});
  it('rejects missing OrderItem snapshot ID rather than substituting Product ID',()=>{api.lookupOrder.mockReturnValue(of({...order,items:[{...order.items![0],id:''}]}));choose();expect(c.matchedOrder()).toBeNull();});
  it('requires selection and prevents nonfinite/over-limit quantity',()=>{c.searchInput.set('uuid');c.lookupOrder();c.goToStep3();expect(c.step()).toBe(2);c.updateItemQuantity(0,NaN);expect(c.returnItems()[0].quantity).toBe(0);c.updateItemQuantity(0,99);expect(c.returnItems()[0].quantity).toBe(2);});
  it('prevents MOLDY restock proposal',()=>{choose();c.updateItemCondition(0,'MOLDY');c.updateItemDisposition(0,'RESTOCK');expect(c.returnItems()[0].proposedDisposition).not.toBe('RESTOCK');});
  it('creates exact canonical payload and keeps inspection drafts separate',()=>{
    choose();c.updateItemCondition(0,'DAMAGED');c.updateItemDisposition(0,'QUARANTINE');c.updateItemNotes(0,'Draft note');c.refundRequested.set(false);c.submitSalesReturn();
    expect(api.createReturnCase).toHaveBeenCalledWith({orderId:'order-1',reason:'Khách hàng yêu cầu đổi trả sản phẩm',refundRequested:false,items:[{orderItemId:'order-item-1',requestedQty:1,merchantProductId:'product-1',lotId:undefined}]});
    expect(api.inspectItem).not.toHaveBeenCalled();expect(c.createdReturnCase()?.refundStatus).toBe('PENDING_APPROVAL');expect(c.createdReturnCase()?.actualRefundedAmount).toBe(0);
    c.submitSalesReturn();expect(api.createReturnCase).toHaveBeenCalledTimes(1);
  });
  it('keeps created Case when a draft has no file and never recreates it',()=>{choose();c.returnItems.update(items=>items.map(i=>({...i,photos:[{id:'photo',fileName:'test.jpg',fileUrl:'blob:local',isUploaded:false,uploadedAt:'now'}]})));c.submitSalesReturn();c.submitSalesReturn();expect(api.createReturnCase).toHaveBeenCalledTimes(1);expect(c.createdReturnCase()?.id).toBe('ret-1');expect(c.errorMessage()).toContain('đã được tạo');});
  it('persists preliminary data using CaseItem IDs and never calls final inspection',()=>{
    choose();c.submitSalesReturn();expect(api.preliminaryInspection).toHaveBeenCalledWith('ret-1','return-item-1',expect.objectContaining({condition:'GOOD',faultType:'UNKNOWN',suggestedDisposition:'PENDING'}));expect(api.inspectItem).not.toHaveBeenCalled();expect(c.detailsIncomplete()).toBe(false);
  });
  it('retains same Case and uploaded photos on a known preliminary failure',()=>{
    choose();const file=new File(['png'],'test.png',{type:'image/png'});
    c.returnItems.update(items=>items.map(i=>({...i,photos:[{id:'photo',file,fileName:'test.png',fileUrl:'blob:local',isUploaded:false,uploadedAt:'now'}]})));
    api.uploadEvidence.mockReturnValue(of({id:'e',returnCaseId:'ret-1',returnCaseItemId:'return-item-1'}));api.preliminaryInspection.mockReturnValueOnce(throwError(()=>({status:400}))).mockReturnValue(of(RETURN_CASE));
    c.submitSalesReturn();expect(c.detailsIncomplete()).toBe(true);c.completeIntakeDetails();expect(api.createReturnCase).toHaveBeenCalledTimes(1);expect(api.uploadEvidence).toHaveBeenCalledTimes(1);expect(c.detailsIncomplete()).toBe(false);
  });
  it('reopening an incomplete Case resumes it rather than clearing its identity',()=>{
    choose();api.preliminaryInspection.mockReturnValue(throwError(()=>({status:400})));c.submitSalesReturn();c.onCancel();c.resetWizard();c.submitSalesReturn();expect(c.createdReturnCase()?.id).toBe('ret-1');expect(c.detailsIncomplete()).toBe(true);expect(api.createReturnCase).toHaveBeenCalledTimes(1);
  });
  it('blocks in-flight duplicate and timeout resubmission',()=>{choose();const response=new Subject<ReturnCaseResponse>();api.createReturnCase.mockReturnValue(response);c.submitSalesReturn();c.submitSalesReturn();expect(api.createReturnCase).toHaveBeenCalledTimes(1);response.error({status:0});c.submitSalesReturn();expect(api.createReturnCase).toHaveBeenCalledTimes(1);expect(c.submissionUncertain()).toBe(true);});
  it('403 does not create success or advance wizard',()=>{choose();api.createReturnCase.mockReturnValue(throwError(()=>({status:403})));c.submitSalesReturn();expect(c.createdReturnCase()).toBeNull();expect(notice.success).not.toHaveBeenCalled();expect(c.isSubmitting()).toBe(false);});
});
