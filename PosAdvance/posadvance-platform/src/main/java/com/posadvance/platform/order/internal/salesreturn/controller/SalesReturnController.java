package com.posadvance.platform.order.internal.salesreturn.controller;

import com.posadvance.platform.finance.api.FinancePermissions;

import com.posadvance.platform.common.security.RequirePermission;
import com.posadvance.platform.order.internal.salesreturn.dto.request.ApproveRefundRequest;
import com.posadvance.platform.order.internal.salesreturn.dto.request.PreliminaryInspectionRequest;
import com.posadvance.platform.order.internal.salesreturn.dto.request.CreateReturnCaseRequest;
import com.posadvance.platform.order.internal.salesreturn.dto.request.DisburseRefundRequest;
import com.posadvance.platform.order.internal.salesreturn.dto.request.InspectReturnItemRequest;
import com.posadvance.platform.order.internal.salesreturn.dto.request.RejectRefundRequest;
import com.posadvance.platform.order.internal.salesreturn.dto.response.ReturnCaseResponse;
import com.posadvance.platform.order.internal.salesreturn.service.RefundExecutionService;
import com.posadvance.platform.order.internal.salesreturn.service.SalesReturnService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.http.CacheControl;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping({"/api/v1/returns", "/api/v1/returns/"})
@RequiredArgsConstructor
@Slf4j
public class SalesReturnController {

    private final SalesReturnService salesReturnService;
    private final RefundExecutionService refundExecutionService;

    @PostMapping
    @RequirePermission(action = "SALES_RETURN_REQUEST_CREATE", resourceType = "SALES_RETURN")
    public ResponseEntity<ReturnCaseResponse> createReturnCase(@Valid @RequestBody CreateReturnCaseRequest request) {
        log.info("Nhận yêu cầu tạo đơn trả hàng cho đơn: {}", request.getOrderId());
        ReturnCaseResponse response = salesReturnService.createReturnCase(request);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(response);
    }

    @GetMapping("/{id}")
    public ResponseEntity<ReturnCaseResponse> getReturnCaseById(@PathVariable UUID id) {
        ReturnCaseResponse response = salesReturnService.getReturnCase(id);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(response);
    }

    @GetMapping
    public ResponseEntity<Page<ReturnCaseResponse>> listReturnCases(
            @RequestParam(required = false) String storeId,
            @PageableDefault(page = 0, size = 20, sort = "requestedAt", direction = Sort.Direction.DESC) Pageable pageable) {
        Page<ReturnCaseResponse> page = salesReturnService.listReturnCases(storeId, pageable);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(page);
    }

    @PostMapping("/{returnCaseId}/items/{itemId}/inspect")
    @RequirePermission(action = "SALES_RETURN_INSPECT", resourceType = "SALES_RETURN")
    public ResponseEntity<ReturnCaseResponse> inspectItem(
            @PathVariable UUID returnCaseId,
            @PathVariable UUID itemId,
            @Valid @RequestBody InspectReturnItemRequest request) {
        log.info("Kiểm tra hàng trả: returnCaseId={}, itemId={}, condition={}, faultType={}",
                returnCaseId, itemId, request.getCondition(), request.getFaultType());
        ReturnCaseResponse response = salesReturnService.inspectItem(returnCaseId, itemId, request);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(response);
    }

    @PostMapping("/{returnCaseId}/items/{itemId}/preliminary-inspection")
    @RequirePermission(action = "SALES_RETURN_REQUEST_CREATE", resourceType = "SALES_RETURN")
    public ResponseEntity<ReturnCaseResponse> preliminary(@PathVariable UUID returnCaseId, @PathVariable UUID itemId,
            @Valid @RequestBody PreliminaryInspectionRequest request) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(salesReturnService.recordPreliminary(returnCaseId, itemId, request));
    }

    @PostMapping("/{id}/approve-refund")
    @RequirePermission(action = FinancePermissions.REFUND_APPROVAL, resourceType = "SALES_RETURN")
    public ResponseEntity<ReturnCaseResponse> approveRefund(
            @PathVariable UUID id,
            @RequestBody(required = false) ApproveRefundRequest request) {
        log.info("Phê duyệt hoàn tiền cho đơn trả hàng: {}", id);
        ReturnCaseResponse response = refundExecutionService.approveRefund(id, request);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(response);
    }

    @PostMapping("/{id}/reject-refund")
    @RequirePermission(action = FinancePermissions.REFUND_APPROVAL, resourceType = "SALES_RETURN")
    public ResponseEntity<ReturnCaseResponse> rejectRefund(
            @PathVariable UUID id,
            @Valid @RequestBody RejectRefundRequest request) {
        log.info("Từ chối hoàn tiền cho đơn trả hàng: {}, lý do: {}", id, request.getRejectionReason());
        ReturnCaseResponse response = refundExecutionService.rejectRefund(id, request);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(response);
    }

    @PostMapping("/{id}/disburse-refund")
    @RequirePermission(action = FinancePermissions.REFUND_DISBURSEMENT, resourceType = "SALES_REFUND")
    public ResponseEntity<ReturnCaseResponse> disburseCashRefund(
            @PathVariable UUID id,
            @RequestBody(required = false) DisburseRefundRequest request) {
        log.info("Chi trả hoàn tiền cho đơn trả hàng: {}", id);
        ReturnCaseResponse response = refundExecutionService.disburseCashRefund(id, request);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(response);
    }
}
