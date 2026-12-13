import {TestBed} from '@angular/core/testing';
import {of} from 'rxjs';
import {ApiService} from '../systems/api.service';
import {ExcelTemplateService} from './excel-template.service';
import {TEST_EXCEL_TEMPLATE} from '../../../shared/interfaces/excel-template.fixture';
describe('Merchant Excel template API',()=>{
  it('uploads actual file and version metadata, never a client Merchant/actor',()=>{
    const post=vi.fn().mockReturnValue(of(TEST_EXCEL_TEMPLATE));TestBed.configureTestingModule({providers:[{provide:ApiService,useValue:{post}}]});
    const metadata={kind:'SHIFT_CLOSE' as const,storeIds:['store'],validFrom:TEST_EXCEL_TEMPLATE.validFrom,validTo:null,previousVersionId:null};const file=new File(['zip'],'count.xlsx');
    TestBed.inject(ExcelTemplateService).publish(metadata,file,'key').subscribe();expect(post.mock.calls[0][0]).toBe('/api/v1/excel-templates');expect(post.mock.calls[0][1].get('file')).toBe(file);expect(post.mock.calls[0][1].get('metadata')).toBeInstanceOf(Blob);expect(post.mock.calls[0][2].get('Idempotency-Key')).toBe('key');
  });
  it('selects effective version by Store and type through backend',()=>{
    const get=vi.fn().mockReturnValue(of(TEST_EXCEL_TEMPLATE));TestBed.configureTestingModule({providers:[{provide:ApiService,useValue:{get}}]});
    TestBed.inject(ExcelTemplateService).effective('store','STOCK_MONTHLY_COUNT').subscribe();expect(get).toHaveBeenCalledWith('/api/v1/excel-templates/effective',{storeId:'store',kind:'STOCK_MONTHLY_COUNT'});
  });
});
