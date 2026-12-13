import {TestBed} from '@angular/core/testing';
import {signal} from '@angular/core';
import {provideRouter} from '@angular/router';
import {of,throwError} from 'rxjs';
import {DraftTaxDataPage} from './draft-tax-data.page';
import {DraftTaxDataService} from '../../../../../../core/services/finance/draft-tax-data.service';
import {AuthorizationFacade} from '../../../../../../core/authorization/authorization.facade';
describe('Draft tax evidence UI',()=>{
  let api:Record<string,ReturnType<typeof vi.fn>>;const permitted=signal(true);
  beforeEach(()=>{permitted.set(true);api={read:vi.fn().mockReturnValue(of({content:[],totalElements:0})),export:vi.fn()};TestBed.configureTestingModule({imports:[DraftTaxDataPage],providers:[provideRouter([]),{provide:DraftTaxDataService,useValue:api},{provide:AuthorizationFacade,useValue:{ready:signal(true),can:()=>permitted(),context:{currentStoreId:signal('store')}}}]});});
  it('requires explicit date window and does not pretend an empty query is a tax-free period',()=>{const f=TestBed.createComponent(DraftTaxDataPage);f.detectChanges();f.componentInstance.load();expect(api['read']).not.toHaveBeenCalled();expect(f.nativeElement.textContent).toContain('NOT FILING READY');expect(f.componentInstance.error()).toContain('chưa phải kỳ khai thuế');});
  it('permission denial prevents data loading and export',()=>{permitted.set(false);const f=TestBed.createComponent(DraftTaxDataPage);f.detectChanges();const c=f.componentInstance;c.from='2026-11-16T00:00';c.to='2026-11-17T00:00';c.load();c.export();expect(api['read']).not.toHaveBeenCalled();expect(api['export']).not.toHaveBeenCalled();});
  it('shows server failure without inventing zero liability',()=>{api['read'].mockReturnValue(throwError(()=>new Error('503')));const f=TestBed.createComponent(DraftTaxDataPage);f.detectChanges();const c=f.componentInstance;c.from='2026-11-16T00:00';c.to='2026-11-17T00:00';c.load();expect(c.error()).toContain('không suy số thuế 0');expect(c.rows()).toEqual([]);expect(c.notice()).toBeNull();});
  it('shows persisted amounts, missing evidence and a real Order drilldown',()=>{api['read'].mockReturnValue(of({content:[{orderId:'order-1',orderCode:'ORD',storeId:'store',currencyCode:'VND',customerPayable:'16000',orderCreatedAt:'2026-11-16T09:00',status:'PAID',taxCalculationStatus:'UNCLASSIFIED_LEGACY',lines:[],payments:[],missingEvidence:['PROFILE_MISSING'],filingReady:false}],totalElements:1}));const f=TestBed.createComponent(DraftTaxDataPage);f.detectChanges();const c=f.componentInstance;c.from='2026-11-16T00:00';c.to='2026-11-17T00:00';c.load();f.detectChanges();expect(c.incomplete()).toBe(1);expect(f.nativeElement.textContent).toContain('16.000');expect(f.nativeElement.querySelector('a').getAttribute('href')).toContain('/dashboard/orders/detail/order-1');});
});
