package com.posadvance.platform.order.internal.salesreturn.controller;

import com.posadvance.platform.common.security.RequirePermission;
import com.posadvance.platform.order.internal.salesreturn.dto.response.ReturnEvidenceResponse;
import com.posadvance.platform.order.internal.salesreturn.service.ReturnEvidenceService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/returns/{caseId}/evidences")
@RequiredArgsConstructor
public class ReturnEvidenceController {
    private final ReturnEvidenceService evidence;
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @RequirePermission(action = "SALES_RETURN_REQUEST_CREATE", resourceType = "SALES_RETURN")
    public ResponseEntity<ReturnEvidenceResponse> upload(@PathVariable UUID caseId,
            @RequestParam(required = false) UUID itemId, @RequestPart("file") MultipartFile file) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(evidence.upload(caseId, itemId, file));
    }
    @GetMapping("/{evidenceId}/content")
    public ResponseEntity<byte[]> download(@PathVariable UUID caseId, @PathVariable UUID evidenceId) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.IMAGE_PNG)
                .header("X-Content-Type-Options", "nosniff").header("Content-Disposition", "attachment; filename=\"" + evidenceId + ".png\"")
                .body(evidence.download(caseId, evidenceId));
    }
}
