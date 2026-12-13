import { MerchantBankAccountProfile } from './merchant-bank-account-profile.interface';
import { StoreWizard } from './store_wizard.interface';
import { MerchantWizard } from './merchant_wizard.interface';

export interface SetupWizardRequest {
  merchantProfile: MerchantWizard;
  store: StoreWizard;
  businessActivities: { activitiesId: string; isPrimary: boolean }[];
  storeBusinessActivities: { activitiesId: string; isPrimary: boolean }[];
  bankAccountProfileRequest: MerchantBankAccountProfile | null;
}
