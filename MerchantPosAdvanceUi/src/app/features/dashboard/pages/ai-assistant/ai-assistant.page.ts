import { Component, computed, inject, OnDestroy, OnInit, signal } from '@angular/core';
import { NgTemplateOutlet } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { Subscription, finalize } from 'rxjs';
import { WorkspaceRequestContext } from '../../../../core/services/merchants/workspace-request-context.service';
import { aiAcceptsRequest, aiAvailabilityHint, describeMachineProblem } from '@pos-advance/shared';
import {
  AiAssistantService, AiConversation, AiRequestMode, AiRequestState, AiResult,
} from '../../../../core/services/ai/ai-assistant.service';
import { presentAnswer, assistantTextBlocks } from './ai-answer-presentation';

/**
 * Trang AI Assistant của Merchant Portal.
 * Hiển thị availability thân thiện do Machine Service công bố
 * (bận/ngủ/ngoại tuyến), lịch sử hội thoại đọc được khi worker offline,
 * xếp hàng khi BUSY, hủy yêu cầu và reconnect bằng poll trạng thái bền vững.
 */
@Component({
  selector: 'app-ai-assistant-page',
  standalone: true,
  imports: [FormsModule, NgTemplateOutlet],
  templateUrl: './ai-assistant.page.html',
  styleUrl: './ai-assistant.page.css',
})
export class AiAssistantPage implements OnInit, OnDestroy {
  readonly textBlocks = assistantTextBlocks;
  readonly ai = inject(AiAssistantService);
  private readonly workspace = inject(WorkspaceRequestContext);
  prompt = '';
  readonly mode = signal<AiRequestMode>('CHAT');
  readonly draftPlaceholder = computed(() => this.mode() === 'CHAT'
    ? 'Ví dụ: Gợi ý cách lên kế hoạch cho một ngày bán hàng.'
    : 'Nhập câu hỏi cần tra cứu căn cứ trong kho tri thức.');
  readonly displayResult = computed(() => {
    const result = this.result();
    const type = this.pending()?.requestType;
    return result ? presentAnswer({ ...result, text: result.answer },
      type === 'CHAT' || type === 'TAX_RAG' ? type : undefined) : null;
  });
  readonly displayMessages = computed(() => this.ai.messages()
    .filter(message => message.role === 'USER' || (message.role === 'ASSISTANT' && message.status === 'FINAL'))
    .map(message => ({
      ...message,
      answer: message.role === 'ASSISTANT' ? presentAnswer({ ...message, text: message.content }) : null,
    })));
  readonly currentAnswer = computed(() => {
    const answer = this.displayResult();
    const context = this.selected();
    if (!answer || !context) return answer;
    if (context.conversationId !== this.pending()?.conversationId) return null;
    // Result can arrive before history is refreshed; render it once, not twice.
    const requestId = this.pending()?.requestId;
    const storedAnswer = this.displayMessages().find(message =>
      message.requestId === requestId && !!message.answer,
    );
    if (storedAnswer) return null;
    if (this.pending()?.requestType === 'TAX_RAG') return answer;
    // Read older CHAT history whose server does not provide the linkage.
    const lastAssistant = [...this.displayMessages()].reverse().find(message => message.answer);
    return answer.kind === 'chat' && lastAssistant?.answer?.kind === 'chat' &&
      lastAssistant.answer.text === answer.text ? null : answer;
  });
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
  readonly resultLoading = signal(false);
  private destroyed = false;
  private retryDraft?: { prompt: string; conversationId?: string; mode: AiRequestMode; key: string };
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
    this.resultLoading.set(false);
    this.pending.set(null); this.result.set(null); this.selected.set(null);
    this.retryDraft = undefined; this.conversationKey = undefined;
    this.prompt = ''; this.mode.set('CHAT'); this.busy.set(false);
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

  chooseMode(mode: AiRequestMode): void {
    if (this.busy() || this.activeRequest() || (mode === 'TAX_RAG' && !this.ai.ragAvailable())) return;
    this.mode.set(mode);
  }

  requestLabel(status: string): string {
    const labels: Record<string, string> = {
      ACCEPTED: 'Đã nhận câu hỏi', ROUTED: 'Đang chuẩn bị', CPU_RUNNING: 'Đang tra cứu tài liệu',
      GPU_READY: 'Đang chờ xử lý', GPU_RUNNING: 'Đang soạn câu trả lời', COMPLETED: 'Đã hoàn tất',
      FAILED: 'Không trả lời được', CANCELLED: 'Đã hủy', CANCEL_REQUESTED: 'Đang hủy',
      TIMED_OUT: 'Quá thời gian xử lý', NEEDS_REVIEW: 'Kết quả cần được kiểm tra',
    };
    return labels[status] ?? 'Đang cập nhật trạng thái';
  }

  requestError(code: string | null): string {
    return describeMachineProblem({ code }, 'AI chưa trả lời được câu hỏi này. Bạn có thể thử lại.');
  }

  canSubmit(): boolean {
    const selected = this.selected();
    if (this.busy() || this.resultLoading() || this.activeRequest() ||
        this.ai.accessDenied() || this.ai.unauthenticated() ||
        (selected && selected.status !== 'ACTIVE')) return false;

    // TAX_RAG is the server's scoped published-index capability, not the CHAT
    // inference worker. The server rechecks readiness and permission on POST.
    if (this.mode() === 'TAX_RAG') return !!selected && this.ai.ragAvailable();

    const availability = this.ai.availability();
    return !!availability && aiAcceptsRequest(availability.status);
  }

  open(conversation: AiConversation): void {
    if (this.busy() || this.resultLoading() || this.activeRequest()) return;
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
    this.selected.set(null); this.result.set(null); this.pending.set(null); this.mode.set('CHAT');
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
    const mode = this.mode();
    if (this.retryDraft?.prompt !== prompt || this.retryDraft?.conversationId !== conversationId
      || this.retryDraft?.mode !== mode) {
      this.retryDraft = { prompt, conversationId, mode, key: crypto.randomUUID() };
    }
    const draft = this.retryDraft!;
    this.busy.set(true);
    this.scope.add(this.ai.submitRequest(prompt, conversationId, draft.key, mode).pipe(
      finalize(() => this.busy.set(false))
    ).subscribe({
      next: (request) => {
        this.retryDraft = undefined; this.prompt = ''; this.result.set(null);
        this.ai.errorMessage.set(null); this.ai.errorTraceId.set(null); this.pending.set(request);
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
        const chats = requests.filter((r) => r.requestType === 'CHAT' || r.requestType === 'TAX_RAG');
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
      if (this.resultLoading() || this.result()?.requestId === state.requestId) return;
      this.resultLoading.set(true);
      this.scope.add(this.ai.requestResult(state.requestId).pipe(finalize(() => this.resultLoading.set(false))).subscribe({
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
