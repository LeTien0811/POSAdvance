import { TestBed } from '@angular/core/testing';
import { of } from 'rxjs';
import { CashShiftService } from './cash-shift.service';
import { ApiService } from '../systems/api.service';
import { TEST_SHIFT } from '../../../shared/interfaces/cash-shift.fixture';
describe('Cash shift API contract',()=>{
  it('keeps server revision and close key, never sends a caller-selected cashier',()=>{
    const post=vi.fn().mockReturnValue(of(TEST_SHIFT));TestBed.configureTestingModule({providers:[{provide:ApiService,useValue:{post}}]});
    const service=TestBed.inject(CashShiftService);service.open('store','2026-11-16','key').subscribe();service.close(TEST_SHIFT,'close-key',true).subscribe();
    expect(post.mock.calls[0][1]).toEqual({storeId:'store',businessDate:'2026-11-16'});
    expect(post.mock.calls[1][1]).toEqual({revision:0,lastCustomerHandled:true});expect(post.mock.calls[1][2].get('Idempotency-Key')).toBe('close-key');
  });
  it('uploads real FormData and gets a server workbook instead of a fake toast',()=>{
    const post=vi.fn().mockReturnValue(of(TEST_SHIFT)),get=vi.fn().mockReturnValue(of({base64:'UEs=',filename:'count.xlsx'}));
    TestBed.configureTestingModule({providers:[{provide:ApiService,useValue:{post,get}}]});const s=TestBed.inject(CashShiftService);const file=new File(['bytes'],'count.xlsx');
    s.upload('shift',file).subscribe();expect(post.mock.calls[0][1].get('file')).toBe(file);s.workbook('shift').subscribe();expect(get).toHaveBeenCalledWith('/api/v1/cash-shifts/shift/workbook');
  });
});

describe('Cash funding transport',()=>{
  it('preserves proposal key, exact confirm DTO, default revision and real paths',()=>{
    const post=vi.fn().mockReturnValue(of({})),get=vi.fn().mockReturnValue(of(null)),put=vi.fn().mockReturnValue(of({}));
    TestBed.configureTestingModule({providers:[{provide:ApiService,useValue:{post,get,put}}]});const api=TestBed.inject(CashShiftService);
    const body={kind:'CASH_IN' as const,amount:16000,currencyCode:'VND',note:'Top up'};
    api.proposeFunding('shift',body,'stable-key').subscribe();api.confirmFunding('shift','fund',16000).subscribe();api.funding('shift').subscribe();api.floatDefault('store').subscribe();api.configureFloat('store',3,50000,'VND').subscribe();
    expect(post.mock.calls[0][0]).toBe('/api/v1/cash-shifts/shift/funding');expect(post.mock.calls[0][1]).toEqual(body);expect(post.mock.calls[0][2].get('Idempotency-Key')).toBe('stable-key');expect(post.mock.calls[1][1]).toEqual({receivedAmount:16000});
    expect(get).toHaveBeenCalledWith('/api/v1/cash-shifts/store/store/float-default');expect(put).toHaveBeenCalledWith('/api/v1/cash-shifts/store/store/float-default',{revision:3,amount:50000,currencyCode:'VND'});
  });
});
