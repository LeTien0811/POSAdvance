import { Injectable, inject } from '@angular/core';
import { HttpHeaders } from '@angular/common/http';
import { timeout } from 'rxjs';
import { ApiService } from '../systems/api.service';
import { CashShift, CashShiftCapability, CashShiftReview, CashFunding, FloatDefault, FundingRequest } from '../../../shared/interfaces/cash-shift.interface';
@Injectable({providedIn:'root'})
export class CashShiftService {
  private readonly api=inject(ApiService);private readonly base='/api/v1/cash-shifts';
  capability(storeId:string){return this.api.get<CashShiftCapability>(`${this.base}/capability`,{storeId}).pipe(timeout(20000));}
  list(storeId:string,managerView:boolean,page:number,size:number){return this.api.get<{content:CashShift[];totalElements:number}>(this.base,{storeId,managerView,page,size}).pipe(timeout(20000));}
  pending(storeId:string,managerView:boolean,page:number,size:number){return this.api.get<{content: {id:string;cashierId:string|null;orderId:string;amount:string;occurredAt:string;reason:string}[];totalElements:number}>(`${this.base}/unassigned`,{storeId,managerView,page,size}).pipe(timeout(20000));}
  read(id:string){return this.api.get<CashShift>(`${this.base}/${id}`).pipe(timeout(20000));}
  open(storeId:string,businessDate:string,key:string){return this.api.post<CashShift>(this.base,{storeId,businessDate},this.key(key)).pipe(timeout(20000));}
  refresh(s:CashShift){return this.api.post<CashShift>(`${this.base}/${s.id}/refresh`,{revision:s.revision}).pipe(timeout(20000));}
  count(s:CashShift,counted:string,reason:string){return this.api.post<CashShift>(`${this.base}/${s.id}/count`,{revision:s.revision,counted,reason}).pipe(timeout(20000));}
  close(s:CashShift,key:string,lastCustomerHandled:boolean){return this.api.post<CashShift>(`${this.base}/${s.id}/close`,{revision:s.revision,lastCustomerHandled},this.key(key)).pipe(timeout(20000));}
  reviews(id:string){return this.api.get<CashShiftReview[]>(`${this.base}/${id}/reviews`).pipe(timeout(20000));}
  review(id:string,decision:string,reason:string,key:string){return this.api.post<CashShiftReview>(`${this.base}/${id}/reviews`,{decision,reason},this.key(key)).pipe(timeout(20000));}
  workbook(id:string){return this.api.get<{filename:string;contentType:string;base64:string}>(`${this.base}/${id}/workbook`).pipe(timeout(20000));}
  upload(id:string,file:File){const form=new FormData();form.append('file',file);return this.api.post<CashShift>(`${this.base}/${id}/workbook`,form).pipe(timeout(20000));}
  funding(id:string){return this.api.get<CashFunding[]>(`${this.base}/${id}/funding`).pipe(timeout(20000));}
  proposeFunding(id:string,body:FundingRequest,key:string){return this.api.post<CashFunding>(`${this.base}/${id}/funding`,body,this.key(key)).pipe(timeout(20000));}
  confirmFunding(id:string,fundingId:string,receivedAmount:number){return this.api.post<CashShift>(`${this.base}/${id}/funding/${fundingId}/confirm`,{receivedAmount}).pipe(timeout(20000));}
  floatDefault(storeId:string){return this.api.get<FloatDefault|null>(`${this.base}/store/${encodeURIComponent(storeId)}/float-default`).pipe(timeout(20000));}
  configureFloat(storeId:string,revision:number,amount:number,currencyCode:string){return this.api.put<FloatDefault>(`${this.base}/store/${encodeURIComponent(storeId)}/float-default`,{revision,amount,currencyCode}).pipe(timeout(20000));}
  private key(key:string){return new HttpHeaders().set('Idempotency-Key',key);}
}
