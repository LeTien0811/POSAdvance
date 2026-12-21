import { HttpClient } from '@angular/common/http';
import { inject, Injectable, InjectionToken, signal } from '@angular/core';
import { AiAvailability, describeMachineProblem, parseAiAvailability, parseMachineProblem } from '@pos-advance/shared';
import { catchError, Observable, throwError } from 'rxjs';
import { map } from 'rxjs/operators';

/** Runtime configuration; missing env remains disabled. Tests override this token only. */
export const AI_MACHINE_SERVICE_URL = new InjectionToken<string>('AI_MACHINE_SERVICE_URL', {
  providedIn: 'root',
  factory: () => (import.meta.env?.['NG_APP_MACHINE_SERVICE_URL'] || '').trim(),
});

/** Machine Service chưa được Gateway map route cho Merchant Portal. */
export class MachineServiceNotConfiguredError extends Error {
  readonly code = 'BLOCKED_BACKEND_ENDPOINT';
  constructor() { super('Machine Service chưa được cấu hình route cho Merchant Portal.'); }
}

/** DTO thật conversation payload của Machine Service. */
export interface AiConversation {
  conversationId: string; title: string; purpose: string;
  locale: string; status: string; createdAt: string; updatedAt: string;
}

export type AiRequestMode = 'CHAT' | 'TAX_RAG';
export type AiRequestInput = AiRequestMode | 'AUTO';

export interface AiCitation {
  readonly index: number;
  readonly legalRevisionId?: string | null;
  readonly legalSectionId?: string | null;
  readonly citationLabel?: string;
  readonly sourceUrl?: string;
}

/** DTO thật message payload kèm citation; metadata phân loại bổ sung khi Machine công bố. */
export interface AiMessage {
  messageId: string; conversationId: string; role: string; content: string;
  status: string; sequenceNo: number; createdAt: string;
  requestId?: string | null;
  requestType?: string;
  validationStatus?: string | null;
  responseKind?: string;
  answerOrigin?: string;
  indexReleaseId?: string | null;
  citations?: readonly AiCitation[];
}

/** DTO thật AI request payload (202 + statusUrl, poll trạng thái bền vững). */
export interface AiRequestState {
  requestId: string; status: string; requestType: string; version: number;
  statusUrl: string; errorCode: string | null; createdAt: string;
  conversationId?: string | null;
}

export interface AiResult {
  requestId: string; status: string; answer: string | null;
  requestType?: string;
  validationStatus?: string | null;
  responseKind?: string;
  answerOrigin?: string;
  indexReleaseId?: string | null;
  citations: readonly AiCitation[];
}

function unwrapList<T>(payload: unknown): readonly T[] {
  const data = unwrap<{ items?: T[] } | T[]>(payload);
  if (Array.isArray(data)) return data;
  if (!data || !Array.isArray(data.items)) throw new Error('Invalid Machine list envelope');
  return data.items;
}

function unwrap<T>(payload: unknown): T {
  return ((payload as { data?: unknown })?.data ?? payload) as T;
}

/**
 * AI Assistant Merchant Portal theo contract Machine Service thật.
 * Availability do Machine Service sở hữu (DEC-16.1); lịch sử hội thoại
 * đọc qua API cloud nên vẫn xem được khi worker local offline/ngủ.
 * Quyền machine.* do Machine Service + Core Authorization kiểm tra,
 * Portal không suy quyền từ JWT và không gửi tenant tự khai.
 */
@Injectable({ providedIn: 'root' })
export class AiAssistantService {
  private readonly http = inject(HttpClient);
  private readonly rawMachineUrl = inject(AI_MACHINE_SERVICE_URL).trim();
  readonly configured = this.rawMachineUrl === 'same-origin' || this.rawMachineUrl === '/';
  // Hỗ trợ relative URL '/api/v1/...' theo Same-origin BFF contract khi cấu hình 'same-origin' hoặc '/'.
  private readonly sameOrigin = this.rawMachineUrl === 'same-origin' || this.rawMachineUrl === '/';
  private readonly baseUrl = this.sameOrigin ? '' : this.rawMachineUrl.replace(/\/+$/, '');
  private conversationGeneration = 0;
  private messageGeneration = 0;
  private availabilityGeneration = 0;

  readonly availability = signal<AiAvailability | null>(null);
  private readonly ragCapability = signal(false);
  readonly ragAvailable = this.ragCapability.asReadonly();
  readonly conversations = signal<readonly AiConversation[]>([]);
  readonly messages = signal<readonly AiMessage[]>([]);
  readonly loading = signal(false);
  readonly errorMessage = signal<string | null>(null);
  readonly errorTraceId = signal<string | null>(null);
  readonly accessDenied = signal(false);
  readonly unauthenticated = signal(false);

  clear(): void {
    this.conversationGeneration++;
    this.messageGeneration++;
    this.availabilityGeneration++;
    this.availability.set(null);
    this.ragCapability.set(false);
    this.conversations.set([]);
    this.messages.set([]);
    this.loading.set(false);
    this.errorMessage.set(null);
    this.errorTraceId.set(null);
    this.accessDenied.set(false);
    this.unauthenticated.set(false);
  }

  private url(path: string): string {
    if (!this.configured) throw new MachineServiceNotConfiguredError();
    return `${this.baseUrl}/api/v1/${path}`;
  }

  private guard<T>(request: () => Observable<T>): Observable<T> {
    return this.configured ? request() : throwError(() => new MachineServiceNotConfiguredError());
  }

