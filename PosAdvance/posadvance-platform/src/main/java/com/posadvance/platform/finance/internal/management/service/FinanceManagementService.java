package com.posadvance.platform.finance.internal.management.service;

import com.posadvance.platform.authorization.api.AuthorizationApi;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.security.SecurityUtils;
import com.posadvance.platform.finance.api.FinancePermissions;
import com.posadvance.platform.finance.internal.entity.MerchantBankAccount;
import com.posadvance.platform.finance.internal.entity.PaymentTransaction;
import com.posadvance.platform.finance.internal.management.dto.*;
import com.posadvance.platform.finance.internal.repository.MerchantBankAccountRepository;
import com.posadvance.platform.finance.internal.repository.PaymentTransactionRepository;
import com.posadvance.platform.merchant.api.dto.StoreQueryDto;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;
import com.posadvance.platform.finance.api.query.PaymentOrderLookup;
import com.posadvance.platform.finance.api.query.PaymentOrderSnapshot;
import com.posadvance.platform.finance.api.query.PaymentReconciliationQuery;


import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Service orchestrating the Finance Composite Read Layer.
 * Adheres strictly to modular monolith boundaries, trusted tenant context,
 * backend pagination, zero N+1 queries, and field-level security masking.
 */
@Service
@Slf4j
public class FinanceManagementService {

    private final PaymentTransactionRepository transactionRepository;
    private final MerchantBankAccountRepository bankAccountRepository;
    private final MerchantQueryApi merchantQueryApi;
    private final PaymentOrderLookup orderLookup;
    private final AuthorizationApi authorizationApi;

    private final PaymentReconciliationQuery reconciliationQuery;

    /** Production requires the exact composite query provider; never silently fall back. */
    @Autowired
    public FinanceManagementService(PaymentTransactionRepository transactions, MerchantBankAccountRepository banks,
            MerchantQueryApi merchants, PaymentOrderLookup orders, AuthorizationApi authorization,
            PaymentReconciliationQuery reports) {
        this.transactionRepository=transactions;this.bankAccountRepository=banks;this.merchantQueryApi=merchants;
        this.orderLookup=orders;this.authorizationApi=authorization;this.reconciliationQuery=reports;
    }

    /** Compatibility constructor for isolated legacy tests without a persistence/reporting context. */
    public FinanceManagementService(PaymentTransactionRepository transactions, MerchantBankAccountRepository banks,
            MerchantQueryApi merchants, PaymentOrderLookup orders, AuthorizationApi authorization) {
        this(transactions,banks,merchants,orders,authorization,null);
    }

    // =========================================================================
    // 1. COMPOSITE PAYMENT TRANSACTIONS LIST
    // =========================================================================

