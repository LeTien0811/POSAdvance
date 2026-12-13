package com.posadvance.platform.order.internal.dto.response;
import com.posadvance.platform.finance.api.query.PaymentEvidenceReadApi;
import java.time.*;
import java.util.*;
/** Draft source evidence. Null means missing/unverified, never an inferred tax exemption. */
public record DraftTaxDataResponse(UUID orderId,String orderCode,String merchantId,String storeId,@com.fasterxml.jackson.annotation.JsonFormat(shape=com.fasterxml.jackson.annotation.JsonFormat.Shape.STRING) LocalDateTime orderCreatedAt,
        String status,String currencyCode,String customerPayable,String taxCalculationStatus,String profileVersion,
        String taxpayerId,String taxCode,String taxpayerType,String calculationMethod,String taxPolicyVersion,@com.fasterxml.jackson.annotation.JsonFormat(shape=com.fasterxml.jackson.annotation.JsonFormat.Shape.STRING) Instant taxPointAt,
        String recordedEnterpriseVat,String sellerTurnoverVatLiability,String sellerPersonalIncomeTaxLiability,
        List<Line> lines,List<PaymentEvidenceReadApi.Evidence> payments,List<String> missingEvidence,boolean filingReady) {
    public record Line(UUID orderItemId,String productId,String productName,String quantity,String sellingPrice,String lineTotal,
            String taxCategory,String ruleId,String ruleVersion,String legalReference,String taxableBase,String recordedVat) {}
}
