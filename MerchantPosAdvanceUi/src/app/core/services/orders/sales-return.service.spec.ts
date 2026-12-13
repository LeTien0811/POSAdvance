import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting, HttpTestingController } from '@angular/common/http/testing';
import { Router } from '@angular/router';
import { SalesReturnService } from './sales-return.service';
import { ApiService } from '../systems/api.service';
import { NGXLogger } from '../systems/logger.service';
import { AuthorizationInvalidationService } from '../../authorization/authorization-invalidation.service';
import { Subject } from 'rxjs';
import { RETURN_CASE } from '../../../features/dashboard/pages/orders/pages/sales-return-management/sales-return-contract.fixture';

describe('SalesReturnService raw HTTP contract',()=>{
  let service:SalesReturnService; let http:HttpTestingController;
  beforeEach(()=>{
    TestBed.configureTestingModule({providers:[provideHttpClient(),provideHttpClientTesting(),ApiService,SalesReturnService,
      {provide:Router,useValue:{url:'/dashboard/orders/returns',navigate:vi.fn()}},
      {provide:AuthorizationInvalidationService,useValue:{denied:new Subject<number>()}},
      {provide:NGXLogger,useValue:{debug:vi.fn(),info:vi.fn(),warn:vi.fn(),error:vi.fn()}}]});
    service=TestBed.inject(SalesReturnService);http=TestBed.inject(HttpTestingController);
  });
  afterEach(()=>http.verify());
  it('uploads multipart to the exact persisted CaseItem and downloads private bytes',()=>{
    const file=new File(['png'],'proof.png',{type:'image/png'});
    service.uploadEvidence('ret-1','return-item-1',file).subscribe();
    const upload=http.expectOne('/api/v1/returns/ret-1/evidences?itemId=return-item-1');
    expect(upload.request.body.get('file')).toBe(file);expect(upload.request.headers.has('Content-Type')).toBe(false);
    upload.flush({id:'e1',returnCaseId:'ret-1',returnCaseItemId:'return-item-1'});
    service.evidenceContent('ret-1','e1').subscribe();const download=http.expectOne('/api/v1/returns/ret-1/evidences/e1/content');expect(download.request.responseType).toBe('blob');download.flush(new Blob(['png'],{type:'image/png'}));
  });
  it.each(['image/webp','application/pdf'])('rejects unsupported %s evidence before HTTP',type=>{
    let failed=false;service.uploadEvidence('ret-1','line',new File(['data'],'proof',{type})).subscribe({error:()=>failed=true});expect(failed).toBe(true);http.expectNone(r=>r.method==='POST');
  });
  it('uses preliminary route, never final inspection for intake',()=>{
    const body={condition:'MOLDY',faultType:'UNKNOWN',suggestedDisposition:'QUARANTINE',customerReportedAt:'2026-11-21T09:30'} as const;
    service.preliminaryInspection('ret-1','return-item-1',body).subscribe();const req=http.expectOne('/api/v1/returns/ret-1/items/return-item-1/preliminary-inspection');expect(req.request.body).toEqual(body);req.flush(RETURN_CASE);
  });
  it('creates with canonical request and raw response',()=>{
    const payload={orderId:'order-1',reason:'Test',refundRequested:false,items:[{orderItemId:'item-1',requestedQty:1}]};
    let response:unknown;service.createReturnCase(payload).subscribe(v=>response=v);
    const req=http.expectOne('/api/v1/returns');expect(req.request.method).toBe('POST');expect(req.request.body).toEqual(payload);req.flush(RETURN_CASE);expect(response).toEqual(RETURN_CASE);
  });
  it('preserves Spring pagination even on empty out-of-range page',()=>{
    let total=0;service.getReturnCases({storeId:'store-1',page:99,size:10,sort:'requestedAt,desc'}).subscribe(p=>total=p.totalElements);
    const req=http.expectOne(r=>r.url==='/api/v1/returns' && r.params.get('page')==='99');
    req.flush({content:[],totalElements:31,totalPages:4,number:99,size:10});expect(total).toBe(31);
  });
  it('reads canonical detail',()=>{
    service.getReturnCaseById('ret-1').subscribe();const req=http.expectOne('/api/v1/returns/ret-1');expect(req.request.method).toBe('GET');req.flush(RETURN_CASE);
  });
  it.each([
    ['inspect',{condition:'GOOD',faultType:'UNKNOWN',disposition:'RESTOCK'},'/items/return-item-1/inspect'],
    ['approve',{approvedRefundAmount:16000,notes:'Reviewed'},'/approve-refund'],
    ['reject',{rejectionReason:'Insufficient evidence'},'/reject-refund'],
    ['disburse',{amount:16000,paymentMethod:'CASH',notes:'Cash'},'/disburse-refund'],
  ] as const)('maps %s without speculative fields', (action,payload,path)=>{
    const request=action==='inspect'?service.inspectItem('ret-1','return-item-1',payload as never):action==='approve'?service.approveRefund('ret-1',payload as never):action==='reject'?service.rejectRefund('ret-1',payload as never):service.disburseRefund('ret-1',payload as never);
    request.subscribe();const req=http.expectOne('/api/v1/returns/ret-1'+path);expect(req.request.method).toBe('POST');expect(req.request.body).toEqual(payload);req.flush(RETURN_CASE);
  });
  it.each([{data:RETURN_CASE},{success:false,message:'Rejected'}, {...RETURN_CASE,actualRefundedAmount:-1}])('rejects HTTP 200 invalid/wrapped business response',body=>{
    let failed=false;service.approveRefund('ret-1').subscribe({error:()=>failed=true});http.expectOne('/api/v1/returns/ret-1/approve-refund').flush(body);expect(failed).toBe(true);expect(service.isLoading()).toBe(false);
  });
  it('resolves exact code within actual Store via existing Order search, no speculative alias',()=>{
    service.lookupOrder('ORD-TEST','store-1').subscribe();
    http.expectOne(r=>r.url==='/api/v1/orders' && r.params.get('keyword')==='ORD-TEST' && r.params.get('storeId')==='store-1')
      .flush({content:[{id:'order-1',orderCode:'ORD-TEST',storeId:'store-1'}],totalElements:1});
    http.expectOne('/api/v1/orders/order-1').flush({id:'order-1',status:'PAID'});http.expectNone('/api/v1/orders/lookup');
  });
  it('does not select partial or ambiguous code matches',()=>{
    let failed=false;service.lookupOrder('ORD','store-1').subscribe({error:()=>failed=true});
    http.expectOne(r=>r.url==='/api/v1/orders').flush({content:[{id:'o',orderCode:'ORD-OTHER',storeId:'store-1'}],totalElements:1});
    expect(failed).toBe(true);
  });
  it('looks up UUID Order using real existing route',()=>{
    const id='11111111-1111-4111-8111-111111111111';service.lookupOrder(id).subscribe();http.expectOne('/api/v1/orders/'+id).flush({id,status:'PAID'});
  });
  it('propagates denial and resets loading without retry',()=>{
    let status=0;service.rejectRefund('ret-1',{rejectionReason:'Reason'}).subscribe({error:e=>status=e.status});http.expectOne('/api/v1/returns/ret-1/reject-refund').flush({}, {status:403,statusText:'Forbidden'});expect(status).toBe(403);expect(service.isLoading()).toBe(false);
  });
});
