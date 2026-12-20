import { signal } from '@angular/core';
import { SystemSessionService } from '../../../core/system-session.service';
import { HttpErrorResponse, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ActivatedRoute } from '@angular/router';
import { EMPTY, of, Subject, throwError } from 'rxjs';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { SystemApiService } from '../../../core/system-api.service';
import { systemHttpInterceptor } from '../../../core/system-http.interceptor';
import { LEGAL_UPLOAD_SAME_ORIGIN, LegalDocumentUploadReceipt, LegalKnowledgeApi } from './legal-knowledge.api';
import { LegalKnowledgePage } from './legal-knowledge.page';
import { machineLegalKnowledgeRoutes } from './legal-knowledge.routes';

const RECEIPT: LegalDocumentUploadReceipt = {
  documentId: 'document-1', revisionId: 'revision-1', reviewStatus: 'PENDING_REVIEW',
};
const FILE = new File(['Nội dung QA'], 'qa.md', { type: 'text/markdown' });
const URL = '/api/v1/legal-documents';
const FORM = {
  file: FILE, title: '  Văn bản QA  ', documentNumber: 'QA-01', issuingAuthority: '',
  sourceUrl: 'https://example.test/qa', effectiveFrom: '2026-01-01', effectiveTo: '',
};

describe('LegalKnowledgeApi: tải lên qua Gateway', () => {
  let http: HttpTestingController;

  function configure(enabled: boolean): LegalKnowledgeApi {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(withInterceptors([systemHttpInterceptor])),
        provideHttpClientTesting(),
        { provide: LEGAL_UPLOAD_SAME_ORIGIN, useValue: enabled },
      ],
    });
    http = TestBed.inject(HttpTestingController);
    return TestBed.inject(LegalKnowledgeApi);
  }

  afterEach(() => http?.verify());

  it('gửi multipart tới same-origin, dùng session hệ thống và chỉ nhận kết quả tạo chờ duyệt', () => {
    const api = configure(true);
    const values: LegalDocumentUploadReceipt[] = [];
    api.upload(FORM).subscribe(value => values.push(value));
    const req = http.expectOne({ method: 'POST', url: URL });
    const form = req.request.body as FormData;
    expect((form.get('file') as File).name).toBe('qa.md');
    expect(form.get('title')).toBe('Văn bản QA');
    expect(form.get('documentNumber')).toBe('QA-01');
    expect(form.get('sourceUrl')).toBe('https://example.test/qa');
    expect(form.get('effectiveFrom')).toBe('2026-01-01');
    expect(form.get('knowledgeKind')).toBe('LEGAL');
    expect(form.has('issuingAuthority')).toBe(false);
    expect(form.has('effectiveTo')).toBe(false);
    expect(form.has('merchantId')).toBe(false);
    expect(req.request.headers.has('Content-Type')).toBe(false);
    expect(req.request.headers.get('X-Membership-Domain')).toBe('SYSTEM');
    expect(req.request.withCredentials).toBe(true);
    req.flush({ data: RECEIPT }, { status: 201, statusText: 'Created' });
    expect(values).toEqual([RECEIPT]);
  });

  it('không gửi file nếu chưa cấu hình same-origin', () => {
    const api = configure(false);
    const error = vi.fn();
    api.upload(FORM).subscribe({ error });
    http.expectNone(URL);
    expect(error).toHaveBeenCalledOnce();
  });

  it('không báo đã nạp khi Gateway trả 200 hoặc thiếu receipt', () => {
    const api = configure(true);
    const error = vi.fn();
    api.upload(FORM).subscribe({ error });
    http.expectOne(URL).flush({ data: {} });
    expect(error).toHaveBeenCalledOnce();
  });
});

