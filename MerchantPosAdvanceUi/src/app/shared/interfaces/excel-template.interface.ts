export type ExcelTemplateKind='SHIFT_OPEN'|'SHIFT_CLOSE'|'STOCK_DAILY_COUNT'|'STOCK_MONTHLY_COUNT';
export const EXCEL_TEMPLATE_KINDS:readonly ExcelTemplateKind[]=['SHIFT_OPEN','SHIFT_CLOSE','STOCK_DAILY_COUNT','STOCK_MONTHLY_COUNT'];
export interface ExcelTemplateVersion {id:string;familyId:string;revision:number;merchantId:string;kind:ExcelTemplateKind;storeIds:string[];validFrom:string;validTo:string|null;filename:string;checksum:string;createdBy:string;createdAt:string;}
export interface ExcelTemplateView {version:ExcelTemplateVersion;archivedAt:string|null;state:string;}
export interface ExcelTemplatePublish {kind:ExcelTemplateKind;storeIds:string[];validFrom:string;validTo:string|null;previousVersionId:string|null;}
export interface ExcelTemplateDownload {versionId:string;filename:string;contentType:string;base64:string;}
