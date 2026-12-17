import { Component, inject, OnDestroy, OnInit, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Subscription, finalize } from 'rxjs';
import { WorkspaceRequestContext } from '../../../../core/services/merchants/workspace-request-context.service';
import { aiAcceptsRequest, aiAvailabilityHint, PortalStateComponent } from '@pos-advance/shared';
import {
  AiAssistantService, AiConversation, AiRequestState, AiResult,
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
          CHAT tổng quát. Dữ liệu nghiệp vụ và căn cứ pháp lý chưa được kết nối vào câu trả lời của phiên bản này.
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
            <button type="button" class="btn-sm btn-secondary" [disabled]="busy() || activeRequest()"
              (click)="newConversation()">Hội thoại mới</button>
            <button type="button" class="btn-sm btn-tertiary" [disabled]="busy() || activeRequest()"
              (click)="standalone()">Hỏi nhanh</button>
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
                      [disabled]="busy() || activeRequest()"
                      [attr.aria-pressed]="selected()?.conversationId === conversation.conversationId"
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
              <h2 class="title-h3">{{ selected()?.title || 'Hỏi nhanh' }}</h2>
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
              @if (result(); as answer) {
                <article class="p-3 rounded-lg border border-greyScale-100">
                  <h3 class="font-semibold">Kết quả yêu cầu</h3>
                  <p class="whitespace-pre-wrap">{{ answer.answer }}</p>
                  <p class="text-xs">CHAT tổng quát; chưa được đối chiếu nguồn nghiệp vụ hoặc pháp lý.</p>
                </article>
              }
              @if (pending(); as request) {
                <div role="status" class="pos-alert pos-alert--info flex-wrap items-center">
                  <span class="font-mono text-xs">Yêu cầu {{ request.requestId }}: {{ request.status }}</span>
                  <div class="flex gap-2">
                    <button type="button" class="btn-sm btn-secondary" (click)="reconnect()">Kết nối lại trạng thái</button>
                    @if (activeRequest()) {
                      <button type="button" class="btn-sm btn-tertiary" [disabled]="busy() || request.status === 'CANCEL_REQUESTED'" (click)="cancel()">Hủy yêu cầu</button>
                    }
                    @if (request.errorCode) { <span>{{ request.errorCode }}</span> }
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
  private readonly workspace = inject(WorkspaceRequestContext);
  prompt = '';
  readonly pending = signal<AiRequestState | null>(null);
  readonly result = signal<AiResult | null>(null);
  readonly selected = signal<AiConversation | null>(null);
  readonly busy = signal(false);
  private scope = new Subscription();
  private workspaceSub?: Subscription;
  private pollTimer?: ReturnType<typeof setTimeout>;
  private reloadTimer?: ReturnType<typeof setTimeout>;
  private availabilityTimer?: ReturnType<typeof setInterval>;
  private polling = false;
  private resultLoading = false;
  private destroyed = false;
  private retryDraft?: { prompt: string; conversationId?: string; key: string };
  private conversationKey?: string;
  private readonly onOnline = (): void => this.reconnect();

  ngOnInit(): void {
    if (!this.ai.configured) return;
    this.workspaceSub = this.workspace.changed.subscribe(() => {
      this.resetScope();
      clearTimeout(this.reloadTimer);
      this.reloadTimer = setTimeout(() => this.reloadAll(), 0);
    });
    this.reloadAll();
    this.availabilityTimer = setInterval(() => {
      this.scope.add(this.ai.refreshAvailability().subscribe({error: (e) => this.handleError(e)}));
    }, 15000);
    window.addEventListener('online', this.onOnline);
  }

  ngOnDestroy(): void {
    this.destroyed = true;
    window.removeEventListener('online', this.onOnline);
    clearTimeout(this.reloadTimer);
    clearInterval(this.availabilityTimer);
    this.workspaceSub?.unsubscribe();
    this.resetScope();
  }

  private handleError(error: { status?: number }): void {
    if (error?.status === 401 || error?.status === 403) {
      // No previously displayed CHAT content survives a denied session.
      this.resetScope();
    }
    this.ai.noteError(error);
  }

  private resetScope(): void {
    clearTimeout(this.pollTimer);
    this.scope.unsubscribe();
    this.scope = new Subscription();
    this.polling = false;
    this.resultLoading = false;
    this.pending.set(null); this.result.set(null); this.selected.set(null);
    this.retryDraft = undefined; this.conversationKey = undefined;
    this.prompt = ''; this.busy.set(false);
    this.ai.clear();
  }

  hint(): string {
    const availability = this.ai.availability();
    return availability ? aiAvailabilityHint(availability.status) : '';
  }

  activeRequest(): boolean {
    const request = this.pending();
    return !!request && !['COMPLETED', 'FAILED', 'CANCELLED', 'TIMED_OUT', 'NEEDS_REVIEW'].includes(request.status);
  }

  canSubmit(): boolean {
    const availability = this.ai.availability();
    return !this.busy() && !this.resultLoading && !this.activeRequest() && !this.ai.accessDenied() &&
      !this.ai.unauthenticated() && (!this.selected() || this.selected()?.status === 'ACTIVE') &&
      !!availability && aiAcceptsRequest(availability.status);
  }

  open(conversation: AiConversation): void {
    if (this.busy() || this.resultLoading || this.activeRequest()) return;
    this.selected.set(conversation); this.result.set(null); this.pending.set(null);
    this.retryDraft = undefined;
    this.ai.clearMessages();
    this.loadMessages(conversation.conversationId);
  }

  private loadMessages(id: string): void {
    this.scope.add(this.ai.loadMessages(id).subscribe({ error: (e) => this.handleError(e) }));
  }

  standalone(): void {
    if (this.busy() || this.activeRequest()) return;
    this.selected.set(null); this.result.set(null); this.pending.set(null);
    this.retryDraft = undefined;
    this.ai.clearMessages();
  }

  newConversation(): void {
    if (this.busy() || this.activeRequest()) return;
    this.busy.set(true);
    this.conversationKey ??= crypto.randomUUID();
    this.scope.add(this.ai.createConversation('Hội thoại AI', this.conversationKey).pipe(
      finalize(() => this.busy.set(false))
    ).subscribe({
      next: (conversation) => {
        this.conversationKey = undefined;
        this.selected.set(conversation); this.result.set(null); this.pending.set(null);
        this.retryDraft = undefined; this.ai.clearMessages();
        this.scope.add(this.ai.loadConversations().subscribe({error: (e) => this.handleError(e)}));
      },
      error: (e) => this.handleError(e),
    }));
  }

  submit(): void {
    const prompt = this.prompt.trim();
    if (!this.canSubmit() || !prompt) return;
    const conversationId = this.selected()?.conversationId;
    if (this.retryDraft?.prompt !== prompt || this.retryDraft?.conversationId !== conversationId) {
      this.retryDraft = { prompt, conversationId, key: crypto.randomUUID() };
    }
    const draft = this.retryDraft!;
    this.busy.set(true);
    this.scope.add(this.ai.submitRequest(prompt, conversationId, draft.key).pipe(
      finalize(() => this.busy.set(false))
    ).subscribe({
      next: (request) => {
        this.retryDraft = undefined; this.prompt = ''; this.result.set(null);
        this.ai.errorMessage.set(null); this.pending.set(request);
        if (conversationId) this.loadMessages(conversationId);
        this.applyState(request);
      },
      error: (e) => this.handleError(e),
    }));
  }

  cancel(): void {
    const request = this.pending();
    if (!request || !this.activeRequest() || this.busy()) return;
    this.busy.set(true);
    this.scope.add(this.ai.cancelRequest(request).pipe(finalize(() => this.busy.set(false))).subscribe({
      next: (state) => this.applyState(state),
      error: (e) => { this.handleError(e); this.schedulePoll(); },
    }));
  }

  reloadAll(): void {
    if (!this.ai.configured || this.destroyed) return;
    this.scope.add(this.ai.refreshAvailability().subscribe({error: (e) => this.handleError(e)}));
    this.scope.add(this.ai.loadConversations().subscribe({error: (e) => this.handleError(e)}));
    if (this.pending()) { this.reconnect(); return; }
    this.scope.add(this.ai.listRequests().subscribe({
      next: (requests) => {
        if (this.pending() || this.busy()) return;
        const chats = requests.filter((r) => r.requestType === 'CHAT');
        const latest = chats.find((r) => !['COMPLETED','FAILED','CANCELLED','TIMED_OUT','NEEDS_REVIEW'].includes(r.status)) ?? chats[0];
        if (latest) {
          this.pending.set(latest);
          this.applyState(latest);
        }
      },
      error: (e) => this.handleError(e),
    }));
  }

  reauthenticate(): void {
    window.location.assign('/oauth2/authorization/keycloak');
  }

  reconnect(): void {
    if (this.destroyed || !this.ai.configured) return;
    this.scope.add(this.ai.refreshAvailability().subscribe({error: (e) => this.handleError(e)}));
    if (this.pending()) this.pollOnce();
    else this.reloadAll();
  }

  private applyState(state: AiRequestState): void {
    const old = this.pending();
    if (!old || old.requestId !== state.requestId || old.version > state.version) return;
    this.pending.set(state);
    clearTimeout(this.pollTimer);
    if (state.status === 'COMPLETED') {
      if (this.resultLoading) return;
      this.resultLoading = true;
      this.scope.add(this.ai.requestResult(state.requestId).pipe(finalize(() => this.resultLoading = false)).subscribe({
        next: (answer) => {
          if (this.pending()?.requestId !== answer.requestId) return;
          this.result.set(answer);
          if (this.selected()?.conversationId === state.conversationId && state.conversationId) {
            this.loadMessages(state.conversationId);
          }
        },
        error: (e) => {
          this.handleError(e);
          if (this.pending()?.requestId === state.requestId && (e?.status === 0 || e?.status >= 500)) {
            this.pollTimer = setTimeout(() => this.pollOnce(), 3000);
          }
        },
      }));
    } else if (this.activeRequest()) {
      this.schedulePoll();
    }
  }

  private schedulePoll(): void {
    clearTimeout(this.pollTimer);
    if (!this.destroyed && this.activeRequest()) this.pollTimer = setTimeout(() => this.pollOnce(), 3000);
  }

  private pollOnce(): void {
    const request = this.pending();
    if (!request || this.polling || this.destroyed) return;
    clearTimeout(this.pollTimer);
    this.polling = true;
    this.scope.add(this.ai.requestStatus(request.requestId).pipe(finalize(() => this.polling = false)).subscribe({
      next: (state) => this.applyState(state),
      error: (e) => {
        this.handleError(e);
        if (e?.status !== 401 && e?.status !== 403 && e?.status !== 404) this.schedulePoll();
      },
    }));
  }
}
