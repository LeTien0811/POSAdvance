import { Component } from '@angular/core';
import { AssistantTaxExportComponent } from './assistant-tax-export.component';
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { Subject, of, throwError } from 'rxjs';
import { vi } from 'vitest';
import { AiAssistantService, type AiConversation, type AiMessage, type AiRequestState } from '../../../../core/services/ai/ai-assistant.service';
import { WorkspaceRequestContext } from '../../../../core/services/merchants/workspace-request-context.service';
import { AiAssistantPage } from './ai-assistant.page';

@Component({selector: 'app-assistant-tax-export', standalone: true, template: ''})
class ExportCardStub {}

describe('Merchant AI Assistant view', () => {
  const ready = { status: 'READY', label: 'AI đang sẵn sàng' };
  let messages: ReturnType<typeof signal<readonly AiMessage[]>>;
  let ragAvailable: ReturnType<typeof signal<boolean>>;
  let changed: Subject<void>;
  const conversation: AiConversation = {
    conversationId: 'current-conversation', title: 'Hội thoại AI', purpose: 'CHAT',
    locale: 'vi-VN', status: 'ACTIVE', createdAt: '', updatedAt: '',
  };
  const askResult: AiRequestState = {
    requestId: 'r', conversationId: conversation.conversationId, requestType: 'TAX_RAG',
    status: 'FAILED', version: 2, statusUrl: '', createdAt: '', errorCode: 'RAG_NOT_AVAILABLE',
  };
  const create = vi.fn((_title: string, _key: string) => of(conversation));
  const submit = vi.fn((_text: string, _id: string, _key: string, _input: string) => of(askResult));
  let availability: ReturnType<typeof signal<typeof ready>>;

  beforeEach(() => {
    vi.clearAllMocks();
    messages = signal<readonly AiMessage[]>([]);
    availability = signal(ready);
    ragAvailable = signal(false);
    changed = new Subject<void>();
    TestBed.overrideComponent(AiAssistantPage, {remove: {imports: [AssistantTaxExportComponent]}, add: {imports: [ExportCardStub]}});
    TestBed.configureTestingModule({
      imports: [AiAssistantPage],
      providers: [
        { provide: WorkspaceRequestContext, useValue: { changed } },
        {
          provide: AiAssistantService,
          useValue: {
            configured: true,
            availability,
            ragAvailable, messages,
            conversations: signal([]),
            loading: signal(false),
            accessDenied: signal(false),
            unauthenticated: signal(false),
            errorMessage: signal(null),
            errorTraceId: signal(null),
            refreshAvailability: () => of(ready),
            loadConversations: () => of([]),
            listRequests: () => of([]),
            loadMessages: () => of([]),
            createConversation: create,
            submitRequest: submit,
            clearMessages: () => messages.set([]),
            noteError: () => {},
            clear: () => messages.set([]),
          },
        },
      ],
    });
  });

  it('submits only AUTO from one composer, saves first turn, and leaves worker/RAG readiness to the server', () => {
    const fixture = TestBed.createComponent(AiAssistantPage);
    fixture.detectChanges();
    const page = fixture.componentInstance;
    const root: HTMLElement = fixture.nativeElement;
    expect(root.querySelectorAll('textarea')).toHaveLength(1);
    expect(root.querySelector('[aria-pressed]')).toBeNull();
    expect(root.textContent).not.toContain('Hỏi nhanh');

    availability.set({ status: 'OFFLINE', label: 'AI đang ngoại tuyến' });
    ragAvailable.set(false);
    page.prompt = 'Xin chào';
    expect(page.canSubmit()).toBe(true);
    page.submit();
    expect(create).toHaveBeenCalledTimes(1);
    expect(submit).toHaveBeenCalledExactlyOnceWith('Xin chào', conversation.conversationId, expect.any(String), 'AUTO');
    expect(page.pending()?.requestType).toBe('TAX_RAG'); // accepts the server's decision, not inferred client text.
    expect(page.selected()).toEqual(conversation);
    page.selected.set({ ...conversation, status: 'ARCHIVED' });
    expect(page.canSubmit()).toBe(false);
  });

  it('reuses the saved conversation and exact submission key after ambiguous failure', () => {
    const fixture = TestBed.createComponent(AiAssistantPage);
    fixture.detectChanges();
    const page = fixture.componentInstance;
    page.prompt = 'Câu hỏi đầu';
    submit.mockReturnValueOnce(throwError(() => ({ status: 0 })));
    page.submit();
    expect(page.prompt).toBe('Câu hỏi đầu');
    page.submit();
    expect(create).toHaveBeenCalledTimes(1);
    expect(submit).toHaveBeenCalledTimes(2);
    expect(submit.mock.calls[1]).toEqual(submit.mock.calls[0]);
  });

  it('does not hide a new insufficient-evidence result merely because an earlier answer had that state', () => {
    const fixture = TestBed.createComponent(AiAssistantPage);
    fixture.detectChanges();
    const page = fixture.componentInstance;
    page.selected.set({
      conversationId: 'same-conversation', title: 'Tra cứu', purpose: 'CHAT',
      locale: 'vi-VN', status: 'ACTIVE', createdAt: '', updatedAt: '',
    });
    const earlier: AiMessage = {
      messageId: 'earlier', requestId: 'old-request', conversationId: 'same-conversation',
      role: 'ASSISTANT', status: 'FINAL', sequenceNo: 1, content: '', createdAt: '',
      requestType: 'TAX_RAG', responseKind: 'INSUFFICIENT_EVIDENCE',
    };
    messages.set([earlier]);
    page.pending.set({
      requestId: 'new-request', conversationId: 'same-conversation', requestType: 'TAX_RAG',
      status: 'COMPLETED', version: 3, statusUrl: '', createdAt: '', errorCode: null,
    });
    page.result.set({
      requestId: 'new-request', requestType: 'TAX_RAG', responseKind: 'INSUFFICIENT_EVIDENCE',
      status: 'COMPLETED', answer: null, citations: [],
    });
    expect(page.currentAnswer()).toEqual({ kind: 'insufficient' });
    messages.set([earlier, { ...earlier, messageId: 'new', requestId: 'new-request', sequenceNo: 2 }]);
    expect(page.currentAnswer()).toBeNull(); // exact saved result is now shown by the message stream.
  });

  it('separates safe source citations from general chat and insufficient evidence', () => {
    const fixture = TestBed.createComponent(AiAssistantPage);
    const message = {
      conversationId: 'test-conversation', role: 'ASSISTANT', status: 'FINAL', createdAt: '',
    };
    messages.set([
      {
        ...message, messageId: 'm1', sequenceNo: 1, content: 'Câu trả lời cho bạn',
        requestType: 'CHAT', responseKind: 'GENERAL', answerOrigin: 'SYSTEM_GREETING',
      },
      {
        ...message, messageId: 'm2', sequenceNo: 2, content: 'Theo Nghị định [1] và Thông tư [2]',
        requestType: 'TAX_RAG', responseKind: 'GROUNDED', validationStatus: 'PASS', indexReleaseId: 'current-published-release',
        citations: [
          { index: 1, legalRevisionId: 'test-revision', legalSectionId: 'test-section', citationLabel: 'Nghị định', sourceUrl: 'https://example.gov.vn/' },
          { index: 2, legalRevisionId: 'another-revision', legalSectionId: 'another-section', citationLabel: 'Thông tư', sourceUrl: 'https://example.gov.vn/2' },
        ],
      },
      {
        ...message, messageId: 'm3', sequenceNo: 3, content: 'Không được hiển thị',
        requestType: 'TAX_RAG', responseKind: 'INSUFFICIENT_EVIDENCE',
      },
    ]);
    fixture.detectChanges();
    const root: HTMLElement = fixture.nativeElement;
    expect(root.textContent).toContain('Trợ lý AI · Trò chuyện');
    expect(root.textContent).toContain('Lời chào hệ thống');
    expect(root.textContent).toContain('Có nguồn kiểm chứng');
    expect(root.textContent).toContain('Chưa đủ căn cứ');
    expect(root.textContent).not.toContain('Không được hiển thị');
    expect(root.querySelectorAll('a')).toHaveLength(2);
    expect(root.querySelector('a')?.getAttribute('href')).toBe('https://example.gov.vn/');
    expect(root.querySelector('a')?.getAttribute('rel')).toBe('noopener noreferrer');

    changed.next();
    fixture.detectChanges();
    expect(root.querySelector('a')).toBeNull();
    expect(root.textContent).not.toContain('Câu trả lời cho bạn');
  });
});
