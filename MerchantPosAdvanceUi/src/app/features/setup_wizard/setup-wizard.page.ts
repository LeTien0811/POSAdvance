import { Component, inject, signal, computed, OnInit, effect } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { NgIcon } from '@ng-icons/core';
import { WelcomeComponent } from './components/welcome/welcome.component';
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
      return;
    }
    if (this.authService.sessionStatus() === 'GROUP_WORKSPACE_READY') {
      this.router.navigate(['/workspace-start']);
    }
  }

  public readonly isActive = this._isActive.asReadonly();

  /** Quy trình thiết lập tinh gọn 3 bước: Hệ thống & Nhu cầu -> Đơn vị kinh doanh -> Kiểm tra & Khởi tạo. */
  protected steps = [
    { id: 0, title: '1. Hệ thống kinh doanh', subtitle: 'Tên hệ thống và phân hệ vận hành ban đầu', icon: 'matAutoAwesomeOutline' },
    { id: 1, title: '2. Đơn vị kinh doanh', subtitle: 'Thông tin định danh & ngành nghề kinh doanh', icon: 'matPerson2' },
    { id: 2, title: '3. Kiểm tra & Hoàn tất', subtitle: 'Rà soát thông tin trước khi khởi tạo (tự động tạo cửa hàng đầu tiên)', icon: 'heroCheckBadgeMini' },
  ];

  public readonly progressPercent = computed(() => {
    return Math.round(((this.activeIndex() + 1) / this.steps.length) * 100);
  });

  public readonly canContinue = computed(() => {
    if (this.activeIndex() === 0) {
      return this.wizardState.selectedCapabilities().size > 0
        && this.wizardState.groupTimeZoneId().trim().length > 0;
    }
    return this._isActive();
  });

  setActiveView = (active: boolean = true) => {
    this._isActive.set(active);
  };

  activateCallback = (step: number) => {
    const bounded = Math.max(0, Math.min(step, this.steps.length - 1));
    this.wizardState.currentStep.set(bounded);
    this._isActive.set(false);
  };

  next(isButton: boolean) {
    if (!isButton) {
      if (this.activeIndex() < this.steps.length - 1) {
        this.wizardState.currentStep.set(this.activeIndex() + 1);
        this._isActive.set(false);
      }
      return;
    }
    if (this.canContinue()) {
      if (this.activeIndex() < this.steps.length - 1) {
        this.wizardState.currentStep.set(this.activeIndex() + 1);
      }
      this._isActive.set(false);
    }
  }

  prev() {
    if (this.activeIndex() > 0) {
      this.wizardState.currentStep.set(this.activeIndex() - 1);
      this._isActive.set(false);
    }
  }
}
