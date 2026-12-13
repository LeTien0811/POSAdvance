import { Injectable, inject } from '@angular/core';
import { Observable, defer, from } from 'rxjs';
import { concatMap, switchMap, tap, toArray } from 'rxjs/operators';
import { SalesReturnService } from './sales-return.service';
import { ClientReturnItemDraft, ReturnCaseResponse } from '../../../shared/interfaces/sales-return.interface';

/** Per-wizard progress. Retrying details never creates another ReturnCase. */
@Injectable()
export class ReturnIntakeCoordinator {
  private readonly api = inject(SalesReturnService);
  private readonly savedPhotos = new Set<string>();
  private readonly savedInspections = new Set<string>();
  complete(c: ReturnCaseResponse, drafts: ClientReturnItemDraft[]): Observable<ReturnCaseResponse> {
    const jobs: (() => Observable<unknown>)[] = [];
    for (const draft of drafts.filter(d => d.quantity > 0)) {
      const line = c.items.find(i => i.orderItemId === draft.orderItemId);
      if (!line) throw new Error('Server không trả dòng hàng tương ứng. Giữ mã hồ sơ và tải lại để đối chiếu.');
      for (const photo of draft.photos) {
        const key = `${c.id}:${photo.id}`;
        if (this.savedPhotos.has(key)) continue;
        if (!photo.file) throw new Error('Ảnh bản nháp không còn nội dung. Chọn lại ảnh hoặc tiếp tục bằng mã hồ sơ đã tạo.');
        jobs.push(() => this.api.uploadEvidence(c.id, line.id, photo.file!).pipe(tap(() => this.savedPhotos.add(key))));
      }
      const request = {condition: draft.condition, faultType: draft.faultAssessment, notes: draft.conditionNotes,
        suggestedDisposition: draft.proposedDisposition, customerReportedAt: draft.customerReportedAt || undefined};
      const key = `${c.id}:${line.id}:${JSON.stringify(request)}`;
      if (!this.savedInspections.has(key)) jobs.push(() => this.api.preliminaryInspection(c.id, line.id, request).pipe(tap(() => this.savedInspections.add(key))));
    }
    return from(jobs).pipe(concatMap(job => defer(job)), toArray(), switchMap(() => this.api.getReturnCaseById(c.id)));
  }
}
