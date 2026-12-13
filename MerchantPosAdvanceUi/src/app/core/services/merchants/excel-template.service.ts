import {Injectable,inject} from '@angular/core';
import {HttpHeaders} from '@angular/common/http';
import {timeout} from 'rxjs';
import {ApiService} from '../systems/api.service';
import {ExcelTemplateKind,ExcelTemplateView,ExcelTemplatePublish,ExcelTemplateDownload,ExcelTemplateVersion} from '../../../shared/interfaces/excel-template.interface';
@Injectable({providedIn:'root'})
export class ExcelTemplateService {
  private readonly api=inject(ApiService);private readonly base='/api/v1/excel-templates';
  list(page:number,size:number,kind?:ExcelTemplateKind){return this.api.get<{content:ExcelTemplateView[];totalElements:number}>(this.base,{page,size,...(kind?{kind}:{})}).pipe(timeout(20000));}
  publish(metadata:ExcelTemplatePublish,file:File,key:string){const form=new FormData();form.append('metadata',new Blob([JSON.stringify(metadata)],{type:'application/json'}));form.append('file',file);return this.api.post<ExcelTemplateVersion>(this.base,form,new HttpHeaders().set('Idempotency-Key',key)).pipe(timeout(20000));}
  archive(id:string,reason:string,key:string){return this.api.post<{status:string}>(`${this.base}/${id}/archive`,{reason},new HttpHeaders().set('Idempotency-Key',key)).pipe(timeout(20000));}
  history(id:string){return this.api.get<Record<string,unknown>[]>(`${this.base}/${id}/history`).pipe(timeout(20000));}
  downloadOwner(id:string){return this.api.get<ExcelTemplateDownload>(`${this.base}/${id}/download`).pipe(timeout(20000));}
  effective(storeId:string,kind:ExcelTemplateKind){return this.api.get<ExcelTemplateVersion>(`${this.base}/effective`,{storeId,kind}).pipe(timeout(20000));}
  downloadStore(storeId:string,kind:ExcelTemplateKind){return this.api.get<ExcelTemplateDownload>(`${this.base}/effective/download`,{storeId,kind}).pipe(timeout(20000));}
}
