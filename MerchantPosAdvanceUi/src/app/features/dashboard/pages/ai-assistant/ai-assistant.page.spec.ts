import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { Subject, of } from 'rxjs';
import { AiAssistantService, type AiConversation, type AiMessage } from '../../../../core/services/ai/ai-assistant.service';
import { WorkspaceRequestContext } from '../../../../core/services/merchants/workspace-request-context.service';
import { AiAssistantPage } from './ai-assistant.page';

describe('Merchant AI Assistant view', () => {
  const ready = { status: 'READY', label: 'AI đang sẵn sàng' };
  let messages: ReturnType<typeof signal<readonly AiMessage[]>>;
  let ragAvailable: ReturnType<typeof signal<boolean>>;
  let changed: Subject<void>;
  let availability: ReturnType<typeof signal<typeof ready>>;

  beforeEach(() => {
    messages = signal<readonly AiMessage[]>([]);
    availability = signal(ready);
    ragAvailable = signal(false);
    changed = new Subject<void>();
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
            clear: () => messages.set([]),
          },
        },
      ],
    });
  });

  it('shows disabled legal search until runtime advertises the capability', () => {
    const fixture = TestBed.createComponent(AiAssistantPage);
    fixture.detectChanges();
    const root: HTMLElement = fixture.nativeElement;
    const buttons = root.querySelectorAll<HTMLButtonElement>('.mode-options button');
    expect(buttons[0].getAttribute('aria-pressed')).toBe('true');
    expect(buttons[1].disabled).toBe(true);
    expect(buttons[1].textContent).toContain('Chưa khả dụng');

    ragAvailable.set(true);
    fixture.detectChanges();
    buttons[1].click();
    fixture.detectChanges();
    expect(buttons[1].getAttribute('aria-pressed')).toBe('true');
    expect(root.querySelector('#mode-help')?.textContent).toContain('Tạo hoặc chọn hội thoại');
    expect(root.querySelector<HTMLButtonElement>('button[type=submit]')?.disabled).toBe(true);
  });

  it('allows checked legal search with an active conversation when the separate CHAT worker is asleep/offline', () => {
    const fixture = TestBed.createComponent(AiAssistantPage);
    fixture.detectChanges();
    const page = fixture.componentInstance;
    const conversation: AiConversation = {
      conversationId: 'current-conversation', title: 'Tra cứu', purpose: 'CHAT',
      locale: 'vi-VN', status: 'ACTIVE', createdAt: '', updatedAt: '',
    };
    ragAvailable.set(true);
    availability.set({ status: 'OFFLINE', label: 'AI đang ngoại tuyến' });
    page.selected.set(conversation);
    expect(page.canSubmit()).toBe(false); // CHAT cannot submit offline.
    page.chooseMode('TAX_RAG');
    expect(page.canSubmit()).toBe(true); // published index is independent.
    page.selected.set({ ...conversation, status: 'ARCHIVED' });
    expect(page.canSubmit()).toBe(false);
    page.selected.set(conversation);
    ragAvailable.set(false);
    expect(page.canSubmit()).toBe(false); // runtime revoked readiness.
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
        requestType: 'CHAT', responseKind: 'GENERAL',
      },
      {
        ...message, messageId: 'm2', sequenceNo: 2, content: 'Theo Nghị định [1]',
        requestType: 'TAX_RAG', responseKind: 'GROUNDED', validationStatus: 'PASS', indexReleaseId: 'current-published-release',
        citations: [{ index: 1, legalRevisionId: 'test-revision', legalSectionId: 'test-section', citationLabel: 'Nghị định', sourceUrl: 'https://example.gov.vn/' }],
      },
      {
        ...message, messageId: 'm3', sequenceNo: 3, content: 'Không được hiển thị',
        requestType: 'TAX_RAG', responseKind: 'INSUFFICIENT_EVIDENCE',
      },
    ]);
    fixture.detectChanges();
    const root: HTMLElement = fixture.nativeElement;
    expect(root.textContent).toContain('Hỏi đáp thường');
    expect(root.textContent).toContain('Chưa đủ căn cứ');
    expect(root.textContent).not.toContain('Không được hiển thị');
    expect(root.querySelectorAll('a')).toHaveLength(1);
    expect(root.querySelector('a')?.getAttribute('href')).toBe('https://example.gov.vn/');
    expect(root.querySelector('a')?.getAttribute('rel')).toBe('noopener noreferrer');

    changed.next();
    fixture.detectChanges();
    expect(root.querySelector('a')).toBeNull();
    expect(root.textContent).not.toContain('Câu trả lời cho bạn');
  });
});
