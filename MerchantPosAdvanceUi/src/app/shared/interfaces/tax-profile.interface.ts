export interface TaxProfileDraft {
  taxpayerId:string;taxCode:string;legalName:string;
  taxpayerType:'ENTERPRISE'|'HOUSEHOLD_BUSINESS'|'OTHER';
  calculationMethod:'CREDIT_METHOD'|'DIRECT_METHOD';directTaxBasis:'TURNOVER'|'VALUE_ADDED'|null;
  vatRegistered:boolean;roundingPolicy:'PER_LINE'|'PER_TAX_GROUP'|'WHOLE_DOCUMENT';
  defaultVatPricePolicy:'INCLUSIVE'|'EXCLUSIVE';effectiveFrom:string;effectiveTo:string|null;changeReason:string;
}
export interface TaxProfileVersion extends Omit<TaxProfileDraft,'changeReason'> {
  versionId:string;merchantId:string;approvalStatus:string;supersedesVersionId:string|null;createdAt:string;
}
export interface TaxProfileTimeline {merchantId:string;revision:number;recordedAsOf:string;entries:{profileVersionId:string;effectiveFrom:string;effectiveTo:string|null;decisionEventId:string}[];}
export interface TaxApiResponse<T>{success:boolean;data:T;message?:string;errorCode?:string;}
