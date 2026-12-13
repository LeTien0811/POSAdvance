import { Component, inject, input, signal, effect, untracked } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ButtonModule } from 'primeng/button';
import { DatePickerModule } from 'primeng/datepicker';
import { FloatLabelModule } from 'primeng/floatlabel';
import { InputMaskModule } from 'primeng/inputmask';
import { InputTextModule } from 'primeng/inputtext';
import { KeyFilterModule } from 'primeng/keyfilter';
import { PasswordModule } from 'primeng/password';
import { StepperModule } from 'primeng/stepper';
import { TextareaModule } from 'primeng/textarea';
import { ToastModule } from 'primeng/toast';
import { ToggleButtonModule } from 'primeng/togglebutton';
import { PosLoadingComponent } from '../../../../shared/ui/loading/pos_loading/pos_loading.component';
import { VietNamAddressSelectComponent } from '../../../../shared/ui/field/viet-nam-address-select/viet_nam_address_select.component';
import { MerchantWizard } from '../../../../shared/interfaces/merchant_wizard.interface';
import { CookiesService } from '../../../../core/services/systems/cookies.service';
import { SetupWizardStateService } from '../../../../core/services/merchants/setup-wizard-state.service';
import { MerchantActivitiesSelectorComponent } from '../merchant_activities_selector/merchant-activities-selector.component';
import { CommonModule } from '@angular/common';
import { NgIcon } from '@ng-icons/core';

@Component({
  selector: 'app-setup-merchant-profile-wizard',
  templateUrl: './setup-merchant-profile-wizard.component.html',
  imports: [
    FloatLabelModule,
    FormsModule,
    ToastModule,
    StepperModule,
    InputTextModule,
    PasswordModule,
    ButtonModule,
    ToggleButtonModule,
    TextareaModule,
    KeyFilterModule,
    DatePickerModule,
    InputMaskModule,
    PosLoadingComponent,
    VietNamAddressSelectComponent,
    MerchantActivitiesSelectorComponent,
    CommonModule,
    NgIcon
  ],
  standalone: true,
})
export class SetupMerchantProfileWizardComponent {
  static merchant_profile_cookie: string = 'merchant_cookie';
  private cookieService = inject(CookiesService);
  public wizardState = inject(SetupWizardStateService);
  private merchantWizard = signal<MerchantWizard | null>(null);

  constructor() {
    effect(() => {
      this.wizardState.merchantActivityIds();
      this.wizardState.merchantPrimaryActivityId();
      untracked(() => {
        this.checkActiveView();
      });
    });
  }

  activateCallback = input.required<Function>();
  setActiveView = input.required<Function>();
  showLoading = signal<boolean>(true);

  displayName = '';
  legalName = '';
  legalAddress = '';
  representativeName = '';
  timeZoneId = '';

  ngOnInit(): void {
    try {
      const merchantCookie = this.cookieService.getCookie(
        SetupMerchantProfileWizardComponent.merchant_profile_cookie,
      );
      setTimeout(() => {}, 2000);
      if (merchantCookie || merchantCookie.trim().length > 0) {
        this.merchantWizard.set(JSON.parse(merchantCookie));
        this.displayName = this.merchantWizard()?.displayName || '';
        this.legalName = this.merchantWizard()?.legalName || '';
        this.legalAddress = this.merchantWizard()?.legalAddress || '';
        this.representativeName = this.merchantWizard()?.representativeName || '';
        this.timeZoneId = this.merchantWizard()?.timeZoneId || '';
        this.checkActiveView();
        return;
      } else {
        console.log('Cookie not found');
        return;
      }
    } catch (error) {
      console.log(error);
      return;
    }
  }

  onLoadingFinish(): void {
    this.showLoading.set(false);
    return;
  }

  setLegalAddress(Address: string) {
    this.legalAddress = Address;
    this.checkActiveView();
    return;
  }

  validTimeZone(): boolean {
    if (!this.timeZoneId.trim()) return false;
    try {
      new Intl.DateTimeFormat('en', { timeZone: this.timeZoneId.trim() });
      return true;
    } catch {
      return false;
    }
  }

  checkActiveView() {
    this.wizardState.clearError('merchantProfile.displayName');
    this.wizardState.clearError('merchantProfile.legalName');
    this.wizardState.clearError('merchantProfile.legalAddress');
    this.wizardState.clearError('merchantProfile.representativeName');

    const isValid = Boolean(
      this.displayName &&
      this.displayName.trim().length > 0 &&
      this.legalName &&
      this.legalName.trim().length > 0 &&
      this.representativeName &&
      this.representativeName.trim().length > 0 &&
      this.validTimeZone() &&
      this.wizardState.merchantActivityIds().size > 0 &&
      this.wizardState.merchantPrimaryActivityId() !== null
    );

    const setActive = this.setActiveView();
    if (typeof setActive === 'function') {
      this.merchantWizard.set({
        displayName: this.displayName,
        legalName: this.legalName,
        legalAddress: this.legalAddress,
        representativeName: this.representativeName,
        timeZoneId: this.timeZoneId.trim(),
      });
      this.cookieService.setCookie(
        SetupMerchantProfileWizardComponent.merchant_profile_cookie,
        JSON.stringify(this.merchantWizard()),
        new Date(Date.now() + 60 * 60 * 1000),
      );
      setActive(isValid);
    }
  }
}
