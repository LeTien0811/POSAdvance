package com.posadvance.platform.merchant.internal.service;

import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

@Service
@Slf4j
public class TaxLookupService {

    private final RestTemplate restTemplate = new RestTemplate();

    @Value("${spring.vietqr.api-key:}")
    private String apiKey;

    @Value("${spring.vietqr.client-id:}")
    private String clientId;

    /**
     * Tra cứu thông tin doanh nghiệp theo mã số thuế qua VietQR.
     * Fail-closed: thiếu cấu hình API key/client id thì trả null để caller
     * báo không tìm thấy, tuyệt đối không trả dữ liệu doanh nghiệp giả lập
     * trên đường production. Không ghi API key vào log.
     */
    public VietQrBusinessData lookupTaxId(String taxCode) {
        if (apiKey == null || apiKey.isBlank() || "mock".equalsIgnoreCase(apiKey.trim())
                || clientId == null || clientId.isBlank()
                || "mock".equalsIgnoreCase(clientId.trim())) {
            log.warn("Tra cứu mã số thuế bị từ chối: chưa cấu hình VietQR API key/client id.");
            return null;
        }
        log.info("START - Tra cứu mã số thuế: {}", taxCode);

        try {
            String url = "https://api.vietqr.io/v2/business/" + taxCode;
            HttpHeaders headers = new HttpHeaders();
            headers.set("x-api-key", apiKey);
            headers.set("x-client-id", clientId);
            HttpEntity<Void> entity = new HttpEntity<>(headers);

            ResponseEntity<VietQrResponse> response = restTemplate.exchange(
                    url, HttpMethod.GET, entity, VietQrResponse.class);

            if (response.getBody() != null && "00".equals(response.getBody().getCode())) {
                VietQrBusinessData data = response.getBody().getData();
                if (data != null) {
                    log.info("Tra cứu mã số thuế {} thành công từ VietQR API: {}", taxCode, data.getName());
                    return data;
                }
            }
        } catch (Exception e) {
            log.warn("Lỗi khi kết nối VietQR API để tra cứu mã số thuế: {} - {}", taxCode, e.getMessage());
        }

        return null;
    }

    @Data
    public static class VietQrResponse {
        private String code;
        private String desc;
        private VietQrBusinessData data;
    }

    @Data
    public static class VietQrBusinessData {
        private String id;
        private String name;
        private String internationalName;
        private String shortName;
        private String address;
    }
}
