import {TestBed} from '@angular/core/testing';
import {provideHttpClient,withInterceptors} from '@angular/common/http';
import {HttpTestingController,provideHttpClientTesting} from '@angular/common/http/testing';
import {provideRouter} from '@angular/router';
import {AuthInterceptor} from '../auth.interceptor';
import {WorkspaceRequestContext} from './merchants/workspace-request-context.service';
import {CashShiftService} from './finance/cash-shift.service';
import {ExcelTemplateService} from './merchants/excel-template.service';
import {TaxProfileService} from './merchants/tax-profile.service';
import {DraftTaxDataService} from './finance/draft-tax-data.service';
import {NGXLogger} from './systems/logger.service';
import {TEST_SHIFT} from '../../shared/interfaces/cash-shift.fixture';

// HttpTestingController replaces the transport only. No assertion here proves a running backend/DB.
describe('FS real ApiService + interceptor transport contract',()=>{
  let http:HttpTestingController;
  beforeEach(()=>{TestBed.configureTestingModule({providers:[provideRouter([]),provideHttpClient(withInterceptors([AuthInterceptor])),provideHttpClientTesting(),{provide:NGXLogger,useValue:{debug:vi.fn(),error:vi.fn(),warn:vi.fn()}}]});http=TestBed.inject(HttpTestingController);TestBed.inject(WorkspaceRequestContext).merchantId.set('selected-merchant');});
  afterEach(()=>http.verify());
  it('keeps cashier identity server-owned and sends exact counted decimal/revision through the BFF transport',()=>{
    TestBed.inject(CashShiftService).count(TEST_SHIFT,'31900.0001','Counted').subscribe();const r=http.expectOne(q=>q.url.endsWith(`/api/v1/cash-shifts/${TEST_SHIFT.id}/count`));
    expect(r.request.withCredentials).toBe(true);expect(r.request.headers.get('X-Merchant-Id')).toBe('selected-merchant');expect(r.request.body).toEqual({revision:TEST_SHIFT.revision,counted:'31900.0001',reason:'Counted'});r.flush(TEST_SHIFT);
  });
  it('does not force JSON Content-Type on multipart and preserves a backend rejection',()=>{
    let success=false,error=false;const file=new File(['synthetic test only'],'template.xlsx');TestBed.inject(ExcelTemplateService).publish({kind:'SHIFT_CLOSE',storeIds:['store'],validFrom:'2026-11-16T00:00:00Z',validTo:null,previousVersionId:null},file,'key').subscribe({next:()=>success=true,error:()=>error=true});
    const r=http.expectOne(q=>q.url.endsWith('/api/v1/excel-templates'));expect(r.request.body).toBeInstanceOf(FormData);expect(r.request.body.get('file')).toBe(file);expect(r.request.headers.has('Content-Type')).toBe(false);expect(r.request.headers.get('Idempotency-Key')).toBe('key');r.flush({message:'Template conflict'},{status:409,statusText:'Conflict'});expect(error).toBe(true);expect(success).toBe(false);
  });
  it('unwraps the real tax-profile wrapper and retains pagination parameters',()=>{
    let total=-1;TestBed.inject(TaxProfileService).history(3,10).subscribe(p=>total=p.totalElements);const r=http.expectOne(q=>q.url.endsWith('/api/v1/tax/profiles'));expect(r.request.params.get('page')).toBe('3');r.flush({success:true,data:{content:[],totalElements:21}});expect(total).toBe(21);
  });
  it('never invents a tax export file after a 503',()=>{
    let file=false,error=false;TestBed.inject(DraftTaxDataService).export({storeId:'store',from:'2026-11-16T00:00',to:'2026-11-17T00:00',page:99,size:1}).subscribe({next:()=>file=true,error:()=>error=true});const r=http.expectOne(q=>q.url.endsWith('/api/v1/orders/tax-data-draft/export'));expect(r.request.params.get('storeId')).toBe('store');expect(r.request.params.get('page')).toBe('99');r.flush({message:'Evidence unavailable'},{status:503,statusText:'Unavailable'});expect(file).toBe(false);expect(error).toBe(true);
  });
});
