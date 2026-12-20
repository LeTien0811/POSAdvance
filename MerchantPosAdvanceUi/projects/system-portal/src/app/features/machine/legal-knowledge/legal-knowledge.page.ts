import { SystemSessionService } from '../../../core/system-session.service';
import { Component, DestroyRef, inject, signal, viewChild } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { NonNullableFormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { DialogModule } from 'primeng/dialog';
import { finalize } from 'rxjs';
import { SystemSectionPageComponent } from '../../../shared/section-page.component';
import { describeLegalUploadError, LegalKnowledgeApi } from './legal-knowledge.api';
import { LegalIndexReleasesComponent } from './legal-index-releases.component';
import { LegalReviewComponent } from './legal-review.component';

@Component({
  selector: 'app-system-legal-knowledge-page',
  standalone: true,
  imports: [SystemSectionPageComponent, DialogModule, ReactiveFormsModule, LegalReviewComponent, LegalIndexReleasesComponent],
  templateUrl: './legal-knowledge.page.html',
  styleUrl: './legal-knowledge.page.css',
})
export class LegalKnowledgePage {
  private readonly session = inject(SystemSessionService);
  can(action: 'READ' | 'CREATE' | 'INDEX_READ'): boolean {
    return this.session.views().some(view => view.id === 'AI_KNOWLEDGE_REVIEW' && view.actions.includes(action));
  }

  private readonly api = inject(LegalKnowledgeApi);
  private readonly destroyRef = inject(DestroyRef);
  private readonly section = viewChild(SystemSectionPageComponent);

  readonly form = inject(NonNullableFormBuilder).group({
    title: ['', [Validators.required, Validators.maxLength(512)]],
    documentNumber: ['', Validators.maxLength(128)],
    issuingAuthority: ['', Validators.maxLength(256)],
    sourceUrl: ['', Validators.maxLength(1024)],
    effectiveFrom: [''],
    effectiveTo: [''],
  });

  readonly opened = signal(false);
  readonly saving = signal(false);
  readonly file = signal<File | null>(null);
  readonly fileInputVersion = signal(0);
  readonly error = signal('');
  readonly notice = signal('');

  open(): void {
    if (!this.can('CREATE') || this.saving()) return;
    this.form.reset();
    this.file.set(null);
    this.fileInputVersion.update(value => value + 1);
    this.error.set('');
    this.notice.set('');
    this.opened.set(true);
  }

  refreshAfterReview(): void {
    this.section()?.reloadAll();
  }

  close(): void {
    if (!this.saving()) this.opened.set(false);
  }

  selectFile(event: Event): void {
    const input = event.target as HTMLInputElement;
    this.file.set(input.files?.item(0) ?? null);
    this.error.set('');
  }

  submit(): void {
    if (!this.can('CREATE') || !this.opened() || this.saving()) return;
    const fields = this.form.getRawValue();
    const file = this.file();
    const problem = this.validate(fields, file);
    this.error.set(problem);
    if (problem || !file) return;

    this.saving.set(true);
    this.api.upload({ ...fields, file })
      .pipe(takeUntilDestroyed(this.destroyRef), finalize(() => this.saving.set(false)))
      .subscribe({
        next: () => {
          this.opened.set(false);
          this.notice.set('Đã nạp văn bản. Trạng thái: Chờ duyệt các đoạn đã tách. Văn bản chưa được công bố.');
          this.section()?.reloadAll();
        },
        error: (error: unknown) => this.error.set(describeLegalUploadError(error)),
      });
  }

  private validate(fields: ReturnType<LegalKnowledgePage['form']['getRawValue']>, file: File | null): string {
    if (!fields.title.trim()) return 'Nhập tiêu đề văn bản.';
    if (this.form.invalid) return 'Một trường thông tin vượt giới hạn cho phép.';
    if (!file) return 'Chọn một tệp văn bản gốc.';
    if (!/\.(?:txt|md|markdown|pdf)$/i.test(file.name)) return 'Chọn tệp TXT, Markdown hoặc PDF có lớp văn bản.';
    if (!file.size) return 'Tệp đã chọn không có nội dung.';
    if (fields.effectiveFrom && fields.effectiveTo && fields.effectiveTo <= fields.effectiveFrom) {
      return 'Ngày hết hiệu lực phải sau ngày hiệu lực.';
    }
    if (fields.sourceUrl.trim()) {
      try {
        const url = new URL(fields.sourceUrl.trim());
        if (!['http:', 'https:'].includes(url.protocol) || url.username || url.password) {
          return 'Đường dẫn nguồn phải là URL HTTP hoặc HTTPS, không chứa thông tin đăng nhập.';
        }
      } catch {
        return 'Đường dẫn nguồn phải là URL HTTP hoặc HTTPS hợp lệ.';
      }
    }
    return '';
  }
}
