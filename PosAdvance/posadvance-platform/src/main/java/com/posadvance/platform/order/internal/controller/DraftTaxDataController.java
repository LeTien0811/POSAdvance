package com.posadvance.platform.order.internal.controller;

import com.posadvance.platform.order.internal.service.DraftTaxDataService;
import com.posadvance.platform.order.internal.dto.response.DraftTaxDataResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.*;
import org.springframework.data.domain.Page;
import org.springframework.web.bind.annotation.*;
import java.time.LocalDateTime;

@RestController
@RequestMapping("/api/v1/orders/tax-data-draft")
@RequiredArgsConstructor
public class DraftTaxDataController {
    private final DraftTaxDataService service;

    @GetMapping
    public ResponseEntity<Page<DraftTaxDataResponse>> read(@RequestParam String storeId,
            @RequestParam LocalDateTime from, @RequestParam LocalDateTime to,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "10") int size) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(service.read(new DraftTaxDataService.Request(storeId, from, to, page, size)));
    }

    @GetMapping("/export")
    public ResponseEntity<DraftTaxDataService.Export> export(@RequestParam String storeId,
            @RequestParam LocalDateTime from, @RequestParam LocalDateTime to,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "10") int size) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(service.export(new DraftTaxDataService.Request(storeId, from, to, page, size)));
    }
}
