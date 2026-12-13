package com.posadvance.platform.finance.internal.management.controller;

import com.posadvance.platform.common.dto.ApiResponse;
import com.posadvance.platform.common.security.RequirePermission;
import com.posadvance.platform.finance.api.FinancePermissions;
import com.posadvance.platform.finance.internal.management.dto.*;
import com.posadvance.platform.finance.internal.management.service.FinanceManagementService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Controller phục vụ Composite Read APIs cho Quản trị Tài chính và Dòng tiền Đa khách thuê (Multi-Tenant Finance Hub).
 * Hỗ trợ:
 * 1. Finance Overview (Merchant & Store scope)
 * 2. Composite Payment Transactions List (Store hydration, Order hydration, Reconciliation status)
 * 3. Payment Transaction Detail (Audit metadata, masked bank account)
 * 4. Store-by-Store Financial Comparison Summary
 * 5. Payment Reconciliation Audit Engine (Order vs Payment)
 * 6. Bank Account Configuration & Visibility (Least privilege masking)
 */
@RestController
@RequestMapping("/api/v1/finance-management")
@RequiredArgsConstructor
@Slf4j
public class FinanceManagementController {

    private final FinanceManagementService financeManagementService;

    /** Sort properties that exist on PaymentTransaction (same allowlist as PaymentSearchRequest). */
    static final Set<String> PAYMENT_SORT_FIELDS = Set.of(
            "id", "createdAt", "amount", "storeId", "orderId", "status", "paymentMethod", "payosOrderCode");

    /**
     * Bounded, deterministic paging for finance read APIs: page >= 0, size 1..100,
     * allowlisted sort field/direction, unique id tie-breaker. Invalid input is a
     * controlled IllegalArgumentException instead of an unbounded query or a
     * property-reference 500 from an arbitrary sortBy.
     */
    static Pageable paymentPageable(int page, int size, String sortBy, String sortDirection) {
        if (page < 0 || size < 1 || size > 100)
            throw new IllegalArgumentException("page>=0 and size=1..100 required");
        String field = sortBy == null || sortBy.isBlank() ? "createdAt" : sortBy.trim();
        if (!PAYMENT_SORT_FIELDS.contains(field))
            throw new IllegalArgumentException("Unsupported payment sort: " + field);
        Sort.Direction direction = sortDirection == null || sortDirection.isBlank()
                ? Sort.Direction.DESC : Sort.Direction.fromString(sortDirection.trim());
        Sort sort = Sort.by(direction, field);
        if (!"id".equals(field)) sort = sort.and(Sort.by(direction, "id"));
        return PageRequest.of(page, size, sort);
    }

    /**
     * 1. Lấy thông tin tổng quan tài chính (KPIs, Store breakdown, Phương thức thanh toán, Biểu đồ doanh thu).
     */
    @GetMapping("/overview")
    @RequirePermission(action = FinancePermissions.FINANCIAL_REPORT, resourceType = "FINANCE")
    public ResponseEntity<ApiResponse<FinanceOverviewDto>> getOverview(
            @RequestParam(required = false) String storeId,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate) {

        Timestamp startTs = parseTimestamp(startDate, false);
        Timestamp endTs = parseTimestamp(endDate, true);

        FinanceOverviewDto result = financeManagementService.getOverview(storeId, startTs, endTs);
        return ResponseEntity.ok(ApiResponse.ok(result, "Lấy tổng quan tài chính thành công"));
    }

    /**
     * 2. Lấy danh sách giao dịch thanh toán tổng hợp (phân trang, lọc đa chiều, hydrate store & order).
     */
    @GetMapping("/payments")
    @RequirePermission(action = FinancePermissions.PAYMENT_DIRECTORY, resourceType = "FINANCE")
    public ResponseEntity<ApiResponse<Page<PaymentTransactionDto>>> getPayments(
            @RequestParam(required = false) String storeId,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String paymentMethod,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(defaultValue = "createdAt") String sortBy,
            @RequestParam(defaultValue = "DESC") String sortDirection) {

        Pageable pageable = paymentPageable(page, size, sortBy, sortDirection);

        Timestamp startTs = parseTimestamp(startDate, false);
        Timestamp endTs = parseTimestamp(endDate, true);

        Page<PaymentTransactionDto> result = financeManagementService.getPayments(
                storeId, status, paymentMethod, search, startTs, endTs, pageable);

        return ResponseEntity.ok(ApiResponse.ok(result, "Lấy danh sách giao dịch thanh toán thành công"));
    }

