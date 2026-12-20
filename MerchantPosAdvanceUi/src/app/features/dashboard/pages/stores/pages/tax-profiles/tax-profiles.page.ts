import { PERMISSIONS } from '../../../../../../core/authorization/permissions';
import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  computed,
  effect,
  inject,
  signal,
  untracked,
} from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { TableModule, TableLazyLoadEvent } from 'primeng/table';
import {
  EMPTY,
  Observable,
  Subject,
  catchError,
  defer,
  exhaustMap,
  finalize,
  forkJoin,
  map,
  of,
  switchMap,
  tap,
} from 'rxjs';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { AuthorizationFacade } from '../../../../../../core/authorization/authorization.facade';
import { errorCodeOf, knownErrorMessage } from '../../../../../../core/error-message-mapper';
import { TaxProfileService } from '../../../../../../core/services/merchants/tax-profile.service';
import {
  TaxCalculationMethod,
  TaxConfiguration,
  TaxConfigurationRequest,
  TaxCurrentConfiguration,
  TaxDirectBasis,
  TaxFilingPeriod,
  TaxProfileVersion,
  TaxRoundingPolicy,
  TaxVatPricePolicy,
  TaxpayerType,
} from '../../../../../../shared/interfaces/tax-profile.interface';

type ApplyMode = 'NOW' | 'FUTURE';
type TaxField = 'taxpayerType'|'calculationMethod'|'filingPeriod'|'directTaxBasis'|'vatRegistered'|'legalName'|'futureAt';

interface TaxMethodPeriodLock {
  nextEffectiveFrom: string;
  filingPeriod: TaxFilingPeriod;
}

interface TaxForm {
  calculationMethod: TaxCalculationMethod | '';
  filingPeriod: TaxFilingPeriod | '';
  directTaxBasis: TaxDirectBasis | null;
  legalName: string;
  taxpayerType: TaxpayerType | '';
  vatRegistered: boolean;
  roundingPolicy: TaxRoundingPolicy;
  defaultVatPricePolicy: TaxVatPricePolicy;
  changeReason: string;
}

/**
 * Cấu hình thuế cấp Chuỗi Kinh Doanh (TAX-UNLOCK-1): hai lựa chọn
 * cốt lõi (phương pháp + kỳ kê khai) lên đầu form, lưu trực tiếp
 * không qua bản nháp/phê duyệt. Điểm Kinh Doanh thừa hưởng cấu
 * hình của Chuỗi. Lưu dùng exhaustMap (bấm đúp bị bỏ qua, không
 * hủy request đang bay) và vòng đời Idempotency-Key: giữ key khi
 * lỗi mạng/5xx (kết quả chưa chắc chắn), reset key khi sửa form,
 * khi lưu thành công và khi lỗi 4xx xác định.
 */
