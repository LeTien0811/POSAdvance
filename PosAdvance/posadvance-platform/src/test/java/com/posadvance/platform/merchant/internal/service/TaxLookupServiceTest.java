package com.posadvance.platform.merchant.internal.service;

import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * Regression source (NOT_RUN): tra cứu mã số thuế phải fail-closed khi thiếu
 * cấu hình VietQR, không trả dữ liệu doanh nghiệp giả lập trên production.
 */
class TaxLookupServiceTest {

    private TaxLookupService serviceWithCredentials(String apiKey, String clientId) {
        TaxLookupService service = new TaxLookupService();
        ReflectionTestUtils.setField(service, "apiKey", apiKey);
        ReflectionTestUtils.setField(service, "clientId", clientId);
        return service;
    }

    @Test
    void missingCredentialsReturnNullInsteadOfMockCompany() {
        assertNull(serviceWithCredentials("", "").lookupTaxId("0102030405"));
        assertNull(serviceWithCredentials(null, null).lookupTaxId("0102030405"));
    }

    @Test
    void mockCredentialsReturnNullInsteadOfMockCompany() {
        assertNull(serviceWithCredentials("mock", "mock").lookupTaxId("0316794479"));
    }
}
