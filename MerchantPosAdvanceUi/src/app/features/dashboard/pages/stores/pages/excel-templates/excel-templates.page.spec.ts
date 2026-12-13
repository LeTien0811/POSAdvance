import {TestBed} from '@angular/core/testing';
import {signal} from '@angular/core';
import {provideRouter} from '@angular/router';
import {of,Subject,throwError} from 'rxjs';
import {ExcelTemplatesPage} from './excel-templates.page';
import {ExcelTemplateService} from '../../../../../../core/services/merchants/excel-template.service';
import {StoreManagementService} from '../../../../../../core/services/merchants/store-management.service';
import {AuthorizationFacade} from '../../../../../../core/authorization/authorization.facade';
import {TEST_EXCEL_TEMPLATE} from '../../../../../../shared/interfaces/excel-template.fixture';
import {ExcelTemplateVersion} from '../../../../../../shared/interfaces/excel-template.interface';
describe('Merchant and Store template UI',()=>{
  const owner=signal(true);let api:Record<string,ReturnType<typeof vi.fn>>;
  beforeEach(()=>{
    owner.set(true);api={list:vi.fn().mockReturnValue(of({content:[{version:TEST_EXCEL_TEMPLATE,archivedAt:null,state:'EFFECTIVE'}],totalElements:1})),effective:vi.fn().mockReturnValue(of(TEST_EXCEL_TEMPLATE)),publish:vi.fn(),archive:vi.fn().mockReturnValue(of({status:'ARCHIVE_RECORDED'})),history:vi.fn().mockReturnValue(of([]))};
    TestBed.configureTestingModule({imports:[ExcelTemplatesPage],providers:[provideRouter([]),{provide:ExcelTemplateService,useValue:api},{provide:StoreManagementService,useValue:{getStores:()=>of([])}},{provide:AuthorizationFacade,useValue:{ready:signal(true),isOwner:owner,context:{currentStoreId:signal('store')}}}]});
  });
  it('Owner has list and revision form, preserving old version identity',()=>{
    const f=TestBed.createComponent(ExcelTemplatesPage);f.detectChanges();f.componentInstance.revision(TEST_EXCEL_TEMPLATE);f.detectChanges();
    expect(api['list']).toHaveBeenCalled();expect(f.componentInstance.selected()?.id).toBe('version');expect(f.nativeElement.textContent).toContain('không ghi đè');
  });
  it('Staff cannot call Merchant management, but may request assigned Store form',()=>{
    owner.set(false);const f=TestBed.createComponent(ExcelTemplatesPage);f.detectChanges();f.componentInstance.resolve();expect(api['list']).not.toHaveBeenCalled();expect(api['effective']).toHaveBeenCalledWith('store','SHIFT_CLOSE');
    f.componentInstance.publish();expect(api['publish']).not.toHaveBeenCalled();
  });
  it('never reports publish success before server response',()=>{
    const pending=new Subject<ExcelTemplateVersion>();api['publish'].mockReturnValue(pending);const f=TestBed.createComponent(ExcelTemplatesPage);f.detectChanges();const c=f.componentInstance;
    c.storeIds=['store'];c.validFrom=TEST_EXCEL_TEMPLATE.validFrom;c.file=new File(['zip'],'count.xlsx');c.publish();expect(c.busy()).toBe(true);expect(c.notice()).toBeNull();pending.next(TEST_EXCEL_TEMPLATE);pending.complete();expect(c.notice()).toContain('Server');
  });
  it('expired/unassigned template has an error rather than fallback download',()=>{
    api['effective'].mockReturnValue(throwError(()=>new Error('409 expired')));const f=TestBed.createComponent(ExcelTemplatesPage);f.detectChanges();f.componentInstance.resolve();expect(f.componentInstance.effective()).toBeNull();expect(f.componentInstance.error()).toContain('Không có đúng một mẫu');
  });
  it('clears the old selection when a replacement Excel file is invalid',()=>{
    const f=TestBed.createComponent(ExcelTemplatesPage);f.detectChanges();const c=f.componentInstance;c.file=new File(['zip'],'old.xlsx');c.storeIds=['store'];c.validFrom=TEST_EXCEL_TEMPLATE.validFrom;
    c.choose({target:{files:[new File(['invalid'],'replacement.xlsm')]}} as unknown as Event);expect(c.file).toBeNull();c.publish();
    expect(api['publish']).not.toHaveBeenCalled();expect(c.error()).toContain('Chỉ nhận XLSX');
  });
});
