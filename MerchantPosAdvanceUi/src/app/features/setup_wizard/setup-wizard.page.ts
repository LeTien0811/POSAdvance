import { Component, inject, signal, computed, OnInit, effect } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { NgIcon } from '@ng-icons/core';
import { WelcomeComponent } from './components/welcome/welcome.component';
import { StoreCreateComponent } from './components/store_create/create-store.component';
import { PaymentMethodComponent } from './components/payment_method/payment-method.component';
import { CookiesService } from '../../core/services/systems/cookies.service';
import { FinalWizardComponent } from './components/final_wizard/final-wizard.component';
import { SetupMerchantProfileWizardComponent } from './components/setup_merchant_profile_wizard/setup-merchant-profile-wizard.component';
import { SetupWizardStateService } from '../../core/services/merchants/setup-wizard-state.service';
import { AuthService } from '../../core/services/merchants/auth.service';
import { AuthState } from '../../shared/interfaces/auth.interface';
import { Router } from '@angular/router';

@Component({
  selector: 'app-shell-auth',
  templateUrl: 'setup-wizard.page.html',
  imports: [
    FormsModule,
    NgIcon,
    WelcomeComponent,
    SetupMerchantProfileWizardComponent,
    StoreCreateComponent,
    PaymentMethodComponent,
    FinalWizardComponent,
  ],
  standalone: true,
})
export class SetupWizardPage implements OnInit {
  public cookieService = inject(CookiesService);
  public wizardState = inject(SetupWizardStateService);
  private authService = inject(AuthService);
  private router = inject(Router);

  public activeIndex = signal<number>(0);
  private _isActive = signal<boolean>(false);

  constructor() {
    effect(() => {
      const step = this.wizardState.currentStep();
      if (step !== this.activeIndex()) {
        this.activeIndex.set(step);
      }
    });
  }

  ngOnInit(): void {
    if (this.authService.AuthState === AuthState.AUTHENTICATED) {
      this.router.navigate(['/dashboard']);
    }
  }

  public readonly isActive = this._isActive.asReadonly();

  protected steps = [
    { id: 0, title: 'Xin chào', subtitle: 'Khởi đầu không gian bán hàng & tài chính', icon: 'matAutoAwesomeOutline' },
    { id: 1, title: 'Hồ sơ doanh nghiệp', subtitle: 'Thông tin pháp lý & ngành nghề kinh doanh', icon: 'matPerson2' },
    { id: 2, title: 'Thiết lập cửa hàng', subtitle: 'Chi nhánh & địa điểm bán hàng đầu tiên', icon: 'matBusinessOutline' },
    { id: 3, title: 'Cấu hình thanh toán', subtitle: 'Tích hợp tài khoản ngân hàng & VietQR', icon: 'matPaymentsOutline' },
    { id: 4, title: 'Hoàn tất khởi tạo', subtitle: 'Kích hoạt hệ thống & bắt đầu vận hành', icon: 'heroCheckBadgeMini' },
  ];

  public readonly progressPercent = computed(() => {
    return Math.round(((this.activeIndex() + 1) / this.steps.length) * 100);
  });

  setActiveView = (active: boolean = true) => {
    this._isActive.set(active);
  };

  activateCallback = (step: number) => {
    this.wizardState.currentStep.set(step);
    this._isActive.set(false);
  };

  next(isButton: boolean) {
    if (!isButton) {
      if (this.activeIndex() === 2 || this.activeIndex() === 3) {
        this.wizardState.currentStep.set(this.activeIndex() + 1);
        this._isActive.set(false);
      }
      return;
    }
    if (this.activeIndex() === 0 || this._isActive()) {
      if (this.activeIndex() < this.steps.length - 1) {
        this.wizardState.currentStep.set(this.activeIndex() + 1);
      }
      this._isActive.set(false);
    }
  }

  prev() {
    this.wizardState.currentStep.set(this.activeIndex() - 1);
  }
}
