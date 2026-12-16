package com.posadvance.platform.order.internal.controller;

import com.posadvance.platform.order.internal.dto.response.TaxAggregationResponse;
import com.posadvance.platform.order.internal.service.TaxAggregationService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;

/**
 * WP-09 — API tổng hợp dữ liệu hỗ trợ khai thuế theo kỳ tháng (YYYY-MM)
 * hoặc kỳ quý (YYYY-Qn, n=1..4).
 * Merchant xác định từ WorkingContext, không nhận merchantId từ client.
 * Kết quả luôn ở trạng thái DRAFT: kỳ lọc theo thời điểm tạo đơn, chưa phải
 * căn cứ ghi nhận thuế chính thức; thuế đầu vào chưa có chứng cứ
 * (inputTaxEvidence=MISSING). Export là dữ liệu hỗ trợ, không phải tờ khai
 * chính thức/nộp cơ quan thuế.
 */
@RestController
@RequestMapping("/api/v1/tax/aggregation")
@RequiredArgsConstructor
public class TaxAggregationController {

    private final TaxAggregationService service;

    @GetMapping
    public ResponseEntity<TaxAggregationResponse> aggregate(@RequestParam String period) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(service.aggregate(period));
    }

    /** Đối soát VAT tổng hợp với TK 33311; chỉ đọc, merchant từ WorkingContext. */
    @GetMapping("/reconciliation")
    public ResponseEntity<TaxAggregationService.TaxReconciliation> reconcile(
            @RequestParam String period) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(service.reconcile(period));
    }

    @GetMapping(value = "/export", produces = "text/csv")
    public ResponseEntity<byte[]> exportCsv(@RequestParam String period) {
        byte[] body = service.exportCsv(period).getBytes(StandardCharsets.UTF_8);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename("tax-supporting-data-" + period + ".csv")
                        .build().toString())
                .body(body);
    }
}
