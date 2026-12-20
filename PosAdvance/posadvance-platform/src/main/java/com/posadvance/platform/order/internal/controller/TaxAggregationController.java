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

/** Merchant working-context tax schedule and compatible CSV export. */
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

    @GetMapping("/config")
    public ResponseEntity<com.posadvance.platform.accounting.api.tax.TaxReportConfigurationApi.Configuration> config() {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.reportConfiguration());
    }

    @GetMapping(value="/export.xlsx", produces="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
    public ResponseEntity<byte[]> exportXlsx(@RequestParam String period) {
        var export=service.exportXlsx(period);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename("bang-ke-ban-ra-"+export.period()+".xlsx").build().toString())
                .body(export.bytes());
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
                        .filename("tax-supporting-data-" + period.trim() + ".csv")
                        .build().toString())
                .body(body);
    }
}
