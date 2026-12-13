package com.posadvance.platform.finance.internal.shift;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

@RestController
@RequestMapping("/api/v1/cash-shifts")
@RequiredArgsConstructor
public class CashShiftController {
    private final CashShiftService service;
    private final CashShiftWorkbookService workbooks;

    public record Open(@NotBlank String storeId, @NotNull LocalDate businessDate) {
    }

    public record Revision(@Min(0) long revision) {
    }

    public record Count(@Min(0) long revision,
            @NotNull @DecimalMin("0") @Digits(integer = 15, fraction = 4) BigDecimal counted,
            @NotBlank @Size(max = 1000) String reason) {
    }

    public record Close(@Min(0) long revision, boolean lastCustomerHandled) {
    }

    public record Review(@NotBlank String decision, @NotBlank @Size(max = 1000) String reason) {
    }

    @GetMapping("/capability")
    public CashShiftService.Capability capability(@RequestParam String storeId) {
        return service.capability(storeId);
    }

    @GetMapping("/unassigned")
    public org.springframework.data.domain.Page<CashShiftStore.PendingReceipt> pending(@RequestParam String storeId,
            @RequestParam(defaultValue = "false") boolean managerView, @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size) {
        return service.pending(storeId, managerView, page, size);
    }

    @GetMapping
    public org.springframework.data.domain.Page<CashShiftView> list(@RequestParam String storeId,
            @RequestParam(defaultValue = "false") boolean managerView, @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size) {
        return service.list(storeId, managerView, page, size);
    }

    @GetMapping("/{id}")
    public CashShiftView read(@PathVariable UUID id) {
        return service.read(id);
    }

    @PostMapping
    public CashShiftView open(@Valid @RequestBody Open body, @RequestHeader("Idempotency-Key") UUID key) {
        return service.open(body.storeId(), body.businessDate(), key);
    }

    @PostMapping("/{id}/refresh")
    public CashShiftView refresh(@PathVariable UUID id, @Valid @RequestBody Revision body) {
        return service.refresh(id, body.revision());
    }

    @PostMapping("/{id}/count")
    public CashShiftView count(@PathVariable UUID id, @Valid @RequestBody Count body) {
        return service.count(id, body.revision(), body.counted(), body.reason());
    }

    @PostMapping("/{id}/close")
    public CashShiftView close(@PathVariable UUID id, @Valid @RequestBody Close body,
            @RequestHeader("Idempotency-Key") UUID key) {
        return service.close(id, body.revision(), key, body.lastCustomerHandled());
    }

    @GetMapping("/{id}/reviews")
    public List<CashShiftView.Review> reviews(@PathVariable UUID id) {
        return service.reviews(id);
    }

    @PostMapping("/{id}/reviews")
    public CashShiftView.Review review(@PathVariable UUID id, @Valid @RequestBody Review body,
            @RequestHeader("Idempotency-Key") UUID key) {
        return service.review(id, key, body.decision(), body.reason());
    }

    @GetMapping("/{id}/workbook")
    public CashShiftWorkbookService.Download workbook(@PathVariable UUID id) {
        return workbooks.export(id);
    }

    @PostMapping(value = "/{id}/workbook", consumes = "multipart/form-data")
    public CashShiftView upload(@PathVariable UUID id, @RequestParam("file") MultipartFile file)
            throws java.io.IOException {
        if (file.isEmpty() || file.getSize() > 262144)
            throw CashShiftService.bad("File XLSX rỗng hoặc quá 256KB");
        return workbooks.upload(id, file.getBytes());
    }
}
