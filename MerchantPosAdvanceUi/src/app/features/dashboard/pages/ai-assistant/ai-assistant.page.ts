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
    <h1>AI Assistant</h1>
    @if (!ai.configured) {
      <pos-portal-state kind="blocked" title="Chưa kết nối Machine Service"
        description="AI Assistant chờ Gateway map route tới Machine Service; giao diện không hiển thị dữ liệu giả." />
    } @else {
      @if (ai.availability(); as availability) {
        <p class="ai-status" role="status">
          <strong>{{ availability.label }}</strong> — {{ hint() }}
        </p>
      }
      @if (ai.accessDenied()) {
        <pos-portal-state kind="error" title="Không có quyền truy cập"
          [description]="ai.errorMessage() ?? ''" />
      } @else if (ai.errorMessage()) {
        <pos-portal-state kind="error" title="Không tải được AI Assistant"
          [description]="ai.errorMessage() ?? ''" />
      }
      <section aria-label="Lịch sử hội thoại">
        <h2>Lịch sử hội thoại</h2>
        @if (ai.loading()) {
          <pos-portal-state kind="loading" title="Đang tải" description="Đang tải lịch sử hội thoại." />
        } @else if (!ai.conversations().length) {
          <pos-portal-state kind="empty" title="Chưa có hội thoại"
            description="Hội thoại AI của bạn sẽ xuất hiện tại đây." />
        } @else {
          <ul>
            @for (conversation of ai.conversations(); track conversation.conversationId) {
              <li>
                <button type="button" (click)="open(conversation)">
                  {{ conversation.title || 'Hội thoại AI' }} · {{ conversation.status }}
                </button>
              </li>
            }
          </ul>
        }
        @for (message of ai.messages(); track message.messageId) {
          <article>
            <strong>{{ message.role }}</strong>
            <p>{{ message.content }}</p>
          </article>
        }
      </section>
      <section aria-label="Gửi yêu cầu AI">
        <label for="ai-prompt">Câu hỏi cho AI</label>
        <textarea id="ai-prompt" [(ngModel)]="prompt" rows="3"
          [disabled]="!canSubmit()"></textarea>
        <button type="button" (click)="submit()" [disabled]="!canSubmit() || !prompt.trim()">
          Gửi yêu cầu
        </button>
        @if (pending(); as request) {
          <p role="status">Yêu cầu {{ request.requestId }}: {{ request.status }}</p>
          <button type="button" (click)="cancel()">Hủy yêu cầu</button>
          <button type="button" (click)="reconnect()">Kết nối lại trạng thái</button>
        }
      </section>
    }
  `,
  styles: [`
    .ai-status { color: var(--color-text-primary); background: var(--color-brand-primary-subtle);
      padding: 0.75rem 1rem; border-radius: var(--radius-card); }
    textarea { width: 100%; color: var(--color-text-primary);
      background: var(--color-surface); border: 1px solid var(--color-border-subtle); }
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
