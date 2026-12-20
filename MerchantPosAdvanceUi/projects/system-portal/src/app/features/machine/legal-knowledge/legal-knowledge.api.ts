import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { inject, Injectable, InjectionToken } from '@angular/core';
import { map, Observable, throwError } from 'rxjs';
import { environment } from '../../../core/environment';

export interface LegalDocumentUpload {
  readonly file: File;
  readonly title: string;
  readonly documentNumber: string;
  readonly issuingAuthority: string;
  readonly sourceUrl: string;
  readonly effectiveFrom: string;
  readonly effectiveTo: string;
}

export interface LegalDocumentUploadReceipt {
  readonly documentId: string;
  readonly revisionId: string;
  readonly reviewStatus: 'PENDING_REVIEW';
}

/** Nạp tài liệu riêng tư chỉ qua same-origin BFF: không gửi file tới URL cấu hình khác origin. */
export const LEGAL_UPLOAD_SAME_ORIGIN = new InjectionToken<boolean>('LEGAL_UPLOAD_SAME_ORIGIN', {
  providedIn: 'root',
  factory: () => environment.machineServiceConfigured && environment.machineServiceUrl === '',
});

class LegalUploadConfigurationError extends Error {}

@Injectable({ providedIn: 'root' })
export class LegalKnowledgeApi {
  private readonly http = inject(HttpClient);
  private readonly enabled = inject(LEGAL_UPLOAD_SAME_ORIGIN);

  upload(input: LegalDocumentUpload): Observable<LegalDocumentUploadReceipt> {
    if (!this.enabled) {
      return throwError(() => new LegalUploadConfigurationError(
        'Chưa cấu hình nạp văn bản qua Gateway cùng origin. Kiểm tra cấu hình Machine Service.',
      ));
    }
    const body = new FormData();
    body.append('file', input.file);
    body.append('title', input.title.trim());
    body.append('knowledgeKind', 'LEGAL');
    const fields = {
      documentNumber: input.documentNumber,
      issuingAuthority: input.issuingAuthority,
      sourceUrl: input.sourceUrl,
      effectiveFrom: input.effectiveFrom,
      effectiveTo: input.effectiveTo,
    };
    for (const [key, raw] of Object.entries(fields)) {
      const value = raw.trim();
      if (value) body.append(key, value);
    }
    // Để browser tự đặt multipart boundary và dùng XSRF/session interceptor hiện có.
    return this.http.post<{ data?: Partial<LegalDocumentUploadReceipt> }>(
      '/api/v1/legal-documents', body, { observe: 'response' },
    ).pipe(map(response => {
      const entry = response.body?.data;
      if (response.status !== 201 || typeof entry?.documentId !== 'string' || !entry.documentId
        || typeof entry.revisionId !== 'string' || !entry.revisionId
        || entry.reviewStatus !== 'PENDING_REVIEW') {
        throw new Error('Chưa xác nhận được văn bản ở trạng thái Chờ duyệt. Tải lại danh sách trước khi thử lại.');
      }
      return {
        documentId: entry.documentId, revisionId: entry.revisionId, reviewStatus: entry.reviewStatus,
      };
    }));
  }
}

export function describeLegalUploadError(error: unknown): string {
  if (!(error instanceof HttpErrorResponse)) {
    return error instanceof Error ? error.message : 'Không nạp được văn bản.';
  }
  if (error.status === 401) return 'Phiên đã hết hạn. Đăng nhập lại để tiếp tục.';
  if (error.status === 403) return 'Không được phép nạp văn bản. Kiểm tra quyền nạp tri thức và phiên System.';
  if (error.status === 413) return 'Tệp vượt quá giới hạn nạp của máy chủ.';
  if (error.status === 404 || error.status === 405) return 'Gateway chưa định tuyến thao tác nạp văn bản.';
  if (error.status === 503 && error.error?.code === 'PDF_EXTRACTION_UNAVAILABLE') {
    return 'Máy chủ chưa bật trích xuất PDF. Hãy dùng TXT/Markdown UTF-8 hoặc báo quản trị viên.';
  }
  if (error.status === 0 || error.status >= 500 || (error.status >= 200 && error.status < 300)) {
    return 'Chưa xác nhận được kết quả nạp. Tải lại danh sách trước khi gửi lại để tránh trùng.';
  }
  const detail = error.error?.detail ?? error.error?.message;
  return typeof detail === 'string' && detail.trim()
    ? detail : 'Không nạp được văn bản. Kiểm tra tệp và thông tin nguồn.';
}
