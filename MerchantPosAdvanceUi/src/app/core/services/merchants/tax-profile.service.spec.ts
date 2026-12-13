import {TestBed} from '@angular/core/testing';
import {of} from 'rxjs';
import {ApiService} from '../systems/api.service';
import {TaxProfileService} from './tax-profile.service';
import {TaxProfileDraft} from '../../../shared/interfaces/tax-profile.interface';
describe('Tax profile real API contract',()=>{
  it('sends draft only, retains idempotency and unwraps server response',()=>{const post=vi.fn().mockReturnValue(of({success:true,data:{versionId:'v1',approvalStatus:'DRAFT'}}));TestBed.configureTestingModule({providers:[{provide:ApiService,useValue:{post}}]});const s=TestBed.inject(TaxProfileService);let version='';s.save({taxpayerId:'taxpayer'} as TaxProfileDraft,null,'same-key').subscribe(v=>version=v.versionId);expect(version).toBe('v1');expect(post.mock.calls[0][1]).toEqual({taxpayerId:'taxpayer'});expect(post.mock.calls[0][2].get('Idempotency-Key')).toBe('same-key');});
  it('requests inheritance from backend with Store and time; rejects a failed wrapper',()=>{const get=vi.fn().mockReturnValue(of({success:false,errorCode:'TAX_PROFILE_MISSING'}));TestBed.configureTestingModule({providers:[{provide:ApiService,useValue:{get}}]});let denied=false;TestBed.inject(TaxProfileService).inherited('store','2026-11-16T00:00:00Z').subscribe({error:()=>denied=true});expect(denied).toBe(true);expect(get).toHaveBeenCalledWith('/api/v1/tax/profiles/stores/store',{at:'2026-11-16T00:00:00Z'});});
});
