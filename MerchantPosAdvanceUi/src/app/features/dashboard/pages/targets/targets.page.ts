import {
  ChangeDetectionStrategy,
  Component,
  OnInit,
  computed,
  inject,
  signal,
} from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule, ReactiveFormsModule, FormBuilder, FormGroup, Validators } from '@angular/forms';
import { TableModule } from 'primeng/table';
import { ButtonModule } from 'primeng/button';
import { TagModule } from 'primeng/tag';
import { DialogModule } from 'primeng/dialog';
import { AuthorizationFacade } from '../../../../core/authorization/authorization.facade';
import { StoreContextService } from '../../../../core/services/merchants/store-context.service';

export interface TargetItem {
  id: string;
  name: string;
  scopeType: 'MERCHANT' | 'STORE';
  scopeName: string;
  metricType: 'REVENUE' | 'ORDERS' | 'CASHLESS_RATIO' | 'INVENTORY_ACCURACY';
  metricLabel: string;
  targetValue: number;
  currentValue: number;
  unit: string;
  period: string;
  progressPercent: number;
  status: 'ON_TRACK' | 'AT_RISK' | 'BEHIND';
}

@Component({
  selector: 'app-targets-page',
  standalone: true,
  imports: [
    CommonModule,
    FormsModule,
    ReactiveFormsModule,
    TableModule,
    ButtonModule,
    TagModule,
    DialogModule,
  ],
  templateUrl: './targets.page.html',
  styleUrls: ['./targets.page.scss'],
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class TargetsPage implements OnInit {
  readonly authorization = inject(AuthorizationFacade);
  readonly storeContext = inject(StoreContextService);
  private readonly fb = inject(FormBuilder);

  readonly loading = signal(false);
  readonly createDialogOpen = signal(false);

  readonly createForm: FormGroup = this.fb.group({
    name: ['', [Validators.required, Validators.minLength(3)]],
    scopeType: ['STORE', Validators.required],
    scopeName: ['Cửa hàng Cầu Giấy', Validators.required],
    metricType: ['REVENUE', Validators.required],
    targetValue: [100000000, [Validators.required, Validators.min(1)]],
    period: ['Tháng 11/2026', Validators.required],
  });

  readonly targets = signal<TargetItem[]>([
    {
      id: 'TG-101',
      name: 'Chỉ tiêu Doanh thu Cửa hàng Cầu Giấy',
      scopeType: 'STORE',
      scopeName: 'Cửa hàng Cầu Giấy',
      metricType: 'REVENUE',
      metricLabel: 'Doanh số bán hàng',
      targetValue: 250000000,
      currentValue: 215000000,
      unit: 'VND',
      period: 'Tháng 11/2026',
      progressPercent: 86,
      status: 'ON_TRACK',
    },
    {
      id: 'TG-102',
      name: 'Tỷ lệ thanh toán không tiền mặt (VietQR / Thẻ)',
      scopeType: 'STORE',
      scopeName: 'Cửa hàng Đống Đa',
      metricType: 'CASHLESS_RATIO',
      metricLabel: 'Tỷ lệ đơn thanh toán PayOS/VietQR',
      targetValue: 75,
      currentValue: 69,
      unit: '%',
      period: 'Tháng 11/2026',
      progressPercent: 92,
      status: 'ON_TRACK',
    },
    {
      id: 'TG-103',
      name: 'Độ chính xác kiểm kê kho cuối ngày',
      scopeType: 'STORE',
      scopeName: 'Kho Trung tâm',
      metricType: 'INVENTORY_ACCURACY',
      metricLabel: 'Khớp số dư sổ cái và thực tế',
      targetValue: 98,
      currentValue: 91,
      unit: '%',
      period: 'Tháng 11/2026',
      progressPercent: 92,
      status: 'AT_RISK',
    },
    {
      id: 'TG-104',
      name: 'Tổng doanh thu toàn hệ thống Merchant',
      scopeType: 'MERCHANT',
      scopeName: 'Toàn bộ Merchant',
      metricType: 'REVENUE',
      metricLabel: 'Doanh thu gộp chuỗi bán lẻ',
      targetValue: 800000000,
      currentValue: 680000000,
      unit: 'VND',
      period: 'Tháng 11/2026',
      progressPercent: 85,
      status: 'ON_TRACK',
    },
  ]);

  readonly onTrackCount = computed(() => this.targets().filter((t) => t.status === 'ON_TRACK').length);
  readonly atRiskCount = computed(() => this.targets().filter((t) => t.status === 'AT_RISK').length);

  ngOnInit(): void {}

  openCreateDialog(): void {
    this.createForm.reset({
      scopeType: 'STORE',
      scopeName: this.storeContext.currentStoreName() || 'Cửa hàng hiện tại',
      metricType: 'REVENUE',
      targetValue: 100000000,
      period: 'Tháng 11/2026',
    });
    this.createDialogOpen.set(true);
  }

  closeCreateDialog(): void {
    this.createDialogOpen.set(false);
  }

  submitCreate(): void {
    if (this.createForm.invalid) {
      this.createForm.markAllAsTouched();
      return;
    }
    const val = this.createForm.value;
    const newItem: TargetItem = {
      id: `TG-${Date.now().toString().slice(-3)}`,
      name: val.name,
      scopeType: val.scopeType,
      scopeName: val.scopeName,
      metricType: val.metricType,
      metricLabel: val.metricType === 'REVENUE' ? 'Doanh số bán hàng' : 'Tỷ lệ vận hành',
      targetValue: Number(val.targetValue),
      currentValue: 0,
      unit: val.metricType === 'REVENUE' ? 'VND' : '%',
      period: val.period,
      progressPercent: 0,
      status: 'ON_TRACK',
    };

    this.targets.update((list) => [newItem, ...list]);
    this.closeCreateDialog();
  }

  formatValue(value: number, unit: string): string {
    if (unit === 'VND') {
      return new Intl.NumberFormat('vi-VN', { style: 'currency', currency: 'VND' }).format(value);
    }
    return `${value}%`;
  }
}
