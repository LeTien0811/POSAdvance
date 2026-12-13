package com.posadvance.platform.finance.internal.service;

import com.posadvance.platform.finance.internal.entity.PaymentTransaction;
import com.posadvance.platform.finance.internal.repository.PaymentTransactionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;

@Service
@RequiredArgsConstructor
public class SettlementService {

    private final PaymentTransactionRepository paymentTransactionRepository;
    private final PaymentSearchService paymentSearch;

    @Transactional(readOnly = true)
    public Map<String, Object> getOverview(String storeID) {
        requireStoreScope(storeID);
        LocalDate sevenDaysAgo = LocalDate.now().minusDays(6);
        Timestamp startDate = Timestamp.valueOf(sevenDaysAgo.atStartOfDay());

        // KPI
        BigDecimal totalIn = paymentTransactionRepository.sumSuccessfulAmountByStoreIdSince(
                storeID, Timestamp.valueOf(LocalDate.of(2000, 1, 1).atStartOfDay()));
        if (totalIn == null) {
            totalIn = BigDecimal.ZERO;
        }

        Map<String, Object> kpi = new HashMap<>();
        kpi.put("totalIn", totalIn);
        kpi.put("netProfit", null);
        kpi.put("pendingSettlement", null);
        kpi.put("settlementEvidenceStatus", "NOT_VERIFIED");

        // Line Chart (Income by day for last 7 days)
        List<Map<String, Object>> dailyData = paymentTransactionRepository.getIncomeByDay(storeID, startDate);
        List<String> labels = new ArrayList<>();
        List<BigDecimal> data = new ArrayList<>();

        Map<String, BigDecimal> dailyMap = new HashMap<>();
        if (dailyData != null) {
            for (Map<String, Object> row : dailyData) {
                Object dateObj = row.get("date");
                Object totalObj = row.get("total");
                if (dateObj != null && totalObj != null) {
                    dailyMap.put(dateObj.toString(), new BigDecimal(totalObj.toString()));
                }
            }
        }

        DateTimeFormatter formatter = DateTimeFormatter.ofPattern("dd/MM");
        for (int i = 0; i <= 6; i++) {
            LocalDate d = sevenDaysAgo.plusDays(i);
            labels.add(d.format(formatter));
            BigDecimal amount = dailyMap.getOrDefault(d.toString(), BigDecimal.ZERO);
            data.add(amount);
        }

        Map<String, Object> lineChartData = Map.of(
                "labels", labels,
                "datasets", List.of(Map.of("label", "Thu", "data", data))
        );

        // Doughnut Chart (Income by Payment Method)
        List<Map<String, Object>> methodData = paymentTransactionRepository.getIncomeByPaymentMethod(storeID);
        List<String> methodLabels = new ArrayList<>();
        List<BigDecimal> methodTotals = new ArrayList<>();

        if (methodData != null) {
            for (Map<String, Object> row : methodData) {
                Object methodObj = row.get("method");
                String method = methodObj != null ? methodObj.toString() : "Khác";
                Object totalObj = row.get("total");
                BigDecimal total = totalObj != null ? new BigDecimal(totalObj.toString()) : BigDecimal.ZERO;
                methodLabels.add(method);
                methodTotals.add(total);
            }
        }

        if (methodLabels.isEmpty()) {
            methodLabels.add("Chưa có");
            methodTotals.add(BigDecimal.ZERO);
        }

        Map<String, Object> doughnutChartData = Map.of(
                "labels", methodLabels,
                "datasets", List.of(Map.of("data", methodTotals))
        );

        Map<String, Object> chart = Map.of(
                "lineChartData", lineChartData,
                "doughnutChartData", doughnutChartData
        );

        return Map.of("kpi", kpi, "chart", chart);
    }

    @Transactional(readOnly = true)
    public Page<Map<String, Object>> getLedgerHistory(String storeID, int page, int size) {
        return getLedgerHistory(storeID,page,size,null,null);
    }

    @Transactional(readOnly = true)
    public Page<Map<String, Object>> getLedgerHistory(String storeID, int page, int size, String search, String method) {
        if (storeID == null || storeID.isBlank()) throw new com.posadvance.platform.common.exception.BusinessException(
                "Store phải được chọn rõ ràng",org.springframework.http.HttpStatus.BAD_REQUEST);
        var request = new com.posadvance.platform.finance.internal.dto.PaymentSearchRequest();
        request.setStoreId(storeID); request.setPage(page); request.setSize(size); request.setSearch(search); request.setPaymentMethod(method);
        var transactions = paymentSearch.search(request);

        return transactions.map(t -> {
            Map<String, Object> map = new HashMap<>();
            map.put("id", t.id());
            map.put("timestamp", t.createdAt().toString());
            map.put("refNo", t.payosOrderCode() != null ? t.payosOrderCode().toString() : t.orderId());
            map.put("description", "Đơn hàng " + t.orderId());
            map.put("creditAmount", t.amount());
            map.put("debitAmount", BigDecimal.ZERO);
            map.put("paymentMethod", t.paymentMethod());
            map.put("status", t.status());
            return map;
        });
    }
    private void requireStoreScope(String storeID) {
        if (storeID == null || storeID.isBlank()) throw new com.posadvance.platform.common.exception.BusinessException(
                "Store phải được chọn rõ ràng",org.springframework.http.HttpStatus.BAD_REQUEST);
        var request = new com.posadvance.platform.finance.internal.dto.PaymentSearchRequest();
        request.setStoreId(storeID); request.setSize(1);
        paymentSearch.search(request); // Existing trusted actor/tenant/finance permission/Store scope contract.
    }
}
