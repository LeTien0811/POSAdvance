import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  OnInit,
  computed,
  inject,
  signal,
} from '@angular/core';
import { CommonModule } from '@angular/common';
import {
  FormsModule,
  ReactiveFormsModule,
  FormBuilder,
  FormGroup,
  Validators,
} from '@angular/forms';
import { RouterModule, Router } from '@angular/router';
import { TableModule } from 'primeng/table';
import { ButtonModule } from 'primeng/button';
import { TagModule } from 'primeng/tag';
import { SkeletonModule } from 'primeng/skeleton';
import { DialogModule } from 'primeng/dialog';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { finalize } from 'rxjs';
import { HttpHeaders } from '@angular/common/http';
import { AuthService, MerchantWorkspace } from '../../../../core/services/merchants/auth.service';
import { AuthorizationFacade } from '../../../../core/authorization/authorization.facade';
import { WorkspaceDirectoryComponent } from '../../../../shared/components/workspace-directory/workspace-directory.component';
import { ApiService } from '../../../../core/services/systems/api.service';

export type BusinessTab =
  | 'overview'
  | 'merchants'
  | 'stores'
  | 'accounting'
  | 'governance'
  | 'targets';

export interface BusinessStoreItem {
  merchantId: string;
  merchantName: string;
  storeId: string;
  storeName: string;
  storeAddress?: string;
  status: 'ACTIVE' | 'INACTIVE';
}

export interface BusinessKpiSummary {
  totalMerchants: number;
  totalStores: number | null;
  activeStaffCount: number | null;
  pendingApprovals: number | null;
  systemStatus: string | null;
}

export interface BusinessTargetItem {
  id: string;
  merchantName: string;
  metric: string;
  targetValue: number;
  currentValue: number;
  progressPercent: number;
  status: 'ON_TRACK' | 'AT_RISK' | 'BEHIND';
}

@Component({
  selector: 'app-business-page',
  standalone: true,
  imports: [
    CommonModule,
    FormsModule,
    ReactiveFormsModule,
    RouterModule,
    TableModule,
    ButtonModule,
    TagModule,
    SkeletonModule,
    DialogModule,
    WorkspaceDirectoryComponent,
  ],
  templateUrl: './business.page.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class BusinessPage implements OnInit {
  readonly auth = inject(AuthService);
  readonly authorization = inject(AuthorizationFacade);
  private readonly router = inject(Router);
  private readonly fb = inject(FormBuilder);
  private readonly destroyRef = inject(DestroyRef);
  private readonly api = inject(ApiService);
  readonly registering = signal(false);
  private registerIdempotencyKey: string | null = null;

  readonly activeTab = signal<BusinessTab>('overview');
  readonly loading = signal(false);
  readonly error = signal('');
  readonly filterQuery = signal('');

  // Dialog State for Merchant Registration
  readonly registerDialogOpen = signal(false);
  readonly registerForm: FormGroup = this.fb.group({
    businessName: ['', [Validators.required, Validators.minLength(3)]],
    taxCode: ['', [Validators.required, Validators.pattern(/^[0-9]{10}(-[0-9]{3})?$/)]],
    contactEmail: ['', [Validators.required, Validators.email]],
    contactPhone: ['', [Validators.required, Validators.pattern(/^[0-9]{10,11}$/)]],
    businessType: ['RETAIL', Validators.required],
    address: ['', Validators.required],
    representativeName: ['', Validators.required],
  });

  // KPI Metrics computed from authorized context
  readonly kpi = computed<BusinessKpiSummary>(() => ({
    // DEC-QA-11/12: chỉ số liệu thật từ workspace directory; không ước lượng giả.
    totalMerchants: this.auth.merchantChoices().length,
    totalStores: null, activeStaffCount: null, pendingApprovals: null, systemStatus: null,
  }));

  // Targets & Alerts List
  readonly targets = signal<BusinessTargetItem[]>([]); // Không hiển thị mục tiêu giả; chờ API thật.

  ngOnInit(): void {
    if (this.auth.merchantChoices().length === 0) {
      this.refresh();
    }
  }

  setTab(tab: BusinessTab): void {
    this.activeTab.set(tab);
  }

  refresh(): void {
    if (this.loading()) return;
    this.loading.set(true);
    this.error.set('');
    this.auth
      .verifySession()
      .pipe(
        finalize(() => this.loading.set(false)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: (valid) => {
          if (!valid) {
            this.error.set('Phiên làm việc không còn hợp lệ. Vui lòng đăng nhập lại.');
          }
        },
        error: () => {
          this.error.set('Không thể xác minh danh sách doanh nghiệp. Vui lòng thử lại.');
        },
      });
  }

  switchToMerchant(merchantId: string): void {
    this.loading.set(true);
    this.authorization
      .activateWorkspace(merchantId)
      .pipe(
        finalize(() => this.loading.set(false)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe((res) => {
        if (res) {
          this.router.navigate(['/dashboard/workspace']);
        } else {
          this.error.set('Không thể kích hoạt không gian làm việc của Merchant đã chọn.');
        }
      });
  }

  openRegisterDialog(): void {
    this.registerForm.reset({ businessType: 'RETAIL' }); this.registerIdempotencyKey = crypto.randomUUID();
    this.registerDialogOpen.set(true);
  }

  closeRegisterDialog(): void {
    this.registerDialogOpen.set(false);
  }

  submitRegister(): void {
    if (this.registerForm.invalid || this.registering()) { this.registerForm.markAllAsTouched(); return; }
    const groupId = this.auth.groupInfo()?.id ?? this.auth.groupWorkspace()?.id;
    if (!groupId) { this.error.set('Chưa xác định được nhóm doanh nghiệp hiện tại.'); return; }
    const v = this.registerForm.getRawValue();
    this.registering.set(true); this.error.set('');
    // DEC-QA-11/12: tạo Merchant con thật, không Store ban đầu, không Merchant Owner membership thừa.
    this.api.post(`/api/v1/groups/${encodeURIComponent(groupId)}/merchants`, {
      displayName: v.businessName, legalName: v.businessName, legalAddress: v.address,
      representativeName: v.representativeName, taxCode: v.taxCode, phone: v.contactPhone,
      email: v.contactEmail, timeZoneId: 'Asia/Ho_Chi_Minh',
    }, new HttpHeaders().set('Idempotency-Key', this.registerIdempotencyKey ??= crypto.randomUUID())).pipe(finalize(() => this.registering.set(false)), takeUntilDestroyed(this.destroyRef))
      .subscribe({ next: () => { this.registerIdempotencyKey = null; this.closeRegisterDialog(); this.refresh(); this.authorization.refresh().subscribe(); },
        error: (e) => this.error.set(e?.message ?? 'Không thể tạo doanh nghiệp. Vui lòng kiểm tra lại thông tin.') });
  }

  formatCurrency(amount: number): string {
    return new Intl.NumberFormat('vi-VN', { style: 'currency', currency: 'VND' }).format(amount);
  }
}