    /**
     * 3. Lấy chi tiết giao dịch thanh toán kèm đối soát đơn hàng và thông tin ngân hàng thụ hưởng (được che mờ).
     */
    @GetMapping("/payments/{id}")
    @RequirePermission(action = FinancePermissions.PAYMENT_DIRECTORY, resourceType = "FINANCE")
    public ResponseEntity<ApiResponse<PaymentTransactionDetailDto>> getPaymentDetail(@PathVariable UUID id) {
        PaymentTransactionDetailDto result = financeManagementService.getPaymentDetail(id);
        return ResponseEntity.ok(ApiResponse.ok(result, "Lấy chi tiết giao dịch thành công"));
    }

    /**
     * 4. Báo cáo so sánh tài chính giữa các cửa hàng thuộc Merchant.
     */
    @GetMapping("/store-summary")
    @RequirePermission(action = FinancePermissions.FINANCIAL_REPORT, resourceType = "FINANCE")
    public ResponseEntity<ApiResponse<List<StoreFinanceSummaryDto>>> getStoreSummary() {
        List<StoreFinanceSummaryDto> result = financeManagementService.getStoreSummary();
        return ResponseEntity.ok(ApiResponse.ok(result, "Lấy báo cáo so sánh tài chính các cửa hàng thành công"));
    }

    /**
     * 5. Báo cáo đối soát độc lập giữa Đơn hàng (Order) và Giao dịch Thanh toán (Payment).
     */
    @GetMapping("/reconciliation")
    @RequirePermission(action = FinancePermissions.PAYMENT_RECONCILIATION, resourceType = "FINANCE")
    public ResponseEntity<ApiResponse<Page<PaymentReconciliationDto>>> getReconciliation(
            @RequestParam(required = false) String storeId,
            @RequestParam(required = false) PaymentReconciliationStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(defaultValue = "createdAt") String sortBy,
            @RequestParam(defaultValue = "DESC") String sortDirection) {

        Pageable pageable = paymentPageable(page, size, sortBy, sortDirection);

        Page<PaymentReconciliationDto> result = financeManagementService.getReconciliation(storeId, status, pageable);
        return ResponseEntity.ok(ApiResponse.ok(result, "Lấy danh sách đối soát thanh toán thành công"));
    }

    /**
     * 6. Danh sách cấu hình tài khoản ngân hàng các chi nhánh (che mờ số tài khoản theo nguyên tắc Least Privilege).
     */
    @GetMapping("/bank-accounts")
    @RequirePermission(action = FinancePermissions.PAYMENT_CONFIGURATION, resourceType = "FINANCE")
    public ResponseEntity<ApiResponse<List<MerchantBankAccountDto>>> getBankAccounts() {
        List<MerchantBankAccountDto> result = financeManagementService.getBankAccounts();
        return ResponseEntity.ok(ApiResponse.ok(result, "Lấy danh sách tài khoản ngân hàng thành công"));
    }

    // =========================================================================
    // HELPER METHODS
    // =========================================================================

    private Timestamp parseTimestamp(String input, boolean endOfDay) {
        if (input == null || input.isBlank()) {
            return null;
        }
        try {
            if (input.matches("^\\d+$")) {
                return new Timestamp(Long.parseLong(input));
            }
            if (input.matches("^\\d{4}-\\d{2}-\\d{2}$")) {
                LocalDate date = LocalDate.parse(input);
                return Timestamp.valueOf(endOfDay ? date.atTime(23, 59, 59, 999000000) : date.atStartOfDay());
            }
            if (input.endsWith("Z")) {
                return Timestamp.from(Instant.parse(input));
            }
            return Timestamp.valueOf(LocalDateTime.parse(input, DateTimeFormatter.ISO_DATE_TIME));
        } catch (Exception e) {
            log.warn("Không thể parse timestamp từ chuỗi [{}]: {}", input, e.getMessage());
            return null;
        }
    }
}