@Component({
  standalone: true,
  imports: [CommonModule, FormsModule, TableModule],
  templateUrl: './tax-profiles.page.html',
  styleUrl: './tax-profiles.page.css',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class TaxProfilesPage {
  readonly permissions = PERMISSIONS;
  readonly auth = inject(AuthorizationFacade);
  private readonly api = inject(TaxProfileService);
  private readonly destroyRef = inject(DestroyRef);

  readonly current = signal<TaxCurrentConfiguration | null>(null);
  readonly currentConfiguration = computed(
    () => this.current()?.configuration ?? null,
  );
  /** Cấu hình vừa lưu hẹn tương lai, hiện riêng khỏi cấu hình đang áp dụng. */
  readonly scheduled = signal<TaxConfiguration | null>(null);
  readonly rows = signal<TaxProfileVersion[]>([]);
  readonly total = signal(0);
  readonly error = signal<string | null>(null);
  readonly notice = signal<string | null>(null);
  readonly methodPeriodLock = signal<TaxMethodPeriodLock | null>(null);
  readonly fieldErrors = signal<Partial<Record<TaxField,string>>>({});
  readonly hasMerchantContext = computed(() => ['MERCHANT','STORE'].includes(this.auth.context.contextType()) && !!this.auth.context.merchantId());
  readonly advancedSummary = computed(() => { this.formVersion(); return `Mặc định: ${this.pricePolicyLabel(this.form.defaultVatPricePolicy)} · ${this.roundingLabel(this.form.roundingPolicy)}`; });
  readonly advanced = signal(false);
  readonly loading = signal(false);
  readonly busy = signal(false);
  readonly canView = computed(() =>
    this.auth.can(PERMISSIONS.ACCOUNTING.TAX_PROFILE_VIEW),
  );
  readonly canManage = computed(() =>
    this.auth.can(PERMISSIONS.ACCOUNTING.TAX_PROFILE_MANAGEMENT),
  );
  readonly directSelected = computed(
    () => this.formVersion() >= 0 && this.form.calculationMethod === 'DIRECT_METHOD',
  );
  readonly household = computed(
    () => this.formVersion() >= 0 && this.form.taxpayerType === 'HOUSEHOLD_BUSINESS',
  );
  readonly quickNeedsDetails = computed(() => {
    const config = this.currentConfiguration();
    if (this.directSelected()) {
      return config?.calculationMethod !== 'DIRECT_METHOD' ||
        config.directTaxBasis !== 'TURNOVER' || !config.taxpayerType;
    }
    return this.formVersion() >= 0 && this.form.calculationMethod === 'CREDIT_METHOD' &&
      !!config?.taxpayerType && config.taxpayerType !== 'ENTERPRISE';
  });
  readonly localTimeZone = Intl.DateTimeFormat().resolvedOptions().timeZone;

  form: TaxForm = this.emptyForm();
  applyMode: ApplyMode = 'NOW';
  /** Thời điểm hẹn áp dụng theo giờ địa phương (datetime-local). */
  futureAt = '';
  page = 0;
  size = 10;

  private formDirty = false;
  /** Tăng mỗi lần form đổi để computed đọc lại form thường (không phải signal). */
  private readonly formVersion = signal(0);
  private attempt?: { body: string; key: string };
  private readonly loadedScope = signal<string | null>(null);
  readonly scopeReady = computed(() => {
    const scope = this.scopeKey();
    return scope !== null && scope === this.loadedScope();
  });
  private loadSeq = 0;
  private scopeGeneration = 0;
  private readonly load$ = new Subject<void>();
  private readonly save$ = new Subject<void>();

  constructor() {
    // Đọc dữ liệu: một Subject + switchMap hủy request cũ khi đổi
    // Chuỗi/trang, catchError nằm trong switchMap.
    this.load$
      .pipe(
        switchMap(() => {
          if (!this.auth.ready() || !this.canView() || !this.hasMerchantContext()) {
            return EMPTY;
          }
          const scope = this.scopeKey();
          if (scope === null) return EMPTY;
          const merchantId = this.auth.context.merchantId();
          const seq = ++this.loadSeq;
          this.loading.set(true);
          return forkJoin({
            current: this.api.current(),
            history: this.api.history(this.page, this.size),
          }).pipe(
            map((result) => ({ ...result, scope, merchantId })),
            catchError((error: unknown) => {
              if (scope === this.scopeKey()) {
                this.error.set(this.loadErrorMessage(error));
              }
              return EMPTY;
            }),
            // Chỉ request mới nhất mới tắt loading.
            finalize(() => {
              if (seq === this.loadSeq) {
                this.loading.set(false);
              }
            }),
          );
        }),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe(({ current, history, scope, merchantId }) => {
        // Response của Chuỗi cũ không ghi đè Chuỗi đang chọn.
        if (scope !== this.scopeKey()) {
          return;
        }
        if (current.merchantId && current.merchantId !== merchantId) {
          this.loadedScope.set(null);
          this.error.set('Cấu hình trả về không thuộc Chuỗi đang chọn. Hãy tải lại.');
          return;
        }
        this.loadedScope.set(scope);
        this.current.set(current);
        this.rows.set(history.content);
        this.total.set(history.totalElements);
        if (!this.formDirty) {
          this.prefill(current.configuration);
        }
      });

    // Lưu cấu hình: exhaustMap bỏ qua bấm Lưu/Enter khi đang bay.
    this.save$
      .pipe(
        exhaustMap(() => defer(() => this.performSave())),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe();

    // Đổi Chuỗi/quyền: reset trạng thái và nạp lại; không hủy
    // request lưu đang bay (kết quả của Chuỗi cũ bị bỏ khi về).
    effect(() => {
      this.scopeKey();
      untracked(() => {
        this.scopeGeneration++;
        this.loadedScope.set(null);
        this.advanced.set(false);
        this.current.set(null);
        this.scheduled.set(null);
        this.methodPeriodLock.set(null);
        this.rows.set([]);
        this.total.set(0);
        this.error.set(null);
        this.notice.set(null);
        this.fieldErrors.set({});
        this.page = 0;
        this.resetForm();
        this.load$.next();
      });
    });
  }

  private scopeKey(): string | null {
    if (!this.auth.ready() || !this.canView() || !this.hasMerchantContext()) return null;
    return JSON.stringify([
      this.auth.context.contextType(),
      this.auth.context.merchantId(),
      this.auth.context.currentStoreId(),
      this.auth.membershipId?.(),
    ]);
  }

  openDetails(): void {
    this.error.set(null);
    this.fieldErrors.set({});
    this.advanced.set(true);
    if (this.form.calculationMethod === 'DIRECT_METHOD' && this.currentConfiguration()?.calculationMethod !== 'DIRECT_METHOD') {
      // Không lấy loại người nộp thuế mặc định của form làm dữ liệu đã xác nhận.
      this.form.taxpayerType = this.currentConfiguration()?.taxpayerType ?? '';
    }
    if (this.form.calculationMethod === 'CREDIT_METHOD') this.form.vatRegistered = false;
    this.onFormEdit();
  }

  useNextPeriodBoundary(): void {
    const lock = this.methodPeriodLock();
    if (!lock || !this.scopeReady() || !this.canManage() || this.busy()) return;
    if (!this.advanced()) this.openDetails();
    const local = new Date(lock.nextEffectiveFrom);
    const pad = (value: number) => String(value).padStart(2, '0');
    this.futureAt = `${local.getFullYear()}-${pad(local.getMonth() + 1)}-${pad(local.getDate())}T${pad(local.getHours())}:${pad(local.getMinutes())}`;
    this.applyMode = 'FUTURE';
    this.onFormEdit('futureAt');
    this.error.set(null);
    this.notice.set('Đã điền mốc kỳ kế tiếp vào phần hẹn áp dụng. Hãy kiểm tra nội dung và bấm Lưu cấu hình để gửi yêu cầu.');
  }

  private readMethodPeriodLock(error: unknown): TaxMethodPeriodLock | null {
    const details = (error as { error?: { details?: { nextEffectiveFrom?: unknown; filingPeriod?: unknown } } } | null)?.error?.details;
    const timestamp = details?.nextEffectiveFrom;
    const period = details?.filingPeriod;
    if (typeof timestamp !== 'string' || !timestamp.endsWith('+07:00') ||
        !Number.isFinite(Date.parse(timestamp)) || (period !== 'MONTHLY' && period !== 'QUARTERLY')) return null;
    return { nextEffectiveFrom: timestamp, filingPeriod: period };
  }

  formatVietnamBoundary(value: string): string {
    return new Intl.DateTimeFormat('vi-VN', {
      dateStyle: 'short', timeStyle: 'short', timeZone: 'Asia/Ho_Chi_Minh',
    }).format(new Date(value));
  }

  private emptyForm(): TaxForm {
    return {
      calculationMethod: '',
      filingPeriod: '',
      directTaxBasis: null,
      legalName: '',
      taxpayerType: '',
      vatRegistered: false,
      roundingPolicy: 'PER_LINE',
      defaultVatPricePolicy: 'INCLUSIVE',
      changeReason: '',
    };
  }

  private resetForm(): void {
    this.form = this.emptyForm();
    this.applyMode = 'NOW';
    this.futureAt = '';
    this.formDirty = false;
    this.fieldErrors.set({});
    this.attempt = undefined;
    this.formVersion.update((v) => v + 1);
  }

  private prefill(configuration: TaxConfiguration | null): void {
    if (!configuration) {
      this.resetForm();
      return;
    }
    this.form = {
      calculationMethod: configuration.calculationMethod,
      filingPeriod: configuration.filingPeriod ?? '',
      directTaxBasis: configuration.directTaxBasis ?? null,
      legalName: configuration.legalName ?? '',
      taxpayerType: configuration.taxpayerType ?? '',
      vatRegistered: configuration.vatRegistered ?? false,
      roundingPolicy: configuration.roundingPolicy ?? 'PER_LINE',
      defaultVatPricePolicy: configuration.defaultVatPricePolicy ?? 'INCLUSIVE',
      changeReason: '',
    };
    this.applyMode = 'NOW';
    this.futureAt = '';
    this.formDirty = false;
    this.formVersion.update((v) => v + 1);
  }

  load(): void {
    this.error.set(null);
    this.load$.next();
  }

  lazy(event: TableLazyLoadEvent): void {
    this.size = event.rows ?? 10;
    this.page = Math.floor((event.first ?? 0) / this.size);
    this.load$.next();
  }

  /**
   * Mọi sửa form đều reset Idempotency-Key: nội dung mới là một
   * yêu cầu mới, không dùng lại key của lần thử trước.
   */
  onFormEdit(field?: TaxField): void {
    if (field === 'calculationMethod') this.methodPeriodLock.set(null);
    if (field) { const e={...this.fieldErrors()}; delete e[field]; this.fieldErrors.set(e); }
    this.formDirty = true;
    this.attempt = undefined;
    this.formVersion.update((v) => v + 1);
  }

  /** Hộ kinh doanh bị ép phương pháp trực tiếp + cơ sở doanh thu. */
  classification(): void {
    if (this.form.taxpayerType === 'HOUSEHOLD_BUSINESS') {
      this.form.calculationMethod = 'DIRECT_METHOD';
      this.form.directTaxBasis = 'TURNOVER';
    } else if (this.form.calculationMethod === 'CREDIT_METHOD') {
      this.form.directTaxBasis = null;
    }
    const e={...this.fieldErrors()}; delete e.taxpayerType; delete e.calculationMethod; delete e.directTaxBasis; this.fieldErrors.set(e);
    this.onFormEdit('calculationMethod');
  }

  save(): void {
    this.save$.next();
  }

  private performSave(): Observable<unknown> {
    const scope = this.scopeKey();
    if (!scope || scope !== this.loadedScope() || !this.canManage()) {
      return EMPTY;
    }
    const generation = this.scopeGeneration;
    const request = this.buildRequest();
    if (!request) {
      return EMPTY;
    }
    const body = JSON.stringify(request);
    // Giữ key khi bấm lưu lại nguyên trạng sau lỗi mạng/5xx;
    // sửa form/success/4xx đã reset attempt nên key mới được sinh.
    if (!this.attempt || this.attempt.body !== body) {
      this.attempt = { body, key: crypto.randomUUID() };
    }
    const merchantId = this.auth.context.merchantId();
    const key = this.attempt.key;
    this.busy.set(true);
    this.notice.set(null);
    this.error.set(null);
    return this.api.saveConfiguration(request, key).pipe(
      tap((saved) => {
        if (generation !== this.scopeGeneration || scope !== this.scopeKey()) return;
        if (saved.merchantId && saved.merchantId !== merchantId) {
          this.error.set('Không xác nhận được kết quả cho Chuỗi đang chọn. Hãy tải lại.');
          return;
        }
        this.attempt = undefined;
        this.formDirty = false;
        this.methodPeriodLock.set(null);
        const future =
          !!saved?.effectiveFrom && Date.parse(saved.effectiveFrom) > Date.now();
        if (future) {
          this.scheduled.set(saved);
          this.notice.set(
            `Đã lưu cấu hình thuế, sẽ áp dụng từ ${this.formatDateTime(saved.effectiveFrom)}. POS vẫn theo cấu hình hiện tại cho tới thời điểm đó.`,
          );
        } else {
          this.scheduled.set(null);
          this.notice.set(
            saved?.effectiveFrom
              ? `Đã lưu cấu hình thuế, áp dụng từ ${this.formatDateTime(saved.effectiveFrom)}.`
              : 'Đã lưu cấu hình thuế và áp dụng ngay.',
          );
        }
        this.load$.next();
      }),
      catchError((error: unknown) => {
        const status = (error as { status?: unknown } | null)?.status;
        const uncertain =
          status === 0 || typeof status !== 'number' || status >= 500;
        if (generation !== this.scopeGeneration || scope !== this.scopeKey()) return of(null);
        if (!uncertain) {
          // Lỗi 4xx xác định: reset key, lần lưu sau là yêu cầu mới.
          this.attempt = undefined;
        }
        const code = errorCodeOf(error);
        if (code === 'TAX_METHOD_CHANGE_PERIOD_LOCKED') {
          const lock = this.readMethodPeriodLock(error);
          this.methodPeriodLock.set(lock);
          this.fieldErrors.set({});
          this.error.set(lock
            ? 'Kỳ của phương pháp hiện hành đã có đơn bán hoàn tất. Không đổi phương pháp trong kỳ này.'
            : 'Kỳ hiện hành đã có đơn bán hoàn tất, nhưng chưa xác nhận được mốc kỳ kế tiếp. Kiểm tra lại cấu hình trước khi hẹn áp dụng.');
          return of(null);
        }
        const needsName = code === 'TAX_CONFIGURATION_IDENTITY_REQUIRED';
        if (needsName && !this.advanced()) this.openDetails();
        this.mapBackendFieldError(error);
        this.error.set(this.saveErrorMessage(error, uncertain));
        return of(null);
      }),
      finalize(() => this.busy.set(false)),
    );
  }

  /** Chuẩn hóa body tại thời điểm bấm Lưu; null nếu chưa hợp lệ. */
  private buildRequest(): TaxConfigurationRequest | null {
    const form = this.form;
    const errors: Partial<Record<TaxField,string>> = {};
    if (!form.calculationMethod) errors.calculationMethod='Chọn phương pháp tính thuế.';
    if (!form.filingPeriod) errors.filingPeriod='Chọn kỳ kê khai.';
    if (!this.advanced()) {
      if (Object.keys(errors).length) {
        this.fieldErrors.set(errors);
        this.error.set('Chọn phương pháp tính thuế và kỳ kê khai trước khi lưu.');
        this.focusFirstFieldError(errors);
        return null;
      }
      if (this.quickNeedsDetails()) return null;
      if (!form.calculationMethod || !form.filingPeriod) return null;
      const config = this.currentConfiguration();
      if (config?.calculationMethod === form.calculationMethod && config.filingPeriod === form.filingPeriod) {
        this.notice.set('Hai lựa chọn này đang được áp dụng; không có thay đổi cần lưu.');
        return null;
      }
      return {
        calculationMethod: form.calculationMethod,
        filingPeriod: form.filingPeriod,
        effectiveFrom: null,
        ...(form.calculationMethod === 'CREDIT_METHOD' ? { vatRegistered: true } : {}),
      };
    }
    if (!form.taxpayerType) errors.taxpayerType = 'Chọn loại người nộp thuế đã đăng ký.';
    if (form.calculationMethod === 'DIRECT_METHOD' && !form.directTaxBasis) errors.directTaxBasis=knownErrorMessage('TAX_DIRECT_BASIS_REQUIRED')?.detail ?? 'Chọn phương pháp trực tiếp thì phải chọn cơ sở tính thuế.';
    if (form.calculationMethod === 'DIRECT_METHOD' && form.directTaxBasis === 'VALUE_ADDED') {
      errors.directTaxBasis = 'Chưa hỗ trợ bán POS theo phương pháp trực tiếp trên giá trị gia tăng. Không tự đổi cơ sở tính thuế đã đăng ký.';
    }
    if (form.calculationMethod === 'CREDIT_METHOD' && !form.vatRegistered) errors.vatRegistered='Phương pháp khấu trừ chỉ lưu được khi đã đăng ký thuế GTGT theo phương pháp khấu trừ. Bỏ chọn sẽ bị hệ thống chặn lưu cấu hình.';
    if (Object.keys(errors).length) { this.fieldErrors.set(errors); this.error.set('Kiểm tra các trường bắt buộc được đánh dấu.'); this.focusFirstFieldError(errors); return null; }
    // Thu hẹp kiểu cho TypeScript: hai trường bắt buộc đã qua kiểm tra ở trên,
    // không bao giờ gửi giá trị rỗng xuống Backend.
    const calculationMethod = form.calculationMethod;
    const filingPeriod = form.filingPeriod;
    if (!calculationMethod || !filingPeriod || !form.taxpayerType) return null;
    let effectiveFrom: string | null = null;
    if (this.applyMode === 'FUTURE') {
      const at = Date.parse(this.futureAt);
      if (!Number.isFinite(at) || at <= Date.now()) {
        const message=knownErrorMessage('TAX_EFFECTIVE_FROM_IN_PAST')?.detail ?? 'Thời điểm áp dụng phải ở tương lai, hoặc chọn áp dụng ngay.';
        const errors={futureAt:message}; this.fieldErrors.set(errors); this.error.set(message); this.focusFirstFieldError(errors);
        return null;
      }
      effectiveFrom = new Date(at).toISOString();
    }
    const request: TaxConfigurationRequest = {
      calculationMethod,
      filingPeriod,
      taxpayerType: form.taxpayerType,
      roundingPolicy: form.roundingPolicy,
      defaultVatPricePolicy: form.defaultVatPricePolicy,
      effectiveFrom,
    };
    if (form.calculationMethod === 'DIRECT_METHOD' && form.directTaxBasis) {
      request.directTaxBasis = form.directTaxBasis;
    } else {
      request.vatRegistered = form.vatRegistered;
    }
    const legalName = form.legalName.trim();
    const changeReason = form.changeReason.trim();
    if (legalName) request.legalName = legalName;
    if (changeReason) request.changeReason = changeReason;
    return request;
  }


  private focusFirstFieldError(errors: Partial<Record<TaxField,string>>): void {
    const first = Object.keys(errors)[0];
    const scope = this.scopeKey();
    if (first) setTimeout(() => {
      if (scope === this.scopeKey()) document.querySelector<HTMLElement>(`[data-tax-field="${first}"]`)?.focus();
    });
  }
  private mapBackendFieldError(error: unknown): void {
    const code=errorCodeOf(error); const errors: Partial<Record<TaxField,string>>={};
    if (code==='TAX_CONFIGURATION_IDENTITY_REQUIRED') {
      const message=knownErrorMessage(code)?.detail ?? 'Bổ sung tên pháp lý.';
      if (!this.form.legalName.trim()) errors.legalName=message;
    } else if (code==='TAX_EFFECTIVE_FROM_IN_PAST' || code==='TAX_FUTURE_SCHEDULE_CONFLICT') {
      errors.futureAt=knownErrorMessage(code)?.detail ?? 'Kiểm tra lại thời điểm hẹn áp dụng.';
    } else if (code==='TAX_DIRECT_BASIS_REQUIRED') {
      errors.directTaxBasis=knownErrorMessage(code)?.detail ?? 'Chọn cơ sở tính thuế trực tiếp.';
    }
    // Luôn ghi đè để lỗi trường cũ (vd tên pháp lý đã bổ sung) không còn treo.
    this.fieldErrors.set(errors); this.focusFirstFieldError(errors);
  }

  private loadErrorMessage(error: unknown): string {
    const status = (error as { status?: unknown } | null)?.status;
    if (status === 401) {
      return 'Phiên đăng nhập đã hết hạn. Đăng nhập lại rồi thử lại.';
    }
    if (status === 403) {
      return 'Tài khoản chưa có quyền xem cấu hình thuế của Chuỗi Kinh Doanh này.';
    }
    return (
      knownErrorMessage(errorCodeOf(error))?.detail ??
      'Không đọc được cấu hình thuế. Kiểm tra kết nối rồi thử lại.'
    );
  }

  private saveErrorMessage(error: unknown, uncertain: boolean): string {
    const known = knownErrorMessage(errorCodeOf(error));
    if (known) {
      return known.detail;
    }
    const status = (error as { status?: unknown } | null)?.status;
    if (status === 401) {
      return 'Phiên đăng nhập đã hết hạn. Đăng nhập lại rồi lưu lại.';
    }
    if (status === 403) {
      return 'Tài khoản chưa có quyền cấu hình thuế cho Chuỗi Kinh Doanh này.';
    }
    if (uncertain) {
      return 'Chưa chắc chắn cấu hình đã được lưu do lỗi kết nối/máy chủ. Bấm Lưu cấu hình lại để thử lại đúng yêu cầu này, không sửa form.';
    }
    return 'Chưa lưu được cấu hình thuế. Kiểm tra lại thông tin rồi thử lại.';
  }

  directSellingReady(configuration: TaxConfiguration): boolean {
    return configuration.calculationMethod === 'DIRECT_METHOD' &&
      configuration.directTaxBasis === 'TURNOVER' && configuration.posSellingEnabled === true;
  }

  methodLabel(method: TaxCalculationMethod | null | undefined): string {
    return method === 'DIRECT_METHOD'
      ? 'Trực tiếp'
      : method === 'CREDIT_METHOD'
        ? 'Khấu trừ'
        : 'Chưa chọn';
  }

  filingLabel(period: TaxFilingPeriod | null | undefined): string {
    return period === 'MONTHLY'
      ? 'Theo tháng'
      : period === 'QUARTERLY'
        ? 'Theo quý'
        : 'Chưa ghi kỳ kê khai (lịch sử cũ)';
  }

  basisLabel(basis: TaxDirectBasis | null | undefined): string {
    return basis === 'TURNOVER'
      ? 'Doanh thu'
      : basis === 'VALUE_ADDED'
        ? 'Giá trị gia tăng'
        : '—';
  }

  taxpayerTypeLabel(type: TaxpayerType | null | undefined): string {
    return type === 'HOUSEHOLD_BUSINESS'
      ? 'Hộ kinh doanh'
      : type === 'OTHER'
        ? 'Khác'
        : 'Doanh nghiệp';
  }

  pricePolicyLabel(policy: TaxVatPricePolicy | null | undefined): string {
    return policy === 'EXCLUSIVE' ? 'Giá chưa gồm thuế' : 'Giá đã gồm thuế';
  }

  roundingLabel(policy: TaxRoundingPolicy | null | undefined): string {
    return policy === 'PER_TAX_GROUP'
      ? 'Làm tròn theo nhóm thuế'
      : policy === 'WHOLE_DOCUMENT'
        ? 'Làm tròn toàn chứng từ'
        : 'Làm tròn từng dòng';
  }

  /** Trạng thái suy từ khoảng hiệu lực so với hiện tại, không hiện duyệt. */
  historyStatusLabel(row: TaxProfileVersion): string {
    const now = Date.now();
    if (Date.parse(row.effectiveFrom) > now) {
      return 'Sắp áp dụng';
    }
    if (row.effectiveTo && Date.parse(row.effectiveTo) <= now) {
      return 'Đã kết thúc';
    }
    return 'Đang áp dụng';
  }

  formatDateTime(value: string | null | undefined): string {
    if (!value) {
      return '—';
    }
    const at = Date.parse(value);
    return Number.isFinite(at)
      ? new Intl.DateTimeFormat('vi-VN', {
          dateStyle: 'medium',
          timeStyle: 'short',
        }).format(at)
      : value;
  }
}
