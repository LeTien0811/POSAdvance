package com.posadvance.platform.product.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * Contract cong khai phan loai thue GTGT dong (Dot 3A Commit 2b).
 * Module khac (Pricing, Order, Accounting) chi phu thuoc interface
 * nay thay vi product.internal. code la khoa tham chieu xuyen module
 * (Dot 3B dung vat_classification_code); legacyEnumCode anh xa enum
 * cu RATE_0/5/8/10/KCT/KKKNT trong giai doan chua sua products.
 * code/taxTreatment/ratePercent bat bien sau tao: doi chinh sach
 * thue thi tao ma moi, ma cu dat effectiveTo/ngung dung.
 */
public interface VatClassificationApi {

    /**
     * Tom tat mot ma VAT. ratePercent la phan tram (8.00), rateFraction
     * la thap phan (0.08) cho TaxPriceCalculator; EXEMPT/NOT_DECLARED
     * ca hai null. effectiveFromEditable/hasDependencies de FE System
     * Portal khoa/mo o effectiveFrom dung trang thai phu thuoc.
     */
    record VatSummaryView(
            String code,
            String legacyEnumCode,
            String name,
            String description,
            String taxTreatment,
            BigDecimal ratePercent,
            BigDecimal rateFraction,
            String einvoiceTaxCode,
            LocalDate effectiveFrom,
            LocalDate effectiveTo,
            String status,
            long version,
            boolean hasDependencies,
            boolean effectiveFromEditable) {

        public VatSummaryView withDependencyFlags(boolean dependencies) {
            return new VatSummaryView(code, legacyEnumCode, name, description,
                    taxTreatment, ratePercent, rateFraction, einvoiceTaxCode,
                    effectiveFrom, effectiveTo, status, version,
                    dependencies, !dependencies);
        }
    }

    /** ratePercent (8.00) -> thap phan (0.08); null giu null. */
    static BigDecimal rateFractionOf(BigDecimal ratePercent) {
        return ratePercent == null ? null : ratePercent.movePointLeft(2).stripTrailingZeros();
    }

    /**
     * Tom tat theo ma (nhan ca code moi lan legacy_enum_code, map tra
     * ca hai khoa). Khong loc status/hieu luc de hien thi lich su.
     * Rong/null tra Map.of() khong SQL IN ().
     */
    Map<String, VatSummaryView> findSummariesByCodes(Collection<String> codes);

    /**
     * Danh sach chon duoc: ACTIVE + trong cua so hieu luc dong hai dau
     * [effective_from, effective_to] theo ngay Asia/Ho_Chi_Minh.
     */
    List<VatSummaryView> findAllActiveVatClassifications();

    /**
     * Khoa FOR SHARE va xac minh ACTIVE + trong cua so hieu luc truoc
     * khi tao tham chieu moi (chong TOCTOU voi ngung/het hieu luc).
     * Caller goi trong transaction ghi cua minh.
     */
    VatSummaryView lockAndValidateActiveVat(String code);

    /**
     * Dem Product ACTIVE tham chieu theo ca code lan legacy_enum_code
     * tren products.vat_classification (Dot 3A chua sua products).
     */
    long countActiveVatDependencies(String code);
}
