import { MerchantBankAccountProfile } from './merchant-bank-account-profile.interface';
import { StoreWizard } from './store_wizard.interface';
import { MerchantWizard } from './merchant_wizard.interface';

export type GroupCapability = 'SALES' | 'INVENTORY' | 'FINANCE';

export interface SetupWizardRequest {
  merchantProfile: MerchantWizard;
  store?: StoreWizard | null;
  businessActivities: { activitiesId: string; isPrimary: boolean }[];
  storeBusinessActivities?: { activitiesId: string; isPrimary: boolean }[] | null;
  bankAccountProfileRequest: MerchantBankAccountProfile | null;
}

/** Hợp đồng canonical Group-first (POST /api/v1/merchants/setup-wizard/group). */
export interface GroupSetupWizardRequest {
  groupName: string;
  groupTimeZoneId: string;
  selected: GroupCapability[];
  organization: SetupWizardRequest;
}

/** Kết quả 201 Created từ OnboardingController.registerGroup. */
export interface GroupSetupWizardResponse {
  groupId: string;
  merchantId: string;
  storeId: string;
  workingId: string;
}
