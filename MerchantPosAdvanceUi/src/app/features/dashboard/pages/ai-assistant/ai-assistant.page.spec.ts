import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { Subject, of } from 'rxjs';
import { AiAssistantService, type AiMessage } from '../../../../core/services/ai/ai-assistant.service';
import { WorkspaceRequestContext } from '../../../../core/services/merchants/workspace-request-context.service';
import { AiAssistantPage } from './ai-assistant.page';

describe('Merchant AI Assistant view', () => {
  const ready = { status: 'READY', label: 'AI đang sẵn sàng' };
  let messages: ReturnType<typeof signal<readonly AiMessage[]>>;
  let ragAvailable: ReturnType<typeof signal<boolean>>;
  let changed: Subject<void>;

  beforeEach(() => {
    messages = signal<readonly AiMessage[]>([]);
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
            availability: signal(ready),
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
        requestType: 'TAX_RAG', responseKind: 'GROUNDED', validationStatus: 'PASS',
        citations: [{ index: 1, legalRevisionId: 'test-revision', citationLabel: 'Nghị định', sourceUrl: 'https://example.gov.vn/' }],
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
