import { Injectable, inject } from '@angular/core';
import { map, timeout } from 'rxjs';
import { ApiService } from '../systems/api.service';
import { SettlementPage, SettlementQuery } from '../../../shared/interfaces/settlement-evidence.interface';
@Injectable({providedIn: 'root'})
export class SettlementEvidenceService {
  private readonly api = inject(ApiService);
  read(query: SettlementQuery) {
    return this.api.get<SettlementPage>('/api/v1/settlements/reconciliation', {...query}).pipe(timeout(20000), map(page => {
      if (!page || !Array.isArray(page.content) || !Number.isSafeInteger(page.totalElements) || page.totalElements < 0 ||
          page.content.some(r => r.amount !== null && !/^\d+(\.\d+)?$/.test(r.amount))) throw new Error('INVALID_RECONCILIATION_DATA');
      return page;
    }));
  }
  export(query: SettlementQuery) {
    return this.api.get<{filename: string; csv: string; exportedRows: number; totalRows: number}>('/api/v1/settlements/reconciliation/export', {...query}).pipe(timeout(20000));
  }
}
