import { Component, OnInit, inject, signal, computed } from '@angular/core';
import { CommonModule } from '@angular/common';
import { ReactiveFormsModule, FormBuilder, FormGroup, Validators } from '@angular/forms';
import { PasswordModule } from 'primeng/password';
import { SkeletonModule } from 'primeng/skeleton';
import { finalize } from 'rxjs/operators';
import { MessageService } from 'primeng/api';
import {
  PayOsConfigService,
  StorePaymentSettings,
  PayosStatus,
} from '../../../../../../core/services/finance/payos-config.service';
import { StoreContextService } from '../../../../../../core/services/merchants/store-context.service';

@Component({
  selector: 'app-payos-config',
  standalone: true,
  imports: [CommonModule, ReactiveFormsModule, PasswordModule, SkeletonModule],
  templateUrl: './payos-config.page.html',
})
export class PayOsConfigPage implements OnInit {
  private readonly configService = inject(PayOsConfigService);
  private readonly messageService = inject(MessageService);
  readonly storeContext = inject(StoreContextService);
  private readonly fb = inject(FormBuilder);

  readonly isLoading = signal(false);
  readonly isSaving = signal(false);
  readonly accessDenied = signal(false);
  readonly serverError = signal<string | null>(null);
  readonly paymentSettings = signal<StorePaymentSettings | null>(null);

  readonly currentStoreId = computed(() => this.storeContext.currentStoreId());
  readonly currentStoreName = computed(() => this.storeContext.currentStoreName());

  readonly webhookUrl = computed(() => {
    return this.paymentSettings()?.webhookUrl || '';
  });

  configForm!: FormGroup;

  ngOnInit() {
    this.configForm = this.fb.group({
      clientId: ['', [Validators.required, Validators.pattern(/\S+/)]],
      apiKey: ['', [Validators.required, Validators.pattern(/\S+/)]],
      checksumKey: ['', [Validators.required, Validators.pattern(/\S+/)]],
    });

    if (this.currentStoreId()) {
      this.fetchConfig();
    }
  }

  fetchConfig() {
    const storeId = this.currentStoreId();
    if (!storeId) {
      this.serverError.set('Vui lòng chọn cửa hàng làm việc từ thanh điều hướng để xem cấu hình.');
      return;
    }

    this.isLoading.set(true);
    this.accessDenied.set(false);
    this.serverError.set(null);

    this.configService
      .getConfig(storeId)
      .pipe(finalize(() => this.isLoading.set(false)))
      .subscribe({
        next: (settings) => {
          this.paymentSettings.set(settings);
          this.serverError.set(null);
        },
        error: (err) => {
          if (err?.status === 403) {
            this.accessDenied.set(true);
            this.serverError.set('Bạn không có quyền truy cập cấu hình thanh toán của chi nhánh này (yêu cầu quyền FINANCE_BANK_VIEW).');
          } else if (err?.message === 'NO_STORE_SELECTED') {
            this.serverError.set('Chưa chọn chi nhánh cụ thể.');
          } else {
            this.serverError.set('Không thể xác minh cấu hình PayOS từ máy chủ. Vui lòng thử lại sau.');
          }
        },
      });
  }

  onSave() {
    if (!this.currentStoreId()) {
      this.messageService.add({
        severity: 'warn',
        summary: 'Chưa chọn cửa hàng',
        detail: 'Vui lòng chọn cửa hàng từ thanh điều hướng trước khi lưu cấu hình.',
      });
      return;
    }

    if (this.configForm.invalid) {
      this.configForm.markAllAsTouched();
      return;
    }

    this.isSaving.set(true);
    this.configService
      .saveConfig(this.configForm.value, this.currentStoreId()!)
      .pipe(finalize(() => this.isSaving.set(false)))
      .subscribe({
        next: (res) => {
          this.messageService.add({
            severity: 'success',
            summary: 'Lưu thành công',
            detail: 'Cấu hình PayOS đã được backend xác thực và lưu bảo mật.',
          });
          // Xóa các khóa nhạy cảm khỏi form sau khi lưu thành công để bảo mật
          this.configForm.reset({
            clientId: this.configForm.get('clientId')?.value,
            apiKey: '',
            checksumKey: '',
          });
          // Cập nhật trạng thái hiển thị
          this.paymentSettings.update((curr) => ({
            storeId: this.currentStoreId()!,
            bankCode: curr?.bankCode,
            bankAccountNumberMasked: curr?.bankAccountNumberMasked,
            payosStatus: res.payosStatus,
          }));
        },
        error: (err) => {
          const detail =
            err?.status === 403
              ? 'Bạn không có quyền quản trị PayOS (yêu cầu PAYMENT_CONFIGURATION).'
              : err?.error?.message || err?.error || 'Không thể lưu cấu hình PayOS. Kiểm tra lại thông tin Client ID, API Key và Checksum Key.';
          this.messageService.add({
            severity: 'error',
            summary: 'Lỗi cấu hình',
            detail: typeof detail === 'string' ? detail : 'Lỗi hệ thống khi lưu PayOS',
          });
        },
      });
  }

  async copyWebhook() {
    const url = this.webhookUrl();
    if (!url) return;

    try {
      await navigator.clipboard.writeText(url);
      this.messageService.add({
        severity: 'success',
        summary: 'Đã sao chép',
        detail: 'Đã copy Webhook URL vào clipboard.',
      });
    } catch {
      this.messageService.add({
        severity: 'error',
        summary: 'Lỗi sao chép',
        detail: 'Trình duyệt chặn clipboard. Vui lòng copy thủ công.',
      });
    }
  }
}
