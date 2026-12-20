/**
 * Hợp đồng cấu hình thuế cấp Chuỗi Kinh Doanh (TAX-UNLOCK-1).
 * Lưu trực tiếp, không còn bản nháp/gửi/phê duyệt ở luồng chính.
 * Điểm Kinh Doanh thừa hưởng cấu hình của Chuỗi.
 */
export type TaxCalculationMethod = 'CREDIT_METHOD' | 'DIRECT_METHOD';
export type TaxFilingPeriod = 'MONTHLY' | 'QUARTERLY';
export type TaxDirectBasis = 'TURNOVER' | 'VALUE_ADDED';
export type TaxpayerType = 'ENTERPRISE' | 'HOUSEHOLD_BUSINESS' | 'OTHER';
export type TaxRoundingPolicy = 'PER_LINE' | 'PER_TAX_GROUP' | 'WHOLE_DOCUMENT';
export type TaxVatPricePolicy = 'INCLUSIVE' | 'EXCLUSIVE';

/**
 * Yêu cầu lưu cấu hình. Chỉ hai lựa chọn cốt lõi là bắt buộc;
 * thông tin định danh bỏ trống thì không gửi để Backend lấy từ
 * Chuỗi Kinh Doanh hoặc trả TAX_CONFIGURATION_IDENTITY_REQUIRED.
 * effectiveFrom = null nghĩa là áp dụng ngay theo giờ máy chủ;
 * chuỗi ISO ở tương lai nghĩa là hẹn áp dụng. Không gửi effectiveTo.
 */
export interface TaxConfigurationRequest {
  calculationMethod: TaxCalculationMethod;
  filingPeriod: TaxFilingPeriod;
  taxpayerId?: string;
  taxCode?: string;
  legalName?: string;
  taxpayerType?: TaxpayerType;
  /** Bắt buộc khi DIRECT_METHOD; không gửi khi CREDIT_METHOD. */
  directTaxBasis?: TaxDirectBasis;
  vatRegistered?: boolean;
  roundingPolicy?: TaxRoundingPolicy;
  defaultVatPricePolicy?: TaxVatPricePolicy;
  effectiveFrom: string | null;
  changeReason?: string;
}

/** Một phiên bản cấu hình thuế đã lưu (đang áp dụng hoặc đã hẹn). */
export interface TaxConfiguration {
  versionId?: string;
  merchantId?: string;
  calculationMethod: TaxCalculationMethod;
  filingPeriod: TaxFilingPeriod | null;
  taxpayerId?: string | null;
  taxCode?: string | null;
  legalName?: string | null;
  taxpayerType?: TaxpayerType | null;
  directTaxBasis?: TaxDirectBasis | null;
  vatRegistered?: boolean | null;
  roundingPolicy?: TaxRoundingPolicy | null;
  defaultVatPricePolicy?: TaxVatPricePolicy | null;
  effectiveFrom: string;
  effectiveTo?: string | null;
  recordedAt?: string | null;
  changedBy?: string | null;
  changeReason?: string | null;
  posSellingEnabled?: boolean;
  posSellingBlockedReason?: string | null;
}

/** GET /current: chưa cấu hình là trạng thái bình thường, không phải lỗi. */
export interface TaxCurrentConfiguration {
  configured: boolean;
  configuration: TaxConfiguration | null;
}

/** Phiên bản trong lịch sử; bản cũ có thể chưa ghi kỳ kê khai (null). */
export interface TaxProfileVersion {
  versionId: string;
  merchantId: string;
  taxpayerId: string;
  taxCode: string;
  legalName: string;
  taxpayerType: TaxpayerType;
  calculationMethod: TaxCalculationMethod;
  filingPeriod: TaxFilingPeriod | null;
  directTaxBasis: TaxDirectBasis | null;
  vatRegistered: boolean;
  roundingPolicy: TaxRoundingPolicy;
  defaultVatPricePolicy: TaxVatPricePolicy;
  effectiveFrom: string;
  effectiveTo: string | null;
  createdAt: string;
  /** Chỉ còn để đọc lịch sử cũ; giao diện không hiện trạng thái duyệt. */
  approvalStatus?: string;
  supersedesVersionId?: string | null;
}

export interface TaxProfileTimeline {
  merchantId: string;
  revision: number;
  recordedAsOf: string;
  entries: {
    profileVersionId: string;
    effectiveFrom: string;
    effectiveTo: string | null;
    decisionEventId: string;
  }[];
}

export interface TaxApiResponse<T> {
  success: boolean;
  data: T;
  message?: string;
  errorCode?: string;
}
