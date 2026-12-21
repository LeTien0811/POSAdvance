package com.posadvance.platform.order.internal.controller;

import com.posadvance.platform.order.internal.service.AssistantTaxExportService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/tax/aggregation/assistant-exports")
@RequiredArgsConstructor
public class AssistantTaxExportController {
    private final AssistantTaxExportService exports;
    public record Create(@NotBlank String period, @NotNull AssistantTaxExportService.Format format) {}

    @PostMapping
    public ResponseEntity<AssistantTaxExportService.Ticket> create(@Valid @RequestBody Create body) {
        return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore())
                .body(exports.create(body.period(), body.format()));
    }

    @GetMapping("/{fileCode}")
    public ResponseEntity<byte[]> download(@PathVariable String fileCode) {
        var result = exports.download(fileCode);
        var type = result.format() == AssistantTaxExportService.Format.DOCX
                ? "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
                : "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .contentType(MediaType.parseMediaType(type))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(result.fileName()).build().toString())
                .header("X-Content-Type-Options", "nosniff")
                .body(result.bytes());
    }
}
