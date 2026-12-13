import { PERMISSIONS } from '../../../../../../core/authorization/permissions';
import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  effect,
  inject,
  signal,
  untracked,
} from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { TableModule, TableLazyLoadEvent } from 'primeng/table';
import { Subscription, finalize } from 'rxjs';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { AuthorizationFacade } from '../../../../../../core/authorization/authorization.facade';
import { TaxProfileService } from '../../../../../../core/services/merchants/tax-profile.service';
import {
  TaxProfileDraft,
  TaxProfileVersion,
  TaxProfileTimeline,
} from '../../../../../../shared/interfaces/tax-profile.interface';
@Component({
  standalone: true,
  imports: [CommonModule, FormsModule, TableModule],
  templateUrl: './tax-profiles.page.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class TaxProfilesPage {
  readonly permissions = PERMISSIONS;
  readonly auth = inject(AuthorizationFacade);
  private readonly api = inject(TaxProfileService);
  private readonly destroyRef = inject(DestroyRef);
  readonly rows = signal<TaxProfileVersion[]>([]);
  readonly total = signal(0);
  readonly inherited = signal<TaxProfileVersion | null>(null);
  readonly timeline = signal<TaxProfileTimeline | null>(null);
  readonly error = signal<string | null>(null);
  readonly inheritanceError = signal<string | null>(null);
  readonly notice = signal<string | null>(null);
  readonly loading = signal(false);
  readonly busy = signal(false);
  previous: string | null = null;
  page = 0;
  size = 10;
  at = new Date().toISOString();
  draft = this.empty();
  private subscriptions: Subscription[] = [];
  private attempt?: { body: string; key: string };
  constructor() {
    effect(() => {
      this.auth.ready();
      this.auth.can(PERMISSIONS.ACCOUNTING.TAX_PROFILE_VIEW);
      this.auth.context.currentStoreId();
      untracked(() => {
        this.subscriptions.forEach((s) => s.unsubscribe());
        this.rows.set([]);
        this.total.set(0);
        this.inherited.set(null);
        this.timeline.set(null);
        this.error.set(null);
        this.inheritanceError.set(null);
        this.notice.set(null);
        this.busy.set(false);
        this.newDraft();
        this.load();
      });
    });
  }
  private empty(): TaxProfileDraft {
    return {
      taxpayerId: '',
      taxCode: '',
      legalName: '',
      taxpayerType: 'ENTERPRISE',
      calculationMethod: 'CREDIT_METHOD',
      directTaxBasis: null,
      vatRegistered: true,
      roundingPolicy: 'PER_LINE',
      defaultVatPricePolicy: 'INCLUSIVE',
      effectiveFrom: '',
      effectiveTo: null,
      changeReason: '',
    };
  }
  load() {
    if (!this.auth.ready() || !this.auth.can(PERMISSIONS.ACCOUNTING.TAX_PROFILE_VIEW)) return;
    this.error.set(null);
    this.loading.set(true);
    this.subscriptions.push(
      this.api
        .history(this.page, this.size)
        .pipe(
          finalize(() => this.loading.set(false)),
          takeUntilDestroyed(this.destroyRef),
        )
        .subscribe({
          next: (p) => {
            this.rows.set(p.content);
            this.total.set(p.totalElements);
          },
          error: () =>
            this.error.set('Không đọc được hồ sơ thuế; kiểm tra quyền và trạng thái dịch vụ.'),
        }),
    );
    this.subscriptions.push(
      this.api
        .timeline()
        .pipe(takeUntilDestroyed(this.destroyRef))
        .subscribe({
          next: (t) => this.timeline.set(t),
          error: () =>
            this.error.set(
              'Không đọc được lịch sử quyết định; không suy ra phê duyệt từ bản draft.',
            ),
        }),
    );
    this.resolve();
  }
  lazy(e: TableLazyLoadEvent) {
    this.size = e.rows ?? 10;
    this.page = Math.floor((e.first ?? 0) / this.size);
    this.load();
  }
  resolve() {
    const store = this.auth.context.currentStoreId();
    this.inherited.set(null);
    this.inheritanceError.set(null);
    if (!store || !this.auth.can(PERMISSIONS.ACCOUNTING.TAX_PROFILE_VIEW)) return;
    if (!Number.isFinite(Date.parse(this.at))) {
      this.inheritanceError.set('Thời điểm phải là ISO có múi giờ.');
      return;
    }
    this.subscriptions.push(
      this.api
        .inherited(store, this.at)
        .pipe(takeUntilDestroyed(this.destroyRef))
        .subscribe({
          next: (p) => this.inherited.set(p),
          error: () =>
            this.inheritanceError.set(
              'Chưa có hồ sơ Merchant được phê duyệt/còn hiệu lực cho Store tại thời điểm này, hoặc thiếu quyền. Không dùng thuế 0 để thay thế.',
            ),
        }),
    );
  }
  newDraft() {
    this.previous = null;
    this.draft = this.empty();
    this.attempt = undefined;
  }
  revise(p: TaxProfileVersion) {
    if (
      p.approvalStatus !== 'DRAFT' ||
      !this.auth.can(PERMISSIONS.ACCOUNTING.TAX_PROFILE_CHANGE_REQUEST)
    )
      return;
    this.previous = p.versionId;
    this.draft = {
      taxpayerId: p.taxpayerId,
      taxCode: p.taxCode,
      legalName: p.legalName,
      taxpayerType: p.taxpayerType,
      calculationMethod: p.calculationMethod,
      directTaxBasis: p.directTaxBasis,
      vatRegistered: p.vatRegistered,
      roundingPolicy: p.roundingPolicy,
      defaultVatPricePolicy: p.defaultVatPricePolicy,
      effectiveFrom: p.effectiveFrom,
      effectiveTo: p.effectiveTo,
      changeReason: '',
    };
    this.attempt = undefined;
  }
  classification() {
    if (this.draft.taxpayerType === 'HOUSEHOLD_BUSINESS') {
      this.draft.calculationMethod = 'DIRECT_METHOD';
      this.draft.directTaxBasis = 'TURNOVER';
    } else if (this.draft.calculationMethod === 'CREDIT_METHOD') this.draft.directTaxBasis = null;
  }
  save() {
    if (
      this.busy() ||
      !this.auth.can(
        this.previous
          ? PERMISSIONS.ACCOUNTING.TAX_PROFILE_CHANGE_REQUEST
          : PERMISSIONS.ACCOUNTING.TAX_PROFILE_MANAGEMENT,
      )
    )
      return;
    const d = this.draft;
    if (
      !d.taxpayerId.trim() ||
      !d.taxCode.trim() ||
      !d.legalName.trim() ||
      !d.changeReason.trim() ||
      !Number.isFinite(Date.parse(d.effectiveFrom)) ||
      (d.effectiveTo &&
        (!Number.isFinite(Date.parse(d.effectiveTo)) ||
          Date.parse(d.effectiveTo) <= Date.parse(d.effectiveFrom)))
    ) {
      this.error.set('Nhập đủ thông tin và thời gian hiệu lực hợp lệ.');
      return;
    }
    const body = JSON.stringify([this.previous, d]);
    if (!this.attempt || this.attempt.body !== body)
      this.attempt = { body, key: crypto.randomUUID() };
    this.busy.set(true);
    this.notice.set(null);
    this.error.set(null);
    this.subscriptions.push(
      this.api
        .save({ ...d }, this.previous, this.attempt.key)
        .pipe(
          finalize(() => this.busy.set(false)),
          takeUntilDestroyed(this.destroyRef),
        )
        .subscribe({
          next: (p) => {
            this.notice.set(
              `Server đã lưu DRAFT ${p.versionId}; chưa kích hoạt thuế hoặc thay đổi Order.`,
            );
            this.previous = p.versionId;
            this.load();
          },
          error: () =>
            this.error.set(
              'Không lưu được draft; kiểm tra permission, phân loại, hiệu lực hoặc xung đột phiên bản.',
            ),
        }),
    );
  }
}