describe('LegalKnowledgePage: modal nạp văn bản', () => {
  let fixture: ComponentFixture<LegalKnowledgePage>;
  let page: LegalKnowledgePage;
  const upload = vi.fn<LegalKnowledgeApi['upload']>();
  const list = vi.fn<SystemApiService['listLegalDocuments']>();

  beforeEach(() => {
    upload.mockReset();
    list.mockReset();
    list.mockReturnValue(of({ data: { items: [] } }));
    TestBed.configureTestingModule({
      imports: [LegalKnowledgePage],
      providers: [
        { provide: ActivatedRoute, useValue: { snapshot: { data: machineLegalKnowledgeRoutes[0].data } } },
        { provide: SystemApiService, useValue: { listLegalDocuments: list } },
        { provide: LegalKnowledgeApi, useValue: { upload } },
        { provide: SystemSessionService, useValue: {
          views: signal([{ id: 'AI_KNOWLEDGE_REVIEW', actions: ['CREATE'] }]),
        } },
      ],
    });
    fixture = TestBed.createComponent(LegalKnowledgePage);
    page = fixture.componentInstance;
    fixture.detectChanges();
  });

  const select = (file: File): void => {
    page.selectFile({ target: { files: { item: () => file } } } as unknown as Event);
  };

  it('mở từ nút thật, chặn gửi trùng và chỉ tải lại danh sách sau receipt', () => {
    const pending = new Subject<LegalDocumentUploadReceipt>();
    upload.mockReturnValue(pending);
    const button = fixture.nativeElement.querySelector('[section-header-actions] button') as HTMLButtonElement;
    expect(button.textContent).toContain('Nạp văn bản');
    button.click();
    expect(page.opened()).toBe(true);
    page.form.controls.title.setValue('  Văn bản QA  ');
    select(FILE);
    page.submit();
    page.submit();
    page.close();
    expect(upload).toHaveBeenCalledOnce();
    expect(page.opened()).toBe(true);
    expect(list).toHaveBeenCalledOnce();
    list.mockReturnValue(of({ data: { items: [{ title: 'Văn bản QA', latestReviewStatus: 'PENDING_REVIEW' }] } }));
    pending.next(RECEIPT);
    pending.complete();
    fixture.detectChanges();
    expect(page.opened()).toBe(false);
    expect(page.saving()).toBe(false);
    expect(fixture.nativeElement.textContent).toContain('Chờ duyệt');
    expect(fixture.nativeElement.textContent).toContain('Văn bản QA');
    expect(list).toHaveBeenCalledTimes(2);
  });

  it('đọc pagination của Machine và yêu cầu đúng offset khi đổi trang', () => {
    const late = new Subject<unknown>();
    list.mockReturnValueOnce(of({ data: {
      items: [{ title: 'Trang 1' }], pagination: { offset: 0, limit: 20, hasNext: true },
    } }));
    const root = fixture.nativeElement as HTMLElement;
    const findButton = (label: string) => Array.from(root.querySelectorAll('button'))
      .find(button => button.textContent?.trim() === label);
    findButton('Tải lại dữ liệu')?.click();
    fixture.detectChanges();
    const next = findButton('Trang sau');
    expect(next).toBeDefined();
    list.mockReturnValueOnce(late);
    next?.click();
    expect(list).toHaveBeenLastCalledWith(20);
    list.mockReturnValueOnce(of({ data: {
      items: [{ title: 'Trang mới nhất' }], pagination: { offset: 0, limit: 20, hasNext: false },
    } }));
    findButton('Tải lại dữ liệu')?.click();
    late.next({ data: { items: [{ title: 'Trang cũ phản hồi trễ' }] } });
    fixture.detectChanges();
    expect(list).toHaveBeenLastCalledWith(0);
    expect(root.textContent).toContain('Trang mới nhất');
    expect(root.textContent).not.toContain('Trang cũ phản hồi trễ');
  });

  it('chặn tệp không hỗ trợ, ngày đảo hoặc URL không hợp lệ trước khi POST', () => {
    upload.mockReturnValue(EMPTY);
    page.open();
    page.form.controls.title.setValue('QA');
    select(new File(['content'], 'bad.exe'));
    page.submit();
    expect(page.error()).toContain('PDF');
    select(FILE);
    page.form.patchValue({ effectiveFrom: '2026-02-02', effectiveTo: '2026-02-01' });
    page.submit();
    expect(page.error()).toContain('Ngày hết hiệu lực');
    page.form.patchValue({ effectiveTo: '', sourceUrl: 'javascript:alert(1)' });
    page.submit();
    expect(page.error()).toContain('HTTP');
    expect(upload).not.toHaveBeenCalled();
  });

  it('hiện lỗi cấu hình đọc PDF cụ thể thay vì thông báo 503 chung', () => {
    upload.mockReturnValue(throwError(() => new HttpErrorResponse({
      status: 503, error: { code: 'PDF_EXTRACTION_UNAVAILABLE', detail: 'raw diagnostic' },
    })));
    page.open();
    page.form.controls.title.setValue('QA');
    select(new File(['QA'], 'source.pdf', { type: 'application/pdf' }));
    page.submit();
    expect(page.error()).toContain('chưa bật trích xuất PDF');
    expect(page.error()).not.toContain('raw diagnostic');
    expect(page.opened()).toBe(true);
    expect(list).toHaveBeenCalledOnce();
  });

  it('giữ modal và dữ liệu khi Backend từ chối, không báo thành công', () => {
    upload.mockReturnValue(throwError(() => new HttpErrorResponse({ status: 403 })));
    page.open();
    page.form.controls.title.setValue('QA');
    select(FILE);
    page.submit();
    expect(page.opened()).toBe(true);
    expect(page.saving()).toBe(false);
    expect(page.form.controls.title.value).toBe('QA');
    expect(page.file()).toBe(FILE);
    expect(page.error()).toContain('Bạn không có quyền');
    expect(page.notice()).toBe('');
    expect(list).toHaveBeenCalledOnce();
  });
});
