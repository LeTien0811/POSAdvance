export interface MerchantWizard {
  displayName: string; // Ten Doanh Nghiep hien thi
  legalName: string; // Ten Doanh Nghiep Phap Ly
  legalAddress: string; // Dia Chi Doanh Nghiep Phap Ly
  representativeName: string; // Ten Nguoi Dai Dien Phap ly
  taxCode?: string;
  phone?: string;
  email?: string;
  timeZoneId: string;
}
