import { HttpClient } from '@angular/common/http';
import { inject, Injectable, InjectionToken, signal } from '@angular/core';
import { AiAvailability, parseAiAvailability } from '@pos-advance/shared';
import { Observable, throwError } from 'rxjs';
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

/** DTO thật message payload kèm citation đã kiểm chứng. */
export interface AiMessage {
  messageId: string; conversationId: string; role: string; content: string;
  status: string; sequenceNo: number; createdAt: string;
  citations?: readonly { index: number; [key: string]: unknown }[];
}

/** DTO thật AI request payload (202 + statusUrl, poll trạng thái bền vững). */
export interface AiRequestState {
  requestId: string; status: string; requestType: string; version: number;
  statusUrl: string; errorCode: string | null; createdAt: string;
  conversationId?: string | null;
}

export interface AiResult {
  requestId: string; status: string; answer: string;
  citations: readonly { index: number; [key: string]: unknown }[];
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
  readonly configured = !!this.rawMachineUrl;
  // Hỗ trợ relative URL '/api/v1/...' theo Same-origin BFF contract khi cấu hình 'same-origin' hoặc '/'.
  private readonly baseUrl =
    this.rawMachineUrl === 'same-origin' || this.rawMachineUrl === '/'
      ? ''
      : this.rawMachineUrl.replace(/\/+$/, '');
  private conversationGeneration = 0;
  private messageGeneration = 0;
  private availabilityGeneration = 0;

  readonly availability = signal<AiAvailability | null>(null);
  readonly conversations = signal<readonly AiConversation[]>([]);
  readonly messages = signal<readonly AiMessage[]>([]);
  readonly loading = signal(false);
  readonly errorMessage = signal<string | null>(null);
  readonly accessDenied = signal(false);
  readonly unauthenticated = signal(false);

  clear(): void {
    this.conversationGeneration++;
    this.messageGeneration++;
    this.availabilityGeneration++;
    this.availability.set(null);
    this.conversations.set([]);
    this.messages.set([]);
    this.loading.set(false);
    this.errorMessage.set(null);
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
        if (generation === this.availabilityGeneration) this.availability.set(availability);
        return availability;
      })));
  }

  /** Lịch sử hội thoại của chính actor; không phụ thuộc worker availability. */
  loadConversations(): Observable<readonly AiConversation[]> {
    // Do not mark the list as loading when configuration rejects the request.
    if (!this.configured) return throwError(() => new MachineServiceNotConfiguredError());
    const generation = ++this.conversationGeneration;
    this.loading.set(true);
    this.errorMessage.set(null);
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
  submitRequest(prompt: string, conversationId?: string, key: string = crypto.randomUUID()): Observable<AiRequestState> {
    return this.guard(() => this.http.post<unknown>(this.url('ai/requests'),
      { conversationId: conversationId ?? null, requestType: 'CHAT', prompt },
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

  /** Phân tách rõ 401 (hết phiên), 403 (thiếu quyền/VerifiedScope) và lỗi dịch vụ (5xx/mạng). */
  noteError(error: { status?: number }): void {
    this.loading.set(false);
    const isUnauth = error?.status === 401;
    const isForbidden = error?.status === 403;
    this.unauthenticated.set(isUnauth);
    this.accessDenied.set(isForbidden);
    if (error instanceof MachineServiceNotConfiguredError) {
      this.errorMessage.set('AI Assistant chưa được kết nối tới Machine Service (thiếu NG_APP_MACHINE_SERVICE_URL).');
    } else if (isUnauth) {
      this.errorMessage.set('Phiên đăng nhập chưa được xác thực hoặc token chưa đáp ứng audience Machine Service (401).');
    } else if (isForbidden) {
      this.errorMessage.set('Bạn chưa có quyền hoặc phạm vi xác minh (VerifiedScope) để sử dụng AI Assistant trong ngữ cảnh hiện tại (403).');
    } else {
      const code = (error as { error?: { code?: string } })?.error?.code;
      this.errorMessage.set(code === 'QUOTA_EXCEEDED'
        ? 'Hàng đợi AI đã đầy. Vui lòng thử lại sau.'
        : code === 'RESULT_UNAVAILABLE'
          ? 'Yêu cầu cũ không có kết quả đã lưu.'
          : 'Dịch vụ AI tạm thời không khả dụng. Lịch sử đã lưu vẫn được bảo toàn; bạn có thể thử tải lại.');
    }
  }
}
