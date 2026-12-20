package com.posadvance.platform.accounting.internal.tax.controller;

import com.posadvance.platform.accounting.api.tax.*;
import com.posadvance.platform.accounting.internal.tax.dto.TaxProfileHttpResponse;
import com.posadvance.platform.accounting.internal.tax.dto.TaxTimelineHttpResponse;
import com.posadvance.platform.accounting.internal.tax.service.MerchantTaxProfileService;
import com.posadvance.platform.accounting.internal.tax.service.TaxConfigurationService;
import com.posadvance.platform.common.dto.ApiResponse;
import com.posadvance.platform.common.exception.BusinessException;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.time.Instant;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/tax/profiles")
@RequiredArgsConstructor
public class MerchantTaxProfileController {
    private final MerchantTaxProfileService profiles;
    private final com.posadvance.platform.accounting.internal.tax.service.TaxProfileDecisionService decisions;
    private final TaxConfigurationService configuration;

    @GetMapping
    public ApiResponse<Page<TaxProfileHttpResponse>> history(@RequestParam(defaultValue="0") int page,
            @RequestParam(defaultValue="10") int size) {
        return ApiResponse.ok(profiles.history(page,size).map(TaxProfileHttpResponse::from),"Tax profile history");
    }

    /** TAX-UNLOCK-1: chưa cấu hình vẫn 200 {configured:false}, không 404. */
    @GetMapping("/current")
    public ApiResponse<TaxConfigurationResponse> current(@RequestParam(required=false) Instant at) {
        return ApiResponse.ok(configuration.current(at),"Current Merchant tax configuration");
    }

    /**
     * TAX-UNLOCK-1: lưu cấu hình trực tiếp, không phê duyệt. Nhận raw body để
     * idempotency hash tính trên đúng byte payload; 201 tạo mới, 200 replay.
     */
    @PostMapping("/configuration")
    public ResponseEntity<ApiResponse<TaxConfigurationResponse>> configure(
            @RequestBody byte[] rawBody, @RequestHeader("Idempotency-Key") UUID key) {
        var result = configuration.configure(rawBody, key);
        return ResponseEntity.status(result.replayed() ? HttpStatus.OK : HttpStatus.CREATED)
                .body(ApiResponse.ok(result.response(), "Tax configuration saved"));
    }

    @GetMapping("/stores/{storeId}")
    public ApiResponse<TaxProfileHttpResponse> inherited(@PathVariable String storeId,@RequestParam Instant at) {
        return ApiResponse.ok(TaxProfileHttpResponse.from(profiles.inheritedAtStore(storeId,at)),"Inherited Merchant tax profile");
    }

    // TAX-UNLOCK-1: đường nháp/phê duyệt cũ đóng hẳn (FE chuyển sang
    // /configuration cùng gói). 410 vô điều kiện, không kiểm quyền trước.
    @PostMapping
    public ApiResponse<TaxProfileHttpResponse> create() {
        throw approvalWorkflowRemoved();
    }
    @PutMapping("/{versionId}")
    public ApiResponse<TaxProfileHttpResponse> revise(@PathVariable String versionId) {
        throw approvalWorkflowRemoved();
    }
    @PostMapping("/decisions")
    public ApiResponse<TaxDecisionResponse> decide() {
        throw approvalWorkflowRemoved();
    }
    private static BusinessException approvalWorkflowRemoved() {
        return new BusinessException("TAX_APPROVAL_WORKFLOW_REMOVED", HttpStatus.GONE);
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
            case "TAX_IDEMPOTENCY_CONFLICT","TAX_REVISION_STALE","TAX_PROFILE_STALE","TAX_PROFILE_ALREADY_DECIDED","TAX_PROFILE_NOT_EFFECTIVE","TAX_DECISION_TERMINAL","TAX_FUTURE_SCHEDULE_CONFLICT","DIRECT_METHOD_NOT_YET_ENABLED" -> 409;
            case "TAX_COMMIT_UNCERTAIN","TAX_DEADLINE_EXCEEDED","TAX_RETRY_EXHAUSTED" -> 503;
            default -> 422;
        };
        return org.springframework.http.ResponseEntity.status(status)
                .body(ApiResponse.<Void>error("Tax configuration is invalid or unavailable",ex.getErrorCode()));
    }
}
