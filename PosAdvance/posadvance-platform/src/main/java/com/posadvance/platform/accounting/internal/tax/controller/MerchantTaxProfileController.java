package com.posadvance.platform.accounting.internal.tax.controller;

import com.posadvance.platform.accounting.api.tax.*;
import com.posadvance.platform.accounting.internal.tax.dto.TaxProfileHttpResponse;
import com.posadvance.platform.accounting.internal.tax.dto.TaxTimelineHttpResponse;
import com.posadvance.platform.accounting.internal.tax.service.MerchantTaxProfileService;
import com.posadvance.platform.common.dto.ApiResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.web.bind.annotation.*;
import java.time.Instant;

@RestController
@RequestMapping("/api/v1/tax/profiles")
@RequiredArgsConstructor
public class MerchantTaxProfileController {
    private final MerchantTaxProfileService profiles;
    private final com.posadvance.platform.accounting.internal.tax.service.TaxProfileDecisionService decisions;
    @GetMapping
    public ApiResponse<Page<TaxProfileHttpResponse>> history(@RequestParam(defaultValue="0") int page,
            @RequestParam(defaultValue="10") int size) {
        return ApiResponse.ok(profiles.history(page,size).map(TaxProfileHttpResponse::from),"Tax profile history");
    }
    @GetMapping("/stores/{storeId}")
    public ApiResponse<TaxProfileHttpResponse> inherited(@PathVariable String storeId,@RequestParam Instant at) {
        return ApiResponse.ok(TaxProfileHttpResponse.from(profiles.inheritedAtStore(storeId,at)),"Inherited Merchant tax profile");
    }
    @PostMapping
    public ApiResponse<TaxProfileHttpResponse> create(@Valid @RequestBody TaxProfileDraftRequest request, @RequestHeader("Idempotency-Key") java.util.UUID key) {
        return ApiResponse.created(TaxProfileHttpResponse.from(profiles.appendDraft(request,null,key)),"Tax draft created; legal approval required");
    }
    @PutMapping("/{versionId}")
    public ApiResponse<TaxProfileHttpResponse> revise(@PathVariable String versionId,@Valid @RequestBody TaxProfileDraftRequest request, @RequestHeader("Idempotency-Key") java.util.UUID key) {
        return ApiResponse.ok(TaxProfileHttpResponse.from(profiles.appendDraft(request,versionId,key)),"New draft revision created; previous evidence preserved");
    }

    @PostMapping("/decisions")
    public ApiResponse<TaxDecisionResponse> decide(@Valid @RequestBody TaxDecisionRequest request,
            @RequestHeader("Idempotency-Key") java.util.UUID key) {
        return ApiResponse.ok(decisions.decide(request,key),"Merchant Tax decision recorded; legal tax rules unchanged");
    }
    @GetMapping("/decisions")
    public ApiResponse<java.util.List<TaxDecisionResponse>> decisions(@RequestParam(defaultValue="20") int size) {
        return ApiResponse.ok(decisions.history(size),"Immutable Tax decision history");
    }
    @GetMapping("/timeline")
    public ApiResponse<TaxTimelineHttpResponse> timeline(@RequestParam(required=false) Instant recordedAsOf) {
        return ApiResponse.ok(TaxTimelineHttpResponse.from(decisions.timeline(recordedAsOf)),"Decision-backed effective timeline");
    }

    @ExceptionHandler(TaxResolutionException.class)
    public org.springframework.http.ResponseEntity<ApiResponse<Void>> configurationUnavailable(TaxResolutionException ex) {
        int status=switch(ex.getErrorCode()) {
            case "TAX_SELF_APPROVAL_DENIED" -> 403;
            case "TAX_IDEMPOTENCY_CONFLICT","TAX_REVISION_STALE","TAX_PROFILE_STALE","TAX_PROFILE_ALREADY_DECIDED","TAX_PROFILE_NOT_EFFECTIVE","TAX_DECISION_TERMINAL" -> 409;
            case "TAX_COMMIT_UNCERTAIN","TAX_DEADLINE_EXCEEDED","TAX_RETRY_EXHAUSTED" -> 503;
            default -> 422;
        };
        return org.springframework.http.ResponseEntity.status(status)
                .body(ApiResponse.<Void>error("Tax configuration is invalid or unavailable",ex.getErrorCode()));
    }
}
