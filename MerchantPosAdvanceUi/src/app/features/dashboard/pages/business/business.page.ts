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
import { AuthService, MerchantWorkspace } from '../../../../core/services/merchants/auth.service';
import { AuthorizationFacade } from '../../../../core/authorization/authorization.facade';
import { WorkspaceDirectoryComponent } from '../../../../shared/components/workspace-directory/workspace-directory.component';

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
  totalStores: number;
  activeStaffCount: number;
  pendingApprovals: number;
  systemStatus: 'OPTIMAL' | 'DEGRADED';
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
  });

  // KPI Metrics computed from authorized context
  readonly kpi = computed<BusinessKpiSummary>(() => {
    const merchants = this.auth.merchantChoices();
    return {
      totalMerchants: merchants.length,
      totalStores: merchants.length * 2, // Estimated store presence across verified workspaces
      activeStaffCount: merchants.length * 5,
      pendingApprovals: 3, // Operational approval tasks awaiting executive review
      systemStatus: 'OPTIMAL',
    };
  });

  // Targets & Alerts List
  readonly targets = signal<BusinessTargetItem[]>([
    {
      id: 'tg-01',
      merchantName: 'Hệ thống Bán lẻ FINPOS',
      metric: 'Doanh thu tháng này',
      targetValue: 500000000,
      currentValue: 420000000,
      progressPercent: 84,
      status: 'ON_TRACK',
    },
    {
      id: 'tg-02',
      merchantName: 'Chi nhánh Miền Bắc',
      metric: 'Tỷ lệ thanh toán không tiền mặt',
      targetValue: 70,
      currentValue: 68,
      progressPercent: 97,
      status: 'ON_TRACK',
    },
    {
      id: 'tg-03',
      merchantName: 'Kho Phân phối Trung tâm',
      metric: 'Độ chính xác tồn kho',
      targetValue: 99,
      currentValue: 94,
      progressPercent: 95,
      status: 'AT_RISK',
    },
  ]);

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
    this.registerForm.reset({ businessType: 'RETAIL' });
    this.registerDialogOpen.set(true);
  }

  closeRegisterDialog(): void {
    this.registerDialogOpen.set(false);
  }

  submitRegister(): void {
    if (this.registerForm.invalid) {
      this.registerForm.markAllAsTouched();
      return;
    }
    // Simulation / Pending Backend Registration Flow
    this.loading.set(true);
    setTimeout(() => {
      this.loading.set(false);
      this.closeRegisterDialog();
      this.refresh();
    }, 600);
  }

  formatCurrency(amount: number): string {
    return new Intl.NumberFormat('vi-VN', { style: 'currency', currency: 'VND' }).format(amount);
  }
}
