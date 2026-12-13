import {Injectable,inject} from '@angular/core';
import {map,timeout} from 'rxjs';
import {ApiService} from '../systems/api.service';
import {DraftTaxPage,DraftTaxQuery} from '../../../shared/interfaces/draft-tax-data.interface';
@Injectable({providedIn:'root'})
export class DraftTaxDataService {
  private readonly api=inject(ApiService);private readonly base='/api/v1/orders/tax-data-draft';
  read(q:DraftTaxQuery){return this.api.get<DraftTaxPage>(this.base,{...q}).pipe(timeout(20000),map(p=>{if(!p||!Array.isArray(p.content)||!Number.isSafeInteger(p.totalElements)||p.totalElements<0||p.content.some(r=>r.filingReady!==false||!Array.isArray(r.missingEvidence)))throw new Error('INVALID_DRAFT_EVIDENCE');return p;}));}
  export(q:DraftTaxQuery){return this.api.get<{filename:string;csv:string;exportedRows:number;totalRows:number}>(`${this.base}/export`,{...q}).pipe(timeout(20000));}
}
