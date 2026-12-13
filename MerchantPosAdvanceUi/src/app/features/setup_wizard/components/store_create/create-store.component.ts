import { Component, inject, input, OnInit, signal, effect, untracked } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { PasswordModule } from 'primeng/password';
import { InputTextModule } from 'primeng/inputtext';
import { FloatLabelModule } from 'primeng/floatlabel';
import { ButtonModule } from 'primeng/button';
import { ToastModule } from 'primeng/toast';
import { StepperModule } from 'primeng/stepper';
import { ToggleButtonModule } from 'primeng/togglebutton';
import { TextareaModule } from 'primeng/textarea';
import { KeyFilterModule } from 'primeng/keyfilter';
import { DatePickerModule } from 'primeng/datepicker';
import { InputMaskModule } from 'primeng/inputmask';
import { SelectModule } from 'primeng/select';
import {
  INDUSTRY_CATEGORIES,
  IndustryCategory,
} from '../../../../shared/interfaces/industry_category.interface';
import { NgIcon } from '@ng-icons/core';
import { CookiesService } from '../../../../core/services/systems/cookies.service';
import { StoreWizard } from '../../../../shared/interfaces/store_wizard.interface';
import { PosLoadingComponent } from '../../../../shared/ui/loading/pos_loading/pos_loading.component';
import { VietNamAddressSelectComponent } from '../../../../shared/ui/field/viet-nam-address-select/viet_nam_address_select.component';
import { SetupWizardStateService } from '../../../../core/services/merchants/setup-wizard-state.service';
import { StoreActivitiesSelectorComponent } from '../store_activities_selector/store-activities-selector.component';
import { CommonModule } from '@angular/common';

@Component({
  selector: 'app-store-create-componenent',
  templateUrl: 'create-store.component.html',
  imports: [
    SelectModule,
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
    NgIcon,
    PosLoadingComponent,
    VietNamAddressSelectComponent,
    StoreActivitiesSelectorComponent,
    CommonModule
  ],
  host: { class: 'flex flex-col h-full min-h-0' },
  standalone: true,
})
export class StoreCreateComponent implements OnInit {
  static merchant_store_cookie: string = 'merchant_store';
  private _cookieService = inject(CookiesService);
  public wizardState = inject(SetupWizardStateService);
  private merchantStore = signal<StoreWizard | null>(null);

  constructor() {
    effect(() => {
      this.wizardState.storeActivityIds();
      untracked(() => {
        this.checkActiveView();
      });
    });
  }

  public INDUSTRY_CATEGORIES: IndustryCategory[] = INDUSTRY_CATEGORIES;

  showLoading = signal<boolean>(true);
  activateCallback = input.required<Function>();
  setActiveView = input.required<Function>();

  storeName = '';
  storeCode = '';
  storeAddress = '';
  storePhone = '';
  storeType = '';

  public STORE_TYPES = [
    { code: 'PHYSICAL_STORE', name: 'Cửa hàng trực tiếp' },
    { code: 'ONLINE_STORE', name: 'Cửa hàng trực tuyến' },
    { code: 'SHOWROOM', name: 'Showroom' },
    { code: 'SERVICE_CENTER', name: 'Trung tâm dịch vụ / sửa chữa' },
    { code: 'WAREHOUSE', name: 'Kho hàng' },
    { code: 'PICKUP_POINT', name: 'Điểm nhận hàng' },
    { code: 'OFFICE_BRANCH', name: 'Chi nhánh / văn phòng' },
    { code: 'POPUP_STORE', name: 'Điểm bán tạm thời' },
    { code: 'OTHER', name: 'Khác' }
  ];

  ngOnInit(): void {
    try {
      const merchantStoreCookie = this._cookieService.getCookie(
        StoreCreateComponent.merchant_store_cookie,
      );
      if (merchantStoreCookie || merchantStoreCookie.trim().length > 0) {
        this.merchantStore.set(JSON.parse(merchantStoreCookie));
        this.storeName = this.merchantStore()?.storeName || '';
        this.storeCode = this.merchantStore()?.storeCode || '';
        this.storeAddress = this.merchantStore()?.storeAddress || '';
        this.storePhone = this.merchantStore()?.storePhone || '';
        this.storeType = this.merchantStore()?.storeType || '';
        this.checkActiveView();
        return;
      } else {
        console.log('Cookie not found');
        return;
      }
    } catch (error) {
      console.log(error);
    }
  }

  onLoadingFinish(): void {
    this.showLoading.set(false);
  }

  setStoreAdress(Adress: string) {
    this.storeAddress = Adress;
    this.checkActiveView();
  }

  checkActiveView() {
    this.wizardState.clearError('store.storeName');
    this.wizardState.clearError('store.storeAddress');
    this.wizardState.clearError('store.storePhone');
    this.wizardState.clearError('store.storeType');

    const cleanedPhone = this.storePhone ? this.storePhone.replace(/\s/g, '') : '';

    const isValid = Boolean(
      this.storeName &&
      this.storeName.trim().length > 0 &&
      this.storeCode.trim().length > 0 &&
      (cleanedPhone.length === 0 || /^\d{10}$/.test(cleanedPhone)) &&
      this.storeType && 
      this.storeType.trim().length > 0 &&
      this.wizardState.storeActivityIds().size > 0
    );

    const setActive = this.setActiveView();
    if (typeof setActive === 'function') {
      this.merchantStore.set({
        storeName: this.storeName,
        storeCode: this.storeCode.trim() || undefined,
        storeAddress: this.storeAddress,
        storePhone: cleanedPhone,
        storeType: this.storeType,
      });
      this._cookieService.setCookie(
        StoreCreateComponent.merchant_store_cookie,
        JSON.stringify(this.merchantStore()),
        new Date(Date.now() + 60 * 60 * 100),
      );
      setActive(isValid);
    }
  }
}
