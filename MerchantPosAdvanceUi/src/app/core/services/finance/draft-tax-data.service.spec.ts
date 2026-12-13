import {TestBed} from '@angular/core/testing';
import {of} from 'rxjs';
import {ApiService} from '../systems/api.service';
import {DraftTaxDataService} from './draft-tax-data.service';
describe('Draft Tax API',()=>{
  it('uses actual read-only endpoint and refuses a filing-ready response',()=>{const get=vi.fn().mockReturnValue(of({content:[{filingReady:true,missingEvidence:[]}],totalElements:1}));TestBed.configureTestingModule({providers:[{provide:ApiService,useValue:{get}}]});let rejected=false;TestBed.inject(DraftTaxDataService).read({storeId:'store',from:'2026-11-16T00:00',to:'2026-11-17T00:00',page:0,size:10}).subscribe({error:()=>rejected=true});expect(rejected).toBe(true);expect(get.mock.calls[0][0]).toBe('/api/v1/orders/tax-data-draft');expect(get.mock.calls[0][1].storeId).toBe('store');});
});
