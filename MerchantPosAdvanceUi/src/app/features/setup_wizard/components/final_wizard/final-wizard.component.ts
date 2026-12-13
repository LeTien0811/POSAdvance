import { Component, inject, input, OnInit, signal } from '@angular/core';
import { NgIcon } from '@ng-icons/core';
import { MerchantWizard } from '../../../../shared/interfaces/merchant_wizard.interface';
import { StoreWizard } from '../../../../shared/interfaces/store_wizard.interface';
import { CookiesService } from '../../../../core/services/systems/cookies.service';
import { StoreCreateComponent } from '../store_create/create-store.component';
import { MerchantSetupWizardService } from '../../../../core/services/merchants/merchant-setup-wizard.service';
import { SetupWizardRequest } from '../../../../shared/interfaces/setup_wizard_request.interface';
import { SetupMerchantProfileWizardComponent } from '../setup_merchant_profile_wizard/setup-merchant-profile-wizard.component';
import { MessageService } from 'primeng/api';
import { SetupWizardStateService } from '../../../../core/services/merchants/setup-wizard-state.service';
import { Router } from '@angular/router';
import { AuthService } from '../../../../core/services/merchants/auth.service';

@Component({
  selector: 'app-final-wizard-component',
  templateUrl: 'final-wizard.component.html',
  imports: [NgIcon],
  standalone: true,
})
export class FinalWizardComponent implements OnInit {
  private messageService = inject(MessageService);

  activateCallback = input.required<Function>();
  setActiveView = input.required<Function>();
  private cookieService = inject(CookiesService);
  private merchantSetupWizardService = inject(MerchantSetupWizardService);
  private router = inject(Router);
  private wizardState = inject(SetupWizardStateService);
  private authService = inject(AuthService);

  private MerChantWizard = signal<MerchantWizard | null>(null);
  private StoreWizard = signal<StoreWizard | null>(null);

  private request = signal<SetupWizardRequest | null>(null);
  readonly isSubmitting = signal(false);
  readonly submissionError = signal<string | null>(null);

  ngOnInit(): void {
    const merchantString = this.cookieService.getCookie(
      SetupMerchantProfileWizardComponent.merchant_profile_cookie,
    );

    const merchantStoreString = this.cookieService.getCookie(
      StoreCreateComponent.merchant_store_cookie,
    );

    this.finish(merchantString, merchantStoreString);
  }

  finish(merchantString: string, merchantStoreString: string): void {
    if (this.isSubmitting()) {
      return;
    }
    this.submissionError.set(null);

    try {
      if (merchantString && merchantStoreString) {
        // lấy dữ liệu từ cookie
        this.MerChantWizard.set(JSON.parse(merchantString));
        this.StoreWizard.set(JSON.parse(merchantStoreString));
      } else {
        this.MerChantWizard.set(null);
        this.StoreWizard.set(null);
        this.submissionError.set('Thiếu thông tin thiết lập. Vui lòng quay lại và kiểm tra các bước trước.');
        return;
      }

      this.request.set({
        merchantProfile: this.MerChantWizard()!,
        store: this.StoreWizard()!,
        businessActivities: Array.from(this.wizardState.merchantActivityIds()).map(id => ({
          activitiesId: id,
          isPrimary: id === this.wizardState.merchantPrimaryActivityId()
        })),
        storeBusinessActivities: Array.from(this.wizardState.storeActivityIds()).map(id => ({
          activitiesId: id,
          isPrimary: id === this.wizardState.storePrimaryActivityId()
        })),
        bankAccountProfileRequest: null,
      });

      this.isSubmitting.set(true);

      const request = this.request();
      if (!request) {
        this.isSubmitting.set(false);
        return;
      }
      this.merchantSetupWizardService.fetch(request).subscribe({
        next: (response) => {
          console.log(response);
          this.messageService.add({
            severity: 'success',
            summary: 'Thành công',
            detail: 'Thiết lập tài khoản thành công!',
          });

          // Xóa cookies sau khi tạo thành công để tránh lưu dữ liệu cũ
          this.cookieService.deleteCookie(
            SetupMerchantProfileWizardComponent.merchant_profile_cookie,
          );
          this.cookieService.deleteCookie(
            StoreCreateComponent.merchant_store_cookie,
          );
        },
        error: (error) => {
          this.isSubmitting.set(false);
          console.error(error);
          const errRes = error.error;
          this.submissionError.set(errRes?.message || error?.message || 'Không thể lưu thông tin. Vui lòng thử lại.');
          if (errRes && errRes.status === 'VAL_001' && errRes.details) {
            this.wizardState.setErrors(errRes.details);
            
            const STEP_FIELD_PREFIX: Record<string, number> = { 
              'merchantProfile': 1, 
              'businessActivities': 1, 
              'store': 2, 
              'storeBusinessActivities': 2, 
              'bankAccountProfileRequest': 3 
            };
            
            let minStep = 4;
            Object.keys(errRes.details).forEach(key => {
              for (const prefix in STEP_FIELD_PREFIX) {
                if (key.startsWith(prefix)) {
                  if (STEP_FIELD_PREFIX[prefix] < minStep) minStep = STEP_FIELD_PREFIX[prefix];
                }
              }
            });
            
            this.messageService.add({
              severity: 'error',
              summary: 'Thông tin chưa hợp lệ',
              detail: 'Vui lòng kiểm tra các trường được đánh dấu.',
            });
            
            if (minStep < 4) {
               this.wizardState.currentStep.set(minStep);
            }
          } else {
             this.messageService.add({
               severity: 'error',
               summary: 'Lỗi',
               detail: errRes?.message || 'Không thể lưu thông tin. Vui lòng thử lại.',
             });
          }
        },
        complete: () => {
          console.log('Completed - Cập nhật session và chuyển hướng tới Dashboard');
          this.authService.verifySession().subscribe({
            next: (isAuthenticated) => {
              this.wizardState.currentStep.set(0);
              this.router.navigate(['/dashboard']);
            },
            error: () => {
              this.wizardState.currentStep.set(0);
              this.router.navigate(['/dashboard']);
            },
          });
        },
      });

      return;
    } catch (error) {
      this.isSubmitting.set(false);
      this.submissionError.set('Không thể đọc dữ liệu thiết lập. Vui lòng quay lại kiểm tra thông tin.');
      console.log(error);
      return;
    }
  }

  retry(): void {
    this.finish(
      this.cookieService.getCookie(SetupMerchantProfileWizardComponent.merchant_profile_cookie),
      this.cookieService.getCookie(StoreCreateComponent.merchant_store_cookie),
    );
  }

  editMerchant(): void {
    if (!this.isSubmitting()) this.activateCallback()(1);
  }
}
