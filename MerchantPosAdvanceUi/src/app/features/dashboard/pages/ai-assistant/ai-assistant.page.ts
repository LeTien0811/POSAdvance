import { Component, inject, OnDestroy, OnInit, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { aiAcceptsRequest, aiAvailabilityHint, PortalStateComponent } from '@pos-advance/shared';
import {
  AiAssistantService, AiConversation, AiRequestState,
} from '../../../../core/services/ai/ai-assistant.service';

/**
 * Trang AI Assistant của Merchant Portal.
 * Hiển thị availability thân thiện do Machine Service công bố
 * (bận/ngủ/ngoại tuyến), lịch sử hội thoại đọc được khi worker offline,
 * xếp hàng khi BUSY, hủy yêu cầu và reconnect bằng poll trạng thái bền vững.
 */
@Component({
  selector: 'app-ai-assistant-page',
  standalone: true,
  imports: [FormsModule, PortalStateComponent],
  template: `
    <div class="p-4 md:p-6 max-w-6xl mx-auto w-full space-y-5">
      <header class="pb-4 border-b border-greyScale-100">
        <h1 class="title-h2">Trợ lý AI (AI Assistant)</h1>
        <p class="body-small mt-1">
          Hỗ trợ tra cứu nghiệp vụ, chính sách và quy định trong phạm vi dữ liệu được phân quyền.
        </p>
      </header>

      @if (!ai.configured) {
        <pos-portal-state
          kind="blocked"
          title="Chưa kết nối Machine Service"
          description="AI Assistant chờ Gateway map route tới Machine Service; giao diện không hiển thị dữ liệu giả."
        />
      } @else {
        @if (ai.availability(); as availability) {
          <div class="ai-status" role="status" aria-live="polite">
            <span class="pos-status">{{ availability.label }}</span>
            <span class="text-sm text-greyScale-700">{{ hint() }}</span>
          </div>
        }

        @if (ai.unauthenticated()) {
          <div class="space-y-3">
            <pos-portal-state
              kind="error"
              title="Cần xác thực lại phiên làm việc (401)"
              [description]="ai.errorMessage() ?? ''"
            />
            <div class="flex flex-wrap gap-2">
              <button type="button" class="btn-md btn-primary" (click)="reauthenticate()">Đăng nhập lại</button>
            </div>
          </div>
        } @else if (ai.accessDenied()) {
          <pos-portal-state
            kind="error"
            title="Không có quyền truy cập AI Assistant (403)"
            [description]="ai.errorMessage() ?? ''"
          />
        } @else if (ai.errorMessage()) {
          <div class="space-y-3">
            <pos-portal-state
              kind="error"
              title="Không tải được AI Assistant"
              [description]="ai.errorMessage() ?? ''"
            />
            <div class="flex flex-wrap gap-2">
              <button type="button" class="btn-md btn-secondary" (click)="reloadAll()">Thử tải lại</button>
            </div>
          </div>
        }

        <div class="grid grid-cols-1 lg:grid-cols-12 gap-5">
          <section aria-label="Lịch sử hội thoại" class="lg:col-span-4 pos-surface p-4 space-y-3">
            <h2 class="title-h3">Lịch sử hội thoại</h2>
            @if (ai.loading()) {
              <pos-portal-state kind="loading" title="Đang tải" description="Đang tải lịch sử hội thoại." />
            } @else if (!ai.conversations().length) {
              <pos-portal-state
                kind="empty"
                title="Chưa có hội thoại"
                description="Hội thoại AI của bạn sẽ xuất hiện tại đây."
              />
            } @else {
              <ul class="divide-y divide-greyScale-100 m-0 p-0 list-none">
                @for (conversation of ai.conversations(); track conversation.conversationId) {
                  <li>
                    <button
                      type="button"
                      (click)="open(conversation)"
                      class="w-full text-left py-2.5 px-2.5 rounded-md hover:bg-greyScale-50 transition flex items-center justify-between gap-2 cursor-pointer"
                    >
                      <span class="text-sm font-medium text-greyScale-900 truncate">
                        {{ conversation.title || 'Hội thoại AI' }}
                      </span>
                      <span class="pos-status shrink-0">{{ conversation.status }}</span>
                    </button>
                  </li>
                }
              </ul>
            }
          </section>

          <div class="lg:col-span-8 flex flex-col gap-4">
            <section aria-label="Nội dung hội thoại" class="pos-surface p-5 space-y-3 min-h-[220px]">
              <h2 class="title-h3">Nội dung trao đổi</h2>
              @for (message of ai.messages(); track message.messageId) {
                <article class="p-3.5 rounded-lg border border-greyScale-100 bg-greyScale-25 space-y-2">
                  <div class="flex items-center justify-between gap-2 text-xs font-semibold text-greyScale-600">
                    <span>{{ message.role }}</span>
                    <span class="font-mono text-greyScale-400">{{ message.status }}</span>
                  </div>
                  <p class="text-sm text-greyScale-900 leading-relaxed m-0 whitespace-pre-wrap">{{ message.content }}</p>
                  @if (message.citations?.length) {
                    <div class="pt-2 border-t border-greyScale-100 flex flex-wrap gap-1.5">
                      @for (citation of message.citations; track citation.index) {
                        <span class="pos-status font-mono text-xs">[{{ citation.index }}]</span>
                      }
                    </div>
                  }
                </article>
              } @empty {
                <p class="body-small">Chọn một hội thoại bên trái hoặc gửi câu hỏi mới ở khung bên dưới.</p>
              }
            </section>

            <section aria-label="Gửi yêu cầu AI" class="pos-surface p-5 space-y-3">
              <label for="ai-prompt" class="block text-sm font-semibold text-greyScale-900">Câu hỏi cho AI</label>
              <textarea
                id="ai-prompt"
                [(ngModel)]="prompt"
                rows="3"
                placeholder="Nhập câu hỏi nghiệp vụ cần tra cứu..."
                class="w-full rounded-lg border border-greyScale-200 p-3 text-sm"
                [disabled]="!canSubmit()"
              ></textarea>
              <div class="flex flex-wrap items-center justify-between gap-3">
                <p class="text-xs text-greyScale-500 m-0">
                  Kết quả AI mang tính hỗ trợ tham khảo theo ngữ cảnh được phân quyền.
                </p>
                <button
                  type="button"
                  class="btn-md btn-primary"
                  (click)="submit()"
                  [disabled]="!canSubmit() || !prompt.trim()"
                >
                  Gửi yêu cầu
                </button>
              </div>
              @if (pending(); as request) {
                <div role="status" class="pos-alert pos-alert--info flex-wrap items-center">
                  <span class="font-mono text-xs">Yêu cầu {{ request.requestId }}: {{ request.status }}</span>
                  <div class="flex gap-2">
                    <button type="button" class="btn-sm btn-secondary" (click)="reconnect()">Kết nối lại trạng thái</button>
                    <button type="button" class="btn-sm btn-tertiary" (click)="cancel()">Hủy yêu cầu</button>
                  </div>
                </div>
              }
            </section>
          </div>
        </div>
      }
    </div>
  `,
  styles: [`
    .ai-status {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 0.75rem;
      background: var(--surface-card);
      border: 1px solid var(--border-subtle);
      padding: 0.75rem 1rem;
      border-radius: var(--radius-card);
    }
  `],
})
export class AiAssistantPage implements OnInit, OnDestroy {
  readonly ai = inject(AiAssistantService);
  prompt = '';
  readonly pending = signal<AiRequestState | null>(null);
  private pollTimer?: ReturnType<typeof setInterval>;
  private readonly onOnline = (): void => this.reconnect();

  ngOnInit(): void {
    if (!this.ai.configured) return;
    this.ai.refreshAvailability().subscribe({ error: (e) => this.ai.noteError(e) });
    this.ai.loadConversations().subscribe({ error: (e) => this.ai.noteError(e) });
    window.addEventListener('online', this.onOnline);
  }

  ngOnDestroy(): void {
    window.removeEventListener('online', this.onOnline);
    clearInterval(this.pollTimer);
  }

  hint(): string {
    const availability = this.ai.availability();
    return availability ? aiAvailabilityHint(availability.status) : '';
  }

  /** OFFLINE/SLEEPING/MAINTENANCE không nhận yêu cầu mới; lịch sử vẫn đọc được. */
  canSubmit(): boolean {
    const availability = this.ai.availability();
    return !!availability && aiAcceptsRequest(availability.status);
  }

  open(conversation: AiConversation): void {
    this.ai.loadMessages(conversation.conversationId)
      .subscribe({ error: (e) => this.ai.noteError(e) });
  }

  submit(): void {
    this.ai.submitRequest(this.prompt.trim()).subscribe({
      next: (request) => { this.pending.set(request); this.prompt = ''; this.startPolling(); },
      error: (e) => this.ai.noteError(e),
    });
  }

  cancel(): void {
    const request = this.pending();
    if (!request) return;
    this.ai.cancelRequest(request).subscribe({
      next: (state) => { this.pending.set(state); clearInterval(this.pollTimer); },
      error: (e) => this.ai.noteError(e),
    });
  }

  reloadAll(): void {
    if (!this.ai.configured) return;
    this.ai.refreshAvailability().subscribe({ error: (e) => this.ai.noteError(e) });
    this.ai.loadConversations().subscribe({ error: (e) => this.ai.noteError(e) });
  }

  reauthenticate(): void {
    if (typeof window !== 'undefined') {
      window.location.assign('/oauth2/authorization/keycloak');
    }
  }

  /** Reconnect: poll lại trạng thái bền vững + availability, không gửi lại yêu cầu. */
  reconnect(): void {
    this.ai.refreshAvailability().subscribe({ error: (e) => this.ai.noteError(e) });
    const request = this.pending();
    if (request) {
      this.ai.requestStatus(request.requestId).subscribe({
        next: (state) => this.pending.set(state),
        error: (e) => this.ai.noteError(e),
      });
    }
  }

  private startPolling(): void {
    clearInterval(this.pollTimer);
    this.pollTimer = setInterval(() => {
      const request = this.pending();
      if (!request || ['COMPLETED', 'FAILED', 'CANCELLED'].includes(request.status)) {
        clearInterval(this.pollTimer);
        return;
      }
      this.ai.requestStatus(request.requestId).subscribe({
        next: (state) => this.pending.set(state),
        error: (e) => this.ai.noteError(e),
      });
    }, 3000);
  }
}
