import {Injectable,inject} from '@angular/core';
import {HttpHeaders} from '@angular/common/http';
import {map,timeout} from 'rxjs';
import {ApiService} from '../systems/api.service';
import {TaxApiResponse,TaxProfileDraft,TaxProfileVersion,TaxProfileTimeline} from '../../../shared/interfaces/tax-profile.interface';
@Injectable({providedIn:'root'})
export class TaxProfileService {
  private readonly api=inject(ApiService);private readonly base='/api/v1/tax/profiles';
  private data<T>(r:TaxApiResponse<T>):T{if(!r.success||r.data==null)throw new Error(r.errorCode??'Tax response unavailable');return r.data;}
  history(page:number,size:number){return this.api.get<TaxApiResponse<{content:TaxProfileVersion[];totalElements:number}>>(this.base,{page,size}).pipe(timeout(20000),map(r=>this.data(r)));}
  inherited(storeId:string,at:string){return this.api.get<TaxApiResponse<TaxProfileVersion>>(`${this.base}/stores/${encodeURIComponent(storeId)}`,{at}).pipe(timeout(20000),map(r=>this.data(r)));}
  timeline(){return this.api.get<TaxApiResponse<TaxProfileTimeline>>(`${this.base}/timeline`).pipe(timeout(20000),map(r=>this.data(r)));}
  save(draft:TaxProfileDraft,previous:string|null,key:string){const headers=new HttpHeaders().set('Idempotency-Key',key);return (previous?this.api.put<TaxApiResponse<TaxProfileVersion>>(`${this.base}/${encodeURIComponent(previous)}`,draft,headers):this.api.post<TaxApiResponse<TaxProfileVersion>>(this.base,draft,headers)).pipe(timeout(20000),map(r=>this.data(r)));}
}
