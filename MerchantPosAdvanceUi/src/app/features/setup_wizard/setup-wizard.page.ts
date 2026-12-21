import { Component, inject, signal, computed, OnInit } from '@angular/core';
import { NgIcon } from '@ng-icons/core';
import { WelcomeComponent } from './components/welcome/welcome.component';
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
    NgIcon,
    WelcomeComponent,
    SetupMerchantProfileWizardComponent,
    FinalWizardComponent,
  ],
  standalone: true,
})
export class SetupWizardPage implements OnInit {
  public wizardState = inject(SetupWizardStateService);
  private authService = inject(AuthService);
  private router = inject(Router);

  readonly activeIndex = computed(() => this.wizardState.currentStep() === 1 ? 1 : 0);
  private readonly profileValid = signal(false);

  ngOnInit(): void {
    if (this.authService.AuthState === AuthState.AUTHENTICATED) {
      this.router.navigate(['/dashboard']);
      return;
    }
    if (this.authService.sessionStatus() === 'GROUP_WORKSPACE_READY') {
      this.router.navigate(['/workspace-start']);
    }
  }

  protected readonly steps = [
    { id: 0, title: '1. Chọn hoạt động', icon: 'matAutoAwesomeOutline' },
    { id: 1, title: '2. Đặt tên và khởi tạo', icon: 'heroCheckBadgeMini' },
  ];

  readonly progressPercent = computed(() => (this.activeIndex() + 1) * 50);

  readonly canContinue = computed(() => {
    const primary = this.wizardState.merchantPrimaryActivityId();
    return this.wizardState.selectedCapabilities().size > 0
      && !!primary && this.wizardState.merchantActivityIds().has(primary);
  });

  readonly activateCallback = (step: number): void => {
    if (step === 1 && !this.canContinue()) return;
    this.wizardState.currentStep.set(step === 1 ? 1 : 0);
    this.profileValid.set(false);
  };

  readonly setActiveView = (active: boolean): void => this.profileValid.set(active);
  readonly profileIsValid = this.profileValid.asReadonly();
}
