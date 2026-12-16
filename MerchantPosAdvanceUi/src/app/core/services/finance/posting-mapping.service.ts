import { Injectable, inject } from '@angular/core';
import { timeout } from 'rxjs';
import { ApiService } from '../systems/api.service';
import {
  CreatePostingAccountMapping, PostingAccountMapping,
} from '../../../shared/interfaces/posting-mapping.interface';

/** Mapping ghi sổ (ACCOUNTING_LEDGER_MANAGEMENT phía server); không gửi merchantId. */
@Injectable({ providedIn: 'root' })
export class PostingMappingService {
  private readonly api = inject(ApiService);
  list() {
    return this.api.get<PostingAccountMapping[]>('/api/v1/accounting/posting-mappings')
      .pipe(timeout(20000));
  }
  create(body: CreatePostingAccountMapping) {
    return this.api.post<PostingAccountMapping>('/api/v1/accounting/posting-mappings', body)
      .pipe(timeout(20000));
  }
  approve(id: string) {
    return this.api.post<PostingAccountMapping>(
      `/api/v1/accounting/posting-mappings/${id}/approve`, {}).pipe(timeout(20000));
  }
  /** Thu hồi bản APPROVED; lịch sử giữ nguyên, ghi sổ mới không dùng bản đã thu hồi. */
  retire(id: string) {
    return this.api.post<PostingAccountMapping>(
      `/api/v1/accounting/posting-mappings/${id}/retire`, {}).pipe(timeout(20000));
  }
}
