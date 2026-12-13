export interface DraftTaxLine {orderItemId:string;productId:string|null;productName:string;quantity:string|null;sellingPrice:string|null;lineTotal:string|null;taxCategory:string|null;ruleId:string|null;ruleVersion:string|null;legalReference:string|null;taxableBase:string|null;recordedVat:string|null;}
export interface DraftTaxRow {
  orderId:string;orderCode:string;merchantId:string;storeId:string;orderCreatedAt:string;status:string;currencyCode:string|null;customerPayable:string|null;
  taxCalculationStatus:string;profileVersion:string|null;taxpayerId:string|null;taxCode:string|null;taxpayerType:string|null;calculationMethod:string|null;taxPolicyVersion:string|null;taxPointAt:string|null;
  recordedEnterpriseVat:string|null;sellerTurnoverVatLiability:string|null;sellerPersonalIncomeTaxLiability:string|null;lines:DraftTaxLine[];
  payments:{paymentId:string;orderId:string;storeId:string;amount:string|null;method:string;status:string;createdAt:string|null}[];missingEvidence:string[];filingReady:false;
}
export interface DraftTaxQuery {storeId:string;from:string;to:string;page:number;size:number;}
export interface DraftTaxPage {content:DraftTaxRow[];totalElements:number;}
