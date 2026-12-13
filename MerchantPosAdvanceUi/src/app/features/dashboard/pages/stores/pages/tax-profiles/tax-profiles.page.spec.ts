import {TestBed} from '@angular/core/testing';
import {signal} from '@angular/core';
import {of,Subject,throwError} from 'rxjs';
import {TaxProfilesPage} from './tax-profiles.page';
import {TaxProfileService} from '../../../../../../core/services/merchants/tax-profile.service';
import {AuthorizationFacade} from '../../../../../../core/authorization/authorization.facade';
import {TaxProfileVersion} from '../../../../../../shared/interfaces/tax-profile.interface';
describe('Tax configuration guarded UI',()=>{
  let api:Record<string,ReturnType<typeof vi.fn>>;const allowed=signal(true);
  beforeEach(()=>{allowed.set(true);api={history:vi.fn().mockReturnValue(of({content:[],totalElements:0})),timeline:vi.fn().mockReturnValue(of({entries:[],revision:0})),inherited:vi.fn().mockReturnValue(throwError(()=>new Error('422'))),save:vi.fn()};TestBed.configureTestingModule({imports:[TaxProfilesPage],providers:[{provide:TaxProfileService,useValue:api},{provide:AuthorizationFacade,useValue:{ready:signal(true),can:()=>allowed(),context:{currentStoreId:signal('store')}}}]});});
  it('shows missing evidence and OFF; never presents an activation or NO_TAX action',()=>{const f=TestBed.createComponent(TaxProfilesPage);f.detectChanges();expect(f.nativeElement.textContent).toContain('Live Tax Checkout OFF');expect(f.nativeElement.textContent).toContain('Không dùng thuế 0');expect(f.nativeElement.querySelector('option[value=NO_TAX]')).toBeNull();});
  it('does not query data without read permission',()=>{allowed.set(false);const f=TestBed.createComponent(TaxProfilesPage);f.detectChanges();expect(api['history']).not.toHaveBeenCalled();expect(api['inherited']).not.toHaveBeenCalled();});
  it('separates household classification from enterprise pricing and waits for server',()=>{const result=new Subject<TaxProfileVersion>();api['save'].mockReturnValue(result);const f=TestBed.createComponent(TaxProfilesPage);f.detectChanges();const c=f.componentInstance;c.draft={...c.draft,taxpayerId:'payer',taxCode:'code',legalName:'Legal',taxpayerType:'HOUSEHOLD_BUSINESS',effectiveFrom:'2026-11-16T00:00:00Z',changeReason:'Review'};c.classification();expect(c.draft.calculationMethod).toBe('DIRECT_METHOD');expect(c.draft.directTaxBasis).toBe('TURNOVER');c.save();expect(c.notice()).toBeNull();expect(c.busy()).toBe(true);result.next({...c.draft,versionId:'v1',merchantId:'m',approvalStatus:'DRAFT',supersedesVersionId:null,createdAt:'now'});result.complete();expect(c.notice()).toContain('chưa kích hoạt');});
  it('cannot revise an approved historical profile',()=>{const f=TestBed.createComponent(TaxProfilesPage);f.detectChanges();f.componentInstance.revise({versionId:'approved',approvalStatus:'APPROVED'} as TaxProfileVersion);expect(f.componentInstance.previous).toBeNull();expect(api['save']).not.toHaveBeenCalled();});
});
