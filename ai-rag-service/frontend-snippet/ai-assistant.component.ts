// Snippet tham chiếu AI Assistant — CHƯA nối vào MerchantPosAdvanceUi, chưa biên dịch.
// Khi tích hợp: dùng global stylesheet/design token/shared component hiện có
// (styles.css, PrimeNG Aura), không tạo theme/màu riêng, không hard-code HEX.
// Frontend không gửi tenant id làm thẩm quyền; quyền do Backend View/Action +
// Authorization quyết định. Luồng bất đồng bộ: POST tạo AI request (202),
// poll GET trạng thái/kết quả để reconnect vẫn lấy được câu trả lời (MCS-44).
import { Component, signal } from '@angular/core';
import { HttpClient } from '@angular/common/http';

interface Citation {
  index: number;
  legalRevisionId: string | null;
  legalSectionId: string | null;
  citationLabel: string;
  sourceUrl: string;
}
interface AiRequestAccepted { requestId: string; status: string; statusUrl: string; }
interface AiResult { requestId: string; status: string; answer: string; citations: Citation[]; }

@Component({
  selector: 'app-ai-assistant-snippet',
  standalone: true,
  template: `
    @if (loading()) { <p>Đang tra cứu căn cứ đã kiểm duyệt…</p> }
    @if (error()) { <p role="alert">{{ error() }}</p> }
    @if (result(); as r) {
      <article>{{ r.answer }}</article>
      <ul>@for (c of r.citations; track c.index) {
        <li>[{{ c.index }}] {{ c.citationLabel }}</li> }
      </ul>
      <p>Câu trả lời AI chỉ hỗ trợ tham khảo; kiểm tra căn cứ trích dẫn trước khi áp dụng.</p>
    }`,
})
export class AiAssistantSnippetComponent {
  loading = signal(false);
  error = signal('');
  result = signal<AiResult | null>(null);

  constructor(private http: HttpClient) {}

  askTaxQuestion(conversationId: string, prompt: string): void {
    this.loading.set(true);
    this.error.set('');
    this.http.post<{ data: AiRequestAccepted }>('/api/v1/ai/requests', {
      conversationId, requestType: 'TAX_RAG', prompt,
    }).subscribe({
      next: (accepted) => this.pollResult(accepted.data.requestId),
      error: (e) => this.showError(e.status),
    });
  }

  private pollResult(requestId: string): void {
    this.http.get<{ data: AiResult }>(`/api/v1/ai/requests/${requestId}/result`)
      .subscribe({
        next: (r) => { this.result.set(r.data); this.loading.set(false); },
        error: (e) => {
          if (e.status === 409) { setTimeout(() => this.pollResult(requestId), 2000); return; }
          this.showError(e.status);
        },
      });
  }

  private showError(status: number): void {
    this.loading.set(false);
    this.error.set(status === 403
      ? 'Bạn không có quyền sử dụng trợ lý AI trong phạm vi hiện tại.'
      : status === 503
        ? 'Dịch vụ AI chưa sẵn sàng (Authorization/model chưa cấu hình).'
        : 'Không tra cứu được căn cứ. Vui lòng thử lại.');
  }
}
