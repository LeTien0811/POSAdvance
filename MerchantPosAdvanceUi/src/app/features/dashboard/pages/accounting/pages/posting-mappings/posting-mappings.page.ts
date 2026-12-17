import { PERMISSIONS } from '../../../../../../core/authorization/permissions';
import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { TableModule } from 'primeng/table';
import { finalize } from 'rxjs';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { AuthorizationFacade } from '../../../../../../core/authorization/authorization.facade';
import { PostingMappingService } from '../../../../../../core/services/finance/posting-mapping.service';
import {
  CreatePostingAccountMapping, PostingAccountMapping,
} from '../../../../../../shared/interfaces/posting-mapping.interface';

/**
 * DEC-ACC-03: mapping tài khoản ghi sổ theo phiên bản.
 * Tạo DRAFT -> duyệt APPROVED (server kiểm tra COA/active/postable gồm cả
 * tài khoản phải thu, chồng lấn hiệu lực, capability ACCOUNTING) -> thu hồi
 * RETIRED khi không còn dùng cho ghi sổ mới. Không sửa bản đã duyệt tại chỗ.
 */
@Component({
  standalone: true,
  imports: [CommonModule, FormsModule, TableModule],
  templateUrl: './posting-mappings.page.html',
  styleUrls: ['../../../../../../shared/styles/operation-management.scss'],
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class PostingMappingsPage {
  readonly auth = inject(AuthorizationFacade);
  private readonly api = inject(PostingMappingService);
  private readonly destroyRef = inject(DestroyRef);
  readonly allowed = computed(() =>
    this.auth.ready() && this.auth.can(PERMISSIONS.ACCOUNTING.ACCOUNTING_LEDGER_MANAGEMENT));
  readonly rows = signal<PostingAccountMapping[]>([]);
  readonly loading = signal(false);
  readonly busyId = signal<string | null>(null);
  readonly creating = signal(false);
  readonly error = signal<string | null>(null);
  readonly notice = signal<string | null>(null);
  form: CreatePostingAccountMapping = {
    policyVersion: '', cashAccountCode: '1111', bankAccountCode: '1121',
    revenueAccountCode: '5111', vatOutputAccountCode: '33311',
    cogsAccountCode: '', inventoryAccountCode: '', receivableAccountCode: '', salesReturnsAccountCode: '', refundClearingAccountCode: '',
    effectiveFrom: '', effectiveTo: '',
  };

  constructor() { queueMicrotask(() => this.load()); }

  load(): void {
    if (!this.allowed()) return;
    this.error.set(null); this.loading.set(true);
    this.api.list().pipe(finalize(() => this.loading.set(false)),
      takeUntilDestroyed(this.destroyRef)).subscribe({
      next: rows => this.rows.set(rows ?? []),
      error: () => { this.rows.set([]);
        this.error.set('Không tải được mapping ghi sổ. Kiểm tra quyền ACCOUNTING_LEDGER_MANAGEMENT và ngữ cảnh Merchant.'); },
    });
  }

  create(): void {
    if (!this.allowed() || this.creating()) return;
    const blank = (v?: string | null) => (v?.trim() ? v.trim() : null);
    const body: CreatePostingAccountMapping = {
      ...this.form,
      cogsAccountCode: blank(this.form.cogsAccountCode),
      inventoryAccountCode: blank(this.form.inventoryAccountCode),
      receivableAccountCode: blank(this.form.receivableAccountCode),
      salesReturnsAccountCode: blank(this.form.salesReturnsAccountCode),
      refundClearingAccountCode: blank(this.form.refundClearingAccountCode),
      effectiveTo: blank(this.form.effectiveTo),
    };
    this.error.set(null); this.notice.set(null); this.creating.set(true);
    this.api.create(body).pipe(finalize(() => this.creating.set(false)),
      takeUntilDestroyed(this.destroyRef)).subscribe({
      next: () => { this.notice.set('Đã tạo mapping DRAFT; duyệt để áp dụng.'); this.load(); },
      error: () => this.error.set('Không tạo được mapping. Kiểm tra mã tài khoản thuộc COA của Merchant, đang hoạt động và được phép ghi sổ.'),
    });
  }

  approve(row: PostingAccountMapping): void { this.act(row, 'approve'); }
  retire(row: PostingAccountMapping): void { this.act(row, 'retire'); }

  private act(row: PostingAccountMapping, action: 'approve' | 'retire'): void {
    if (!this.allowed() || this.busyId()) return;
    this.error.set(null); this.notice.set(null); this.busyId.set(row.id);
    this.api[action](row.id).pipe(finalize(() => this.busyId.set(null)),
      takeUntilDestroyed(this.destroyRef)).subscribe({
      next: () => {
        this.notice.set(action === 'approve'
          ? `Đã duyệt mapping ${row.policyVersion}.`
          : `Đã thu hồi mapping ${row.policyVersion}; ghi sổ mới không dùng bản này.`);
        this.load();
      },
      error: () => this.error.set(action === 'approve'
        ? 'Không duyệt được: kiểm tra COA/postable (gồm tài khoản phải thu), chồng lấn hiệu lực và capability ACCOUNTING.'
        : 'Không thu hồi được mapping; chỉ bản APPROVED mới thu hồi được.'),
    });
  }
}
