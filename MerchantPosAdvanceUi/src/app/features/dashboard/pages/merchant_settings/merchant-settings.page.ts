import { Component, OnInit, inject, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { ReactiveFormsModule, FormBuilder, FormGroup, Validators } from '@angular/forms';
import { SkeletonModule } from 'primeng/skeleton';
import { MerchantSettingsService } from '../../../../core/services/merchants/merchant-settings.service';
import { finalize } from 'rxjs/operators';
import { MessageService } from 'primeng/api';
import { TabsModule } from 'primeng/tabs';

@Component({
  selector: 'app-merchant-settings',
  standalone: true,
  imports: [CommonModule, ReactiveFormsModule, TabsModule, SkeletonModule],
  templateUrl: './merchant-settings.page.html',
})
export class MerchantSettingsPage implements OnInit {
  private settingsService = inject(MerchantSettingsService);
  private messageService = inject(MessageService);
  private fb = inject(FormBuilder);

  isLoading = signal(true);
  isSaving = signal(false);
  isVerifyingTax = signal(false);

  settingsForm!: FormGroup;

  ngOnInit() {
    this.settingsForm = this.fb.group({
      legalName: ['', Validators.required],
      taxCode: ['', [Validators.required, Validators.pattern(/^[0-9\-]+$/)]],
      autoLockThreshold: [24, [Validators.required, Validators.min(1), Validators.max(720)]],
      transactionLimit: [50000000, [Validators.required, Validators.min(100000)]],
    });

    this.fetchSettings();
  }

  fetchSettings() {
    this.isLoading.set(true);
    this.settingsService
      .getSettings()
      .pipe(finalize(() => this.isLoading.set(false)))
      .subscribe({
        next: (data) => {
          this.settingsForm.patchValue(data);
        },
        error: () =>
          this.messageService.add({
            severity: 'error',
            summary: 'Lỗi',
            detail: 'Không thể tải cấu hình doanh nghiệp',
          }),
      });
  }

  verifyTaxCode() {
    const taxCodeControl = this.settingsForm.get('taxCode');
    if (taxCodeControl?.invalid || !taxCodeControl?.value) {
      taxCodeControl?.markAsTouched();
      this.messageService.add({
        severity: 'warn',
        summary: 'Cảnh báo',
        detail: 'Vui lòng nhập Mã số thuế hợp lệ',
      });
      return;
    }

    this.isVerifyingTax.set(true);
    this.settingsService
      .verifyTaxCode(taxCodeControl.value)
      .pipe(finalize(() => this.isVerifyingTax.set(false)))
      .subscribe({
        next: (res) => {
          this.settingsForm.patchValue({ legalName: res.name });
          this.messageService.add({
            severity: 'success',
            summary: 'Thành công',
            detail: 'Đã xác thực và cập nhật tên doanh nghiệp',
          });
        },
        error: () => {
          this.messageService.add({
            severity: 'error',
            summary: 'Lỗi',
            detail: 'Mã số thuế không tồn tại hoặc lỗi mạng',
          });
        },
      });
  }

  onSave() {
    if (this.settingsForm.invalid) {
      this.settingsForm.markAllAsTouched();
      this.messageService.add({
        severity: 'error',
        summary: 'Lỗi Form',
        detail: 'Vui lòng điền đúng và đủ thông tin bắt buộc',
      });
      return;
    }

    this.isSaving.set(true);
    this.settingsService
      .saveSettings(this.settingsForm.value)
      .pipe(finalize(() => this.isSaving.set(false)))
      .subscribe({
        next: () =>
          this.messageService.add({
            severity: 'success',
            summary: 'Thành công',
            detail: 'Đã lưu Cài đặt doanh nghiệp',
          }),
        error: () =>
          this.messageService.add({
            severity: 'error',
            summary: 'Lỗi',
            detail: 'Không thể lưu cài đặt',
          }),
      });
  }
}