  /** Làm mới availability; lỗi mạng hiển thị trạng thái lỗi, không đoán OFFLINE/SLEEPING. */
  refreshAvailability(): Observable<AiAvailability> {
    const generation = ++this.availabilityGeneration;
    return this.guard(() => this.http.get<unknown>(this.url('runtime/availability'),
      { withCredentials: true }).pipe(map((payload) => {
        const availability = parseAiAvailability(payload);
        if (generation === this.availabilityGeneration) {
          this.availability.set(availability);
          // Một index/worker hiện hữu không tự xác nhận tuyến xử lý TAX_RAG.
          const data = unwrap<{ capabilities?: { taxRag?: unknown } } | null>(payload);
          this.ragCapability.set(this.sameOrigin && data?.capabilities?.taxRag === true);
        }
        return availability;
      }), catchError((error: unknown) => {
        if (generation === this.availabilityGeneration) {
          this.availability.set(null);
          this.ragCapability.set(false);
        }
        return throwError(() => error);
      })));
  }

  /** Lịch sử hội thoại của chính actor; không phụ thuộc worker availability. */
  loadConversations(): Observable<readonly AiConversation[]> {
    // Do not mark the list as loading when configuration rejects the request.
    if (!this.configured) return throwError(() => new MachineServiceNotConfiguredError());
    const generation = ++this.conversationGeneration;
    this.loading.set(true);
    this.errorMessage.set(null);
    this.errorTraceId.set(null);
    this.accessDenied.set(false);
    this.unauthenticated.set(false);
    return this.guard(() => this.http.get<unknown>(this.url('conversations'),
      { withCredentials: true }).pipe(map((payload) => {
        const items = unwrapList<AiConversation>(payload);
        if (generation === this.conversationGeneration) {
          this.conversations.set(items); this.loading.set(false);
        }
        return items;
      })));
  }

  loadMessages(conversationId: string): Observable<readonly AiMessage[]> {
    const generation = ++this.messageGeneration;
    return this.guard(() => this.http.get<unknown>(
      this.url(`conversations/${encodeURIComponent(conversationId)}/messages`),
      { withCredentials: true }).pipe(map((payload) => {
        const items = unwrapList<AiMessage>(payload);
        if (generation === this.messageGeneration) this.messages.set(items);
        return items;
      })));
  }

  clearMessages(): void {
    this.messageGeneration++;
    this.messages.set([]);
  }

  createConversation(title: string, key: string = crypto.randomUUID()): Observable<AiConversation> {
    return this.guard(() => this.http.post<unknown>(this.url('conversations'),
      { purpose: 'CHAT', title, locale: 'vi-VN' },
      { withCredentials: true, headers: { 'Idempotency-Key': key } })
      .pipe(map((payload) => unwrap<AiConversation>(payload))));
  }

  /** Gửi yêu cầu AI bất đồng bộ; BUSY/STARTING được xếp hàng phía Machine Service. */
  submitRequest(
    prompt: string, conversationId?: string, key: string = crypto.randomUUID(), requestType: AiRequestInput = 'AUTO',
  ): Observable<AiRequestState> {
    if (requestType === 'TAX_RAG' && (!this.ragAvailable() || !conversationId)) {
      return throwError(() => new Error('Tra cứu có nguồn chỉ khả dụng khi hệ thống sẵn sàng và đã mở hội thoại.'));
    }
    return this.guard(() => this.http.post<unknown>(this.url('ai/requests'),
      { conversationId: conversationId ?? null, requestType, prompt },
      { withCredentials: true, headers: { 'Idempotency-Key': key } })
      .pipe(map((payload) => unwrap<AiRequestState>(payload))));
  }

  /** Poll trạng thái bền vững — dùng khi reconnect sau mất mạng/đóng tab. */
  requestStatus(requestId: string): Observable<AiRequestState> {
    return this.guard(() => this.http.get<unknown>(
      this.url(`ai/requests/${encodeURIComponent(requestId)}`),
      { withCredentials: true }).pipe(map((payload) => unwrap<AiRequestState>(payload))));
  }

  listRequests(): Observable<readonly AiRequestState[]> {
    return this.guard(() => this.http.get<unknown>(this.url('ai/requests'),
      { withCredentials: true, params: { limit: 100 } })
      .pipe(map((payload) => unwrapList<AiRequestState>(payload))));
  }

  requestResult(requestId: string): Observable<AiResult> {
    return this.guard(() => this.http.get<unknown>(
      this.url(`ai/requests/${encodeURIComponent(requestId)}/result`),
      { withCredentials: true }).pipe(map((payload) => unwrap<AiResult>(payload))));
  }

  /** Hủy yêu cầu đang chờ/chạy với expectedVersion chống hủy nhầm bản mới. */
  cancelRequest(request: AiRequestState, reason = ''): Observable<AiRequestState> {
    return this.guard(() => this.http.post<unknown>(
      this.url(`ai/requests/${encodeURIComponent(request.requestId)}/cancel`),
      { reason, expectedVersion: request.version },
      { withCredentials: true }).pipe(map((payload) => unwrap<AiRequestState>(payload))));
  }

  /** Không truyền thông báo máy chủ thô hoặc HTML từ Gateway vào giao diện. */
  noteError(error: unknown): void {
    this.loading.set(false);
    const problem = parseMachineProblem(error);
    this.unauthenticated.set(problem.status === 401);
    this.accessDenied.set(problem.status === 403);
    this.errorTraceId.set(problem.traceId);
    this.errorMessage.set(describeMachineProblem(error,
      'Dịch vụ AI chưa thực hiện được thao tác này. Vui lòng thử lại.'));
  }
}
