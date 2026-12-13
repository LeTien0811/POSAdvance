import { TestBed } from '@angular/core/testing';
import { of } from 'rxjs';
import { SettlementEvidenceService } from './settlement-evidence.service';
import { ApiService } from '../systems/api.service';
describe('Settlement evidence API', () => {
  it('forwards Store/date/method/status/page filters to backend', () => {
    const get=vi.fn().mockReturnValue(of({content: [],totalElements: 3,totalPages: 3}));
    TestBed.configureTestingModule({providers: [{provide: ApiService,useValue: {get}}]});
    const query={storeId: 'store',fromDate: '2026-11-01',toDate: '2026-11-16',paymentMethod: 'PAYOS_QR',status: 'UNKNOWN',page: 3,size: 1};
    let total=0;TestBed.inject(SettlementEvidenceService).read(query).subscribe(r=>total=r.totalElements);
    expect(get).toHaveBeenCalledWith('/api/v1/settlements/reconciliation',query);expect(total).toBe(3);
  });
  it('exports from server rather than simulating success', () => {
    const get=vi.fn().mockReturnValue(of({filename: 'page.csv',csv: 'paymentId',exportedRows: 0,totalRows: 0}));
    TestBed.configureTestingModule({providers: [{provide: ApiService,useValue: {get}}]});
    TestBed.inject(SettlementEvidenceService).export({page: 0,size: 10}).subscribe();
    expect(get.mock.calls[0][0]).toBe('/api/v1/settlements/reconciliation/export');
  });
});