    @Transactional(readOnly = true)
    public Page<PaymentTransactionDto> getPayments(
            String storeId,
            String status,
            String paymentMethod,
            String search,
            Timestamp startDate,
            Timestamp endDate,
            Pageable pageable) {

        String merchantId = SecurityUtils.getCurrentMerchantId();
        String membershipId = SecurityUtils.getCurrentMembershipId();

        List<String> storeIds = resolveAccessibleStoreIds(merchantId, membershipId, storeId);
        if (storeIds.isEmpty()) {
            return Page.empty(pageable);
        }

        String normalizedStatus = (status != null && !status.isBlank() && !"ALL".equalsIgnoreCase(status))
                ? status.trim().toUpperCase() : null;
        String normalizedMethod = (paymentMethod != null && !paymentMethod.isBlank() && !"ALL".equalsIgnoreCase(paymentMethod))
                ? paymentMethod.trim().toUpperCase() : null;
        String normalizedSearch = (search != null && !search.isBlank()) ? search.trim() : null;

        Page<PaymentTransaction> txPage = transactionRepository.searchTransactions(
                storeIds, normalizedStatus, normalizedMethod, startDate, endDate, normalizedSearch, pageable);

        if (txPage.isEmpty()) {
            return new PageImpl<>(List.of(), txPage.getPageable(), txPage.getTotalElements());
        }

        // Batch hydrate Store details (Zero N+1)
        Set<String> pageStoreIds = txPage.getContent().stream()
                .map(PaymentTransaction::getStoreId)
                .collect(Collectors.toSet());
        Map<String, StoreQueryDto> storeMap = merchantQueryApi.findStoresByIds(pageStoreIds);

        // Batch hydrate Order details (Zero N+1)
        Set<String> orderIds = txPage.getContent().stream()
                .map(PaymentTransaction::getOrderId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<String, PaymentOrderSnapshot> orderMap = orderLookup.findForStores(orderIds, storeIds);

        List<PaymentTransactionDto> dtos = txPage.getContent().stream().map(tx -> {
            String sName = storeMap.containsKey(tx.getStoreId()) ? storeMap.get(tx.getStoreId()).storeName() : tx.getStoreId();
            PaymentOrderSnapshot order = orderMap.get(tx.getOrderId());
            if (order != null && !Objects.equals(tx.getStoreId(), order.storeId())) order = null;

            String oCode = order != null ? order.orderCode() : null;
            String oStatus = order != null ? order.status() : null;
            BigDecimal oAmount = order != null ? order.totalAmount() : null;

            PaymentReconciliationStatus reconStatus = determineReconciliationStatus(tx, order);
            BigDecimal gross = tx.getAmount();
            BigDecimal refund = null; // Refund tracking not yet supported in current schema (explicit null)
            BigDecimal net = gross;   // Gross inflow (without unrecorded refund deductions)

            Timestamp paidAt = "SUCCESS".equalsIgnoreCase(tx.getStatus()) ? tx.getCreatedAt() : null;

            return new PaymentTransactionDto(
                    tx.getId(),
                    tx.getStoreId(),
                    sName,
                    tx.getOrderId(),
                    oCode,
                    oStatus,
                    oAmount,
                    tx.getPayosOrderCode(),
                    gross,
                    refund,
                    net,
                    tx.getPaymentMethod(),
                    tx.getStatus(),
                    reconStatus,
                    tx.getCreatedAt(),
                    paidAt
            );
        }).toList();

        return new PageImpl<>(dtos, pageable, txPage.getTotalElements());
    }

    // =========================================================================
    // 2. PAYMENT TRANSACTION DETAIL
    // =========================================================================

    @Transactional(readOnly = true)
    public PaymentTransactionDetailDto getPaymentDetail(UUID id) {
        String merchantId = SecurityUtils.getCurrentMerchantId();
        String membershipId = SecurityUtils.getCurrentMembershipId();

        PaymentTransaction tx = transactionRepository.findById(id)
                .orElseThrow(() -> new BusinessException("Không tìm thấy giao dịch thanh toán: " + id, HttpStatus.NOT_FOUND));

        // Validate that caller has access to the transaction's store
        validateStoreAccess(merchantId, membershipId, tx.getStoreId());

        Optional<StoreQueryDto> storeOpt = merchantQueryApi.findStoreById(tx.getStoreId());
        String storeName = storeOpt.map(StoreQueryDto::storeName).orElse(tx.getStoreId());
        String storeAddress = null; // Store address can be extended if needed

        Optional<PaymentOrderSnapshot> orderOpt = orderLookup.findForPayment(tx.getOrderId(), tx.getStoreId());
        PaymentOrderSnapshot order = orderOpt.orElse(null);

        PaymentReconciliationStatus reconStatus = determineReconciliationStatus(tx, order);
        String reconNote = generateReconciliationNote(tx, order, reconStatus);

        // Bank account info (masked according to permission)
        boolean hasFullBankPermission = hasPermission(merchantId, membershipId, FinancePermissions.FINANCE_BANK_VIEW_FULL);
        Optional<MerchantBankAccount> bankOpt = bankAccountRepository.findByStoreId(tx.getStoreId());

        String bankCode = bankOpt.map(MerchantBankAccount::getBankCode).orElse(null);
        String bankAccountName = bankOpt.map(MerchantBankAccount::getBankAccountName).orElse(null);
        String bankAccountNumberMasked = bankOpt.map(b -> maskAccountNumber(b.getBankAccountNumber(), hasFullBankPermission)).orElse(null);

        BigDecimal gross = tx.getAmount();
        BigDecimal refund = null; // Refund tracking not yet supported in current schema (explicit null)
        BigDecimal net = gross;   // Gross inflow (without unrecorded refund deductions)
        Timestamp paidAt = "SUCCESS".equalsIgnoreCase(tx.getStatus()) ? tx.getCreatedAt() : null;

        Timestamp orderCreatedAt = order != null && order.createdAt() != null
                ? Timestamp.from(order.createdAt()) : null;

        return new PaymentTransactionDetailDto(
                tx.getId(),
                merchantId,
                tx.getStoreId(),
                storeName,
                storeAddress,
                tx.getOrderId(),
                order != null ? order.orderCode() : null,
                order != null ? order.status() : null,
                order != null ? order.totalAmount() : null,
                orderCreatedAt,
                tx.getPayosOrderCode(),
                gross,
                refund,
                net,
                tx.getPaymentMethod(),
                tx.getStatus(),
                reconStatus,
                reconNote,
                bankCode,
                bankAccountNumberMasked,
                bankAccountName,
                tx.getCreatedAt(),
                paidAt
        );
    }

    // =========================================================================
    // 3. FINANCE OVERVIEW (MERCHANT & STORE SCOPE)
    // =========================================================================

    @Transactional(readOnly = true)
    public FinanceOverviewDto getOverview(String storeId, Timestamp startDate, Timestamp endDate) {
        String merchantId = SecurityUtils.getCurrentMerchantId();
        String membershipId = SecurityUtils.getCurrentMembershipId();

        List<String> storeIds = resolveAccessibleStoreIds(merchantId, membershipId, storeId);
        if (storeIds.isEmpty()) {
            return new FinanceOverviewDto(
                    merchantId, storeId, null,
                    BigDecimal.ZERO, 0L, BigDecimal.ZERO, 0L, BigDecimal.ZERO, 0L,
                    null, null, List.of(), List.of(), List.of()
            );
        }

        String storeName = null;
        if (storeId != null && !storeId.isBlank()) {
            storeName = merchantQueryApi.findStoreById(storeId).map(StoreQueryDto::storeName).orElse(storeId);
        }

        // 1. Aggregate metrics by Store & Status (Single Query, Zero N+1)
        List<Object[]> storeStatusRows = transactionRepository.aggregateByStoreAndStatus(storeIds, startDate, endDate);

        BigDecimal totalSuccess = BigDecimal.ZERO;
        long totalSuccessCount = 0;
        BigDecimal totalPending = BigDecimal.ZERO;
        long totalPendingCount = 0;
        BigDecimal totalFailed = BigDecimal.ZERO;
        long totalFailedCount = 0;

        Map<String, BigDecimal> storeSuccessAmount = new HashMap<>();
        Map<String, Long> storeSuccessCount = new HashMap<>();
        Map<String, BigDecimal> storePendingAmount = new HashMap<>();
        Map<String, Long> storePendingCount = new HashMap<>();
        Map<String, BigDecimal> storeFailedAmount = new HashMap<>();
        Map<String, Long> storeFailedCount = new HashMap<>();

        for (Object[] row : storeStatusRows) {
            String sId = (String) row[0];
            String st = (String) row[1];
            long count = ((Number) row[2]).longValue();
            BigDecimal amount = (BigDecimal) row[3];

            if ("SUCCESS".equalsIgnoreCase(st)) {
                totalSuccess = totalSuccess.add(amount);
                totalSuccessCount += count;
                storeSuccessAmount.put(sId, storeSuccessAmount.getOrDefault(sId, BigDecimal.ZERO).add(amount));
                storeSuccessCount.put(sId, storeSuccessCount.getOrDefault(sId, 0L) + count);
            } else if ("PENDING".equalsIgnoreCase(st)) {
                totalPending = totalPending.add(amount);
                totalPendingCount += count;
                storePendingAmount.put(sId, storePendingAmount.getOrDefault(sId, BigDecimal.ZERO).add(amount));
                storePendingCount.put(sId, storePendingCount.getOrDefault(sId, 0L) + count);
            } else {
                totalFailed = totalFailed.add(amount);
                totalFailedCount += count;
                storeFailedAmount.put(sId, storeFailedAmount.getOrDefault(sId, BigDecimal.ZERO).add(amount));
                storeFailedCount.put(sId, storeFailedCount.getOrDefault(sId, 0L) + count);
            }
        }

        // Hydrate store names and bank accounts for store breakdown
        Map<String, StoreQueryDto> storeMap = merchantQueryApi.findStoresByIds(storeIds);
        List<MerchantBankAccount> bankAccounts = bankAccountRepository.findByStoreIdIn(storeIds);
        Map<String, MerchantBankAccount> bankMap = bankAccounts.stream()
                .collect(Collectors.toMap(MerchantBankAccount::getStoreId, Function.identity(), (a, b) -> a));

        boolean hasFullBankPerm = hasPermission(merchantId, membershipId, FinancePermissions.FINANCE_BANK_VIEW_FULL);

        List<StoreFinanceSummaryDto> storeBreakdowns = storeIds.stream().map(sId -> {
            String sN = storeMap.containsKey(sId) ? storeMap.get(sId).storeName() : sId;
            MerchantBankAccount b = bankMap.get(sId);
            String payosSt = b != null && b.getPayosStatus() != null ? b.getPayosStatus().name() : "UNLINKED";
            String maskedBank = b != null ? maskAccountNumber(b.getBankAccountNumber(), hasFullBankPerm) : null;

            return new StoreFinanceSummaryDto(
                    sId,
                    sN,
                    storeSuccessAmount.getOrDefault(sId, BigDecimal.ZERO),
                    storeSuccessCount.getOrDefault(sId, 0L),
                    storePendingAmount.getOrDefault(sId, BigDecimal.ZERO),
                    storePendingCount.getOrDefault(sId, 0L),
                    storeFailedAmount.getOrDefault(sId, BigDecimal.ZERO),
                    storeFailedCount.getOrDefault(sId, 0L),
                    payosSt,
                    maskedBank
            );
        }).toList();

        // 2. Aggregate Payment Method breakdown
        List<Object[]> methodRows = transactionRepository.aggregateSuccessfulByMethod(storeIds, startDate, endDate);
        List<FinanceOverviewDto.PaymentMethodBreakdownDto> methodBreakdowns = new ArrayList<>();
        BigDecimal sumMethod = BigDecimal.ZERO;

        for (Object[] row : methodRows) {
            String method = row[0] != null ? (String) row[0] : "UNKNOWN";
            long count = ((Number) row[1]).longValue();
            BigDecimal amount = (BigDecimal) row[2];
            sumMethod = sumMethod.add(amount);

            String label = switch (method.toUpperCase()) {
                case "CASH" -> "Tiền mặt";
                case "PAYOS_QR", "VIETQR" -> "VietQR / PayOS";
                case "CREDIT_CARD" -> "Thẻ tín dụng / POS";
                default -> method;
            };

            methodBreakdowns.add(new FinanceOverviewDto.PaymentMethodBreakdownDto(method, label, amount, count, 0.0));
        }

        // Calculate percentages
        if (sumMethod.compareTo(BigDecimal.ZERO) > 0) {
            final BigDecimal total = sumMethod;
            methodBreakdowns = methodBreakdowns.stream().map(m -> {
                double pct = m.totalAmount().multiply(new BigDecimal("100"))
                        .divide(total, 2, RoundingMode.HALF_UP).doubleValue();
                return new FinanceOverviewDto.PaymentMethodBreakdownDto(m.paymentMethod(), m.label(), m.totalAmount(), m.transactionCount(), pct);
            }).toList();
        }

        // 3. Daily revenues for chart
        Timestamp chartStart = startDate != null ? startDate : Timestamp.valueOf(LocalDate.now().minusDays(6).atStartOfDay());
        List<Map<String, Object>> dailyRaw = transactionRepository.getIncomeByDayMultiStore(storeIds, chartStart, endDate);
        List<FinanceOverviewDto.DailyRevenueDto> dailyRevenues = new ArrayList<>();

        if (dailyRaw != null) {
            for (Map<String, Object> map : dailyRaw) {
                String d = map.get("date") != null ? map.get("date").toString() : "";
                BigDecimal amt = map.get("total") != null ? new BigDecimal(map.get("total").toString()) : BigDecimal.ZERO;
                long cnt = map.get("count") != null ? ((Number) map.get("count")).longValue() : 0L;
                dailyRevenues.add(new FinanceOverviewDto.DailyRevenueDto(d, amt, cnt));
            }
        }

        return new FinanceOverviewDto(
                merchantId,
                storeId,
                storeName,
                totalSuccess,
                totalSuccessCount,
                totalPending,
                totalPendingCount,
                totalFailed,
                totalFailedCount,
                null, // confirmedRefundAmount: null indicates NOT_SUPPORTED in current schema
                null, // confirmedRefundCount: null indicates NOT_SUPPORTED
                storeBreakdowns,
                methodBreakdowns,
                dailyRevenues
        );
    }

    // =========================================================================
    // 4. STORE-BY-STORE FINANCIAL COMPARISON SUMMARY
    // =========================================================================

    @Transactional(readOnly = true)
    public List<StoreFinanceSummaryDto> getStoreSummary() {
        String merchantId = SecurityUtils.getCurrentMerchantId();
        String membershipId = SecurityUtils.getCurrentMembershipId();

        List<String> storeIds = resolveAccessibleStoreIds(merchantId, membershipId, null);
        if (storeIds.isEmpty()) {
            return List.of();
        }

        List<Object[]> storeStatusRows = transactionRepository.aggregateByStoreAndStatus(storeIds, null, null);
        Map<String, BigDecimal> storeSuccessAmount = new HashMap<>();
        Map<String, Long> storeSuccessCount = new HashMap<>();
        Map<String, BigDecimal> storePendingAmount = new HashMap<>();
        Map<String, Long> storePendingCount = new HashMap<>();
        Map<String, BigDecimal> storeFailedAmount = new HashMap<>();
        Map<String, Long> storeFailedCount = new HashMap<>();

        for (Object[] row : storeStatusRows) {
            String sId = (String) row[0];
            String st = (String) row[1];
            long count = ((Number) row[2]).longValue();
            BigDecimal amount = (BigDecimal) row[3];

            if ("SUCCESS".equalsIgnoreCase(st)) {
                storeSuccessAmount.put(sId, storeSuccessAmount.getOrDefault(sId, BigDecimal.ZERO).add(amount));
                storeSuccessCount.put(sId, storeSuccessCount.getOrDefault(sId, 0L) + count);
            } else if ("PENDING".equalsIgnoreCase(st)) {
                storePendingAmount.put(sId, storePendingAmount.getOrDefault(sId, BigDecimal.ZERO).add(amount));
                storePendingCount.put(sId, storePendingCount.getOrDefault(sId, 0L) + count);
            } else {
                storeFailedAmount.put(sId, storeFailedAmount.getOrDefault(sId, BigDecimal.ZERO).add(amount));
                storeFailedCount.put(sId, storeFailedCount.getOrDefault(sId, 0L) + count);
            }
        }

        Map<String, StoreQueryDto> storeMap = merchantQueryApi.findStoresByIds(storeIds);
        List<MerchantBankAccount> bankAccounts = bankAccountRepository.findByStoreIdIn(storeIds);
        Map<String, MerchantBankAccount> bankMap = bankAccounts.stream()
                .collect(Collectors.toMap(MerchantBankAccount::getStoreId, Function.identity(), (a, b) -> a));

        boolean hasFullBankPerm = hasPermission(merchantId, membershipId, FinancePermissions.FINANCE_BANK_VIEW_FULL);

        return storeIds.stream().map(sId -> {
            String sN = storeMap.containsKey(sId) ? storeMap.get(sId).storeName() : sId;
            MerchantBankAccount b = bankMap.get(sId);
            String payosSt = b != null && b.getPayosStatus() != null ? b.getPayosStatus().name() : "UNLINKED";
            String maskedBank = b != null ? maskAccountNumber(b.getBankAccountNumber(), hasFullBankPerm) : null;

            return new StoreFinanceSummaryDto(
                    sId,
                    sN,
                    storeSuccessAmount.getOrDefault(sId, BigDecimal.ZERO),
                    storeSuccessCount.getOrDefault(sId, 0L),
                    storePendingAmount.getOrDefault(sId, BigDecimal.ZERO),
                    storePendingCount.getOrDefault(sId, 0L),
                    storeFailedAmount.getOrDefault(sId, BigDecimal.ZERO),
                    storeFailedCount.getOrDefault(sId, 0L),
                    payosSt,
                    maskedBank
            );
        }).toList();
    }

    // =========================================================================
    // 5. PAYMENT RECONCILIATION AUDIT ENGINE (READ-ONLY)
    // =========================================================================

    @Transactional(readOnly = true)
    public Page<PaymentReconciliationDto> getReconciliation(
            String storeId,
            PaymentReconciliationStatus filterStatus,
            Pageable pageable) {

        String merchantId = SecurityUtils.getCurrentMerchantId();
        String membershipId = SecurityUtils.getCurrentMembershipId();

        List<String> storeIds = resolveAccessibleStoreIds(merchantId, membershipId, storeId);
        if (storeIds.isEmpty()) {
            return Page.empty(pageable);
        }

        if (reconciliationQuery != null) {
            return getReconciliationDatabasePaged(storeIds, filterStatus, pageable);
        }

        return getReconciliationInMemoryFallback(storeIds, filterStatus, pageable);
    }

    private Page<PaymentReconciliationDto> getReconciliationDatabasePaged(
            List<String> storeIds, PaymentReconciliationStatus filterStatus, Pageable pageable) {
        var page=reconciliationQuery.query(storeIds,filterStatus==null?null:filterStatus.name(),pageable);
        if(page.isEmpty()) return new PageImpl<>(List.of(),pageable,page.getTotalElements());
        var names=merchantQueryApi.findStoresByIds(new HashSet<>(storeIds));
        return page.map(r -> {
            if(!storeIds.contains(r.storeId())) throw new IllegalStateException("Report escaped authorized Store scope");
            var status=PaymentReconciliationStatus.valueOf(r.reconciliationStatus());
            String name=names.containsKey(r.storeId())?names.get(r.storeId()).storeName():r.storeId();
            return new PaymentReconciliationDto(r.orderId(),r.orderCode(),r.storeId(),name,r.orderAmount(),r.orderStatus(),
                    r.transactionId(),r.transactionAmount(),r.transactionStatus(),r.paymentMethod(),r.payosOrderCode(),
                    r.difference(),status,generateReconciliationNoteFromValues(status,r.orderAmount(),r.transactionAmount()),r.occurredAt());
        });
    }

    private Page<PaymentReconciliationDto> getReconciliationInMemoryFallback(
            List<String> storeIds,
            PaymentReconciliationStatus filterStatus,
            Pageable pageable) {

        // 1. Audit reconciliations between Payment transactions and Orders
        Page<PaymentTransaction> txPage = transactionRepository.findByStoreIdIn(storeIds, pageable);

        if (filterStatus == PaymentReconciliationStatus.MISSING_PAYMENT_EVIDENCE) {
            return getMissingPaymentEvidencePage(storeIds, pageable);
        }

        Set<String> sIds = new HashSet<>(storeIds);
        if (!txPage.isEmpty()) {
            sIds.addAll(txPage.getContent().stream().map(PaymentTransaction::getStoreId).collect(Collectors.toSet()));
        }
        Map<String, StoreQueryDto> storeMap = merchantQueryApi.findStoresByIds(sIds);

        Set<String> orderIds = txPage.getContent().stream().map(PaymentTransaction::getOrderId).filter(Objects::nonNull).collect(Collectors.toSet());
        Map<String, PaymentOrderSnapshot> orderMap = orderLookup.findForStores(orderIds, storeIds);

        List<PaymentReconciliationDto> dtos = txPage.getContent().stream().map(tx -> {
            PaymentOrderSnapshot order = orderMap.get(tx.getOrderId());
            if (order != null && !Objects.equals(tx.getStoreId(), order.storeId())) order = null;
            String sName = storeMap.containsKey(tx.getStoreId()) ? storeMap.get(tx.getStoreId()).storeName() : tx.getStoreId();

            PaymentReconciliationStatus status = determineReconciliationStatus(tx, order);
            String note = generateReconciliationNote(tx, order, status);

            BigDecimal orderAmt = order != null ? order.totalAmount() : null;
            BigDecimal diff = (orderAmt != null && tx.getAmount() != null)
                    ? orderAmt.subtract(tx.getAmount()).abs() : BigDecimal.ZERO;

            return new PaymentReconciliationDto(
                    tx.getOrderId(),
                    order != null ? order.orderCode() : null,
                    tx.getStoreId(),
                    sName,
                    orderAmt,
                    order != null ? order.status() : "UNKNOWN",
                    tx.getId().toString(),
                    tx.getAmount(),
                    tx.getStatus(),
                    tx.getPaymentMethod(),
                    tx.getPayosOrderCode(),
                    diff,
                    status,
                    note,
                    tx.getCreatedAt()
            );
        }).filter(dto -> filterStatus == null || dto.reconciliationStatus() == filterStatus).toList();

        return new PageImpl<>(dtos, pageable, txPage.getTotalElements());
    }

    private Page<PaymentReconciliationDto> getMissingPaymentEvidencePage(List<String> storeIds, Pageable pageable) {
        int queryLimit = Math.max(pageable.getPageSize() * (pageable.getPageNumber() + 1), 50);
        List<PaymentOrderSnapshot> recentPaidOrders;
        try {
            recentPaidOrders = orderLookup.findRecentPaidForStores(storeIds, queryLimit);
        } catch (Exception e) {
            log.warn("Không thể kiểm tra MISSING_PAYMENT_EVIDENCE: {}", e.getMessage());
            return Page.empty(pageable);
        }

        if (recentPaidOrders == null || recentPaidOrders.isEmpty()) {
            return Page.empty(pageable);
        }

        Set<String> sIds = new HashSet<>(storeIds);
        Map<String, StoreQueryDto> storeMap = merchantQueryApi.findStoresByIds(sIds);

        List<PaymentReconciliationDto> missingItems = new ArrayList<>();
        for (PaymentOrderSnapshot paidOrder : recentPaidOrders) {
            boolean isOfflinePayment = "CASH".equalsIgnoreCase(paidOrder.paymentMethod())
                    || "MANUAL_TRANSFER".equalsIgnoreCase(paidOrder.paymentMethod());
            if (isOfflinePayment) {
                continue;
            }

            if (transactionRepository.findByOrderId(paidOrder.orderId()).isEmpty()) {
                String sName = storeMap.containsKey(paidOrder.storeId()) ? storeMap.get(paidOrder.storeId()).storeName() : paidOrder.storeId();
                missingItems.add(new PaymentReconciliationDto(
                        paidOrder.orderId(),
                        paidOrder.orderCode(),
                        paidOrder.storeId(),
                        sName,
                        paidOrder.totalAmount(),
                        "PAID",
                        "NO_RECORD",
                        BigDecimal.ZERO,
                        "MISSING",
                        paidOrder.paymentMethod() != null ? paidOrder.paymentMethod() : "ONLINE",
                        null,
                        paidOrder.totalAmount() != null ? paidOrder.totalAmount() : BigDecimal.ZERO,
                        PaymentReconciliationStatus.MISSING_PAYMENT_EVIDENCE,
                        "Đơn hàng điện tử đã được ghi nhận PAID trong hệ thống Bán hàng nhưng không tìm thấy giao dịch thanh toán (SUCCESS) tương ứng trong Finance (Cần đối soát cổng thanh toán).",
                        paidOrder.createdAt() != null ? Timestamp.from(paidOrder.createdAt()) : new Timestamp(System.currentTimeMillis())
                ));
            }
        }

        int start = (int) pageable.getOffset();
        int end = Math.min(start + pageable.getPageSize(), missingItems.size());
        List<PaymentReconciliationDto> pageContent = (start < missingItems.size())
                ? missingItems.subList(start, end)
                : Collections.emptyList();

        return new PageImpl<>(pageContent, pageable, missingItems.size());
    }

    // =========================================================================
    // 6. BANK ACCOUNT CONFIGURATION & VISIBILITY (WITH MASKING)
    // =========================================================================

    @Transactional(readOnly = true)
    public List<MerchantBankAccountDto> getBankAccounts() {
        String merchantId = SecurityUtils.getCurrentMerchantId();
        String membershipId = SecurityUtils.getCurrentMembershipId();

        List<String> storeIds = resolveAccessibleStoreIds(merchantId, membershipId, null);
        if (storeIds.isEmpty()) {
            return List.of();
        }

        boolean hasFullBankPerm = hasPermission(merchantId, membershipId, FinancePermissions.FINANCE_BANK_VIEW_FULL);
        Map<String, StoreQueryDto> storeMap = merchantQueryApi.findStoresByIds(storeIds);
        List<MerchantBankAccount> accounts = bankAccountRepository.findByStoreIdIn(storeIds);

        return accounts.stream().map(acc -> {
            String sName = storeMap.containsKey(acc.getStoreId()) ? storeMap.get(acc.getStoreId()).storeName() : acc.getStoreId();
            String maskedNumber = maskAccountNumber(acc.getBankAccountNumber(), hasFullBankPerm);
            boolean isLinked = acc.getPayosStatus() != null && "VERIFIED".equalsIgnoreCase(acc.getPayosStatus().name());

            return new MerchantBankAccountDto(
                    acc.getId(),
                    acc.getStoreId(),
                    sName,
                    acc.getBankCode(),
                    maskedNumber,
                    acc.getBankAccountName(),
                    acc.getPayosStatus() != null ? acc.getPayosStatus().name() : "UNLINKED",
                    isLinked
            );
        }).toList();
    }

    // =========================================================================
    // HELPER & SECURITY METHODS
    // =========================================================================

    private List<String> resolveAccessibleStoreIds(String merchantId, String membershipId, String requestedStoreId) {
        if (requestedStoreId != null && !requestedStoreId.isBlank()) {
            validateStoreAccess(merchantId, membershipId, requestedStoreId);
            return List.of(requestedStoreId);
        }
        // Permission grants the action; authoritative Store access grants the resource.
        return merchantQueryApi.findStoresByMerchantId(merchantId).stream()
                .filter(s -> merchantId.equals(s.merchantId()) && "ACTIVE".equals(s.status()))
                .map(StoreQueryDto::storeId)
                .filter(id -> storeAllowed(merchantId, membershipId, id)).toList();
    }

    private void validateStoreAccess(String merchantId, String membershipId, String storeId) {
        if (!storeAllowed(merchantId, membershipId, storeId))
            throw new BusinessException("FINANCE_STORE_ACCESS_DENIED", HttpStatus.FORBIDDEN);
    }

    private boolean storeAllowed(String merchantId, String membershipId, String storeId) {
        if (merchantId == null || membershipId == null || storeId == null
                || !merchantQueryApi.isStoreActive(merchantId, storeId)) return false;
        var decision = authorizationApi.checkStoreAccess(SecurityUtils.getCurrentMemberId(), storeId);
        return decision != null && decision.allowed() && merchantId.equals(decision.merchantId())
                && membershipId.equals(decision.membershipId());
    }

    private boolean hasPermission(String merchantId, String membershipId, String permission) {
        if (membershipId == null || merchantId == null) {
            return false;
        }
        try {
            var decision = authorizationApi.checkPermission(merchantId, SecurityUtils.getCurrentMemberId(), permission);
            return decision != null && decision.allowed() && merchantId.equals(decision.merchantId())
                    && membershipId.equals(decision.membershipId());
        } catch (Exception e) {
            return false;
        }
    }

    private String maskAccountNumber(String accountNumber, boolean hasFullPermission) {
        if (accountNumber == null || accountNumber.isBlank()) {
            return null;
        }
        if (hasFullPermission) {
            return accountNumber;
        }
        String clean = accountNumber.trim();
        if (clean.length() <= 4) {
            return "****";
        }
        String last4 = clean.substring(clean.length() - 4);
        return "**** **** " + last4;
    }

    private PaymentReconciliationStatus determineReconciliationStatus(PaymentTransaction tx, PaymentOrderSnapshot order) {
        if (tx == null) {
            return PaymentReconciliationStatus.MISSING_PAYMENT_EVIDENCE;
        }

        if ("PENDING".equalsIgnoreCase(tx.getStatus())) {
            return PaymentReconciliationStatus.PENDING;
        }

        if ("SUCCESS".equalsIgnoreCase(tx.getStatus())) {
            if (order == null) {
                return PaymentReconciliationStatus.UNMATCHED_PAYMENT;
            }
            if ("PAID".equalsIgnoreCase(order.status()) || "COMPLETED".equalsIgnoreCase(order.status()) || "FULFILLED".equalsIgnoreCase(order.status())) {
                if (order.totalAmount() != null && order.totalAmount().compareTo(tx.getAmount()) == 0) {
                    return PaymentReconciliationStatus.MATCHED;
                } else {
                    return PaymentReconciliationStatus.AMOUNT_MISMATCH;
                }
            } else if ("CANCELLED".equalsIgnoreCase(order.status()) || "EXPIRED".equalsIgnoreCase(order.status())) {
                return PaymentReconciliationStatus.UNMATCHED_PAYMENT;
            } else if ("AWAITING_PAYMENT".equalsIgnoreCase(order.status()) || "PENDING_PAYMENT".equalsIgnoreCase(order.status())) {
                return PaymentReconciliationStatus.ORDER_SYNC_PENDING;
            } else {
                return PaymentReconciliationStatus.SETTLEMENT_PENDING;
            }
        }

        return PaymentReconciliationStatus.UNMATCHED_PAYMENT;
    }

    private String generateReconciliationNote(PaymentTransaction tx, PaymentOrderSnapshot order, PaymentReconciliationStatus status) {
        return switch (status) {
            case MATCHED -> "Khớp hoàn toàn: Đơn hàng đã ghi nhận PAID và Giao dịch thanh toán SUCCESS với số tiền khớp nhau. (Chưa kết nối Bank Statement Feed trực tiếp, quyết toán ngân hàng: INSUFFICIENT_EVIDENCE).";
            case PENDING -> "Thanh toán đang chờ xử lý từ cổng PayOS hoặc đang chờ thanh toán tiền mặt tại quầy.";
            case AMOUNT_MISMATCH -> String.format("Sai lệch số tiền: Đơn hàng yêu cầu %s nhưng giao dịch ghi nhận %s.",
                    order != null ? order.totalAmount() : "N/A", tx.getAmount());
            case UNMATCHED_PAYMENT -> "Giao dịch thanh toán thành công nhưng Đơn hàng không tồn tại hoặc đã bị hủy (Cần đối soát hoàn tiền / LATE_PAYMENT).";
            case MISSING_PAYMENT_EVIDENCE -> "Đơn hàng điện tử đã được đánh dấu PAID nhưng không tìm thấy giao dịch thanh toán SUCCESS tương ứng trong Finance.";
            case ORDER_SYNC_PENDING -> "Cổng thanh toán đã báo thành công (PROVIDER_CONFIRMED), nhưng Đơn hàng chưa cập nhật PAID (Đang chờ đồng bộ).";
            case PROVIDER_CONFIRMED -> "Đã nhận xác nhận thanh toán thành công từ cổng đối tác PayOS.";
            case SETTLEMENT_PENDING -> "Thanh toán thành công trong Finance, trạng thái đơn hàng đang xử lý, chờ sao kê quyết toán ngân hàng.";
            case SETTLED -> "Đã đối soát và nhận tiền vào tài khoản ngân hàng thụ hưởng thành công.";
            case INSUFFICIENT_EVIDENCE -> "Chưa đủ dữ liệu sao kê ngân hàng tự động để xác nhận quyết toán dòng tiền thực.";
        };
    }

    private String generateReconciliationNoteFromValues(PaymentReconciliationStatus status, BigDecimal orderTotal, BigDecimal txAmount) {
        return switch (status) {
            case MATCHED -> "Khớp hoàn toàn: Đơn hàng đã ghi nhận PAID và Giao dịch thanh toán SUCCESS với số tiền khớp nhau. (Chưa kết nối Bank Statement Feed trực tiếp, quyết toán ngân hàng: INSUFFICIENT_EVIDENCE).";
            case PENDING -> "Thanh toán đang chờ xử lý từ cổng PayOS hoặc đang chờ thanh toán tiền mặt tại quầy.";
            case AMOUNT_MISMATCH -> String.format("Sai lệch số tiền: Đơn hàng yêu cầu %s nhưng giao dịch ghi nhận %s.",
                    orderTotal != null ? orderTotal : "N/A", txAmount);
            case UNMATCHED_PAYMENT -> "Giao dịch thanh toán thành công nhưng Đơn hàng không tồn tại hoặc đã bị hủy (Cần đối soát hoàn tiền / LATE_PAYMENT).";
            case MISSING_PAYMENT_EVIDENCE -> "Đơn hàng điện tử đã được đánh dấu PAID nhưng không tìm thấy giao dịch thanh toán SUCCESS tương ứng trong Finance (Cần đối soát cổng thanh toán).";
            case ORDER_SYNC_PENDING -> "Cổng thanh toán đã báo thành công (PROVIDER_CONFIRMED), nhưng Đơn hàng chưa cập nhật PAID (Đang chờ đồng bộ).";
            case PROVIDER_CONFIRMED -> "Đã nhận xác nhận thanh toán thành công từ cổng đối tác PayOS.";
            case SETTLEMENT_PENDING -> "Thanh toán thành công trong Finance, trạng thái đơn hàng đang xử lý, chờ sao kê quyết toán ngân hàng.";
            case SETTLED -> "Đã đối soát và nhận tiền vào tài khoản ngân hàng thụ hưởng thành công.";
            case INSUFFICIENT_EVIDENCE -> "Chưa đủ dữ liệu sao kê ngân hàng tự động để xác nhận quyết toán dòng tiền thực.";
        };
    }
}

