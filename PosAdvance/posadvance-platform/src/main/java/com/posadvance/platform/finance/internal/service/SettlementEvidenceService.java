package com.posadvance.platform.finance.internal.service;

import com.posadvance.platform.authorization.api.AuthorizationApi;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.finance.api.FinancePermissions;
import com.posadvance.platform.finance.api.query.PaymentOrderLookup;
import com.posadvance.platform.finance.api.query.PaymentOrderSnapshot;
import com.posadvance.platform.finance.api.query.PaymentAllocationSnapshot;
import com.posadvance.platform.finance.internal.entity.PaymentTransaction;
import com.posadvance.platform.finance.internal.dto.*;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.Set;
import java.util.List;
import java.util.Objects;
import java.math.BigDecimal;

@Service
@RequiredArgsConstructor
public class SettlementEvidenceService {
    private final CurrentActorContextProvider actors;
    private final AuthorizationApi authorization;
    private final PaymentSearchService search;
    private final PaymentOrderLookup orders;
    @Transactional(readOnly = true)
    public Export export(PaymentSearchRequest request) {
        var actor = actors.current();
        if (actor == null || actor.merchantId() == null || actor.keycloakUserId() == null)
            throw new BusinessException("Authenticated actor required",HttpStatus.UNAUTHORIZED);
        var permission = authorization.checkPermission(actor.merchantId(),actor.keycloakUserId(),FinancePermissions.PAYMENT_RECONCILIATION);
        if (permission != null && !permission.allowed() && "OPERATIONAL_SHIFT_REQUIRED".equals(permission.reason()))
            throw new BusinessException("OPERATIONAL_SHIFT_REQUIRED", HttpStatus.FORBIDDEN);
        if (permission == null || !permission.allowed()) throw new BusinessException("Export access denied",HttpStatus.FORBIDDEN);
        var page = read(request);
        var csv = new StringBuilder("paymentId,storeId,orderId,amount,paymentStatus,matchStatus,bankSettlementStatus,comparisonBasis,expectedPaymentAmount,difference,orderAllocationTotal,allocatedDebtAmount\r\n");
        for (var row : page) csv.append(cell(row.paymentId().toString())).append(',').append(cell(row.storeId())).append(',')
                .append(cell(row.orderId())).append(',').append(cell(row.amount())).append(',').append(cell(row.paymentStatus())).append(',')
                .append(cell(row.matchStatus())).append(',').append(cell(row.bankSettlementStatus())).append(',')
                .append(cell(row.comparisonBasis())).append(',').append(cell(row.expectedPaymentAmount())).append(',')
                .append(cell(row.difference())).append(',').append(cell(row.orderAllocationTotal())).append(',')
                .append(cell(row.allocatedDebtAmount())).append("\r\n");
        return new Export("doi-soat-trang-"+request.getPage()+".csv",csv.toString(),page.getNumberOfElements(),page.getTotalElements());
    }
    public record Export(String filename,String csv,int exportedRows,long totalRows) {}
    private static String cell(String value) {
        String text = value == null ? "" : value;
        String trimmed=text.stripLeading();if(!trimmed.isEmpty()&&"=+-@".indexOf(trimmed.charAt(0))>=0)text="'"+text;
        return "\""+text.replace("\"","\"\"")+"\"";
    }
    @Transactional(readOnly = true)
    public Page<SettlementEvidenceResponse> read(PaymentSearchRequest request) {
        var actor = actors.current();
        if (actor == null || actor.merchantId() == null || actor.keycloakUserId() == null || actor.membershipId() == null)
            throw new BusinessException("Authenticated actor required",HttpStatus.UNAUTHORIZED);
        var decision = authorization.checkPermission(actor.merchantId(),actor.keycloakUserId(),FinancePermissions.PAYMENT_RECONCILIATION);
        if (decision != null && !decision.allowed() && "OPERATIONAL_SHIFT_REQUIRED".equals(decision.reason()))
            throw new BusinessException("OPERATIONAL_SHIFT_REQUIRED", HttpStatus.FORBIDDEN);
        if (decision == null || !decision.allowed()) throw new BusinessException("Reconciliation access denied",HttpStatus.FORBIDDEN);
        var page = search.searchForReconciliation(request); // Same authoritative Store scope; reconciliation is the business permission.
        if (page.isEmpty()) return new PageImpl<>(List.of(),page.getPageable(),page.getTotalElements());
        var orderIds=page.getContent().stream().map(PaymentTransaction::getOrderId).filter(Objects::nonNull).distinct().toList();
        var storeIds=page.getContent().stream().map(PaymentTransaction::getStoreId).filter(Objects::nonNull).distinct().toList();
        var evidence = orders.findForStores(orderIds,storeIds);
        var allocations = orders.findAllocationsForReconciliation(orderIds,storeIds,actor.merchantId());
        return page.map(p -> {
            var order = evidence.get(p.getOrderId());
            if (order != null && (!actor.merchantId().equals(order.merchantId()) || !Objects.equals(p.getStoreId(),order.storeId()))) order = null;
            var result=compare(p,order,order==null?List.of():allocations.getOrDefault(order.orderId(),List.of()));
            return new SettlementEvidenceResponse(p.getId(),p.getStoreId(),order==null?null:order.orderId(),order==null?null:order.orderCode(),
                    amount(p.getAmount()),order==null?null:amount(order.totalAmount()),amount(result.difference()),
                    p.getPaymentMethod(),p.getStatus(),order==null?null:order.status(),p.getCreatedAt(),result.status(),
                    "CASH".equalsIgnoreCase(p.getPaymentMethod()) ? "NOT_APPLICABLE_CASH" : "PENDING_RECONCILIATION",
                    "Chỉ đối chiếu đơn và giao dịch. Chưa có sao kê ngân hàng xác thực; thanh toán thành công không chứng minh đã quyết toán ngân hàng.",
                    result.basis(),amount(result.expected()),amount(result.allocationTotal()),amount(result.debt()));
        });
    }

    record Comparison(String status,String basis,BigDecimal expected,BigDecimal difference,
                      BigDecimal allocationTotal,BigDecimal debt) {}

    static Comparison compare(PaymentTransaction p, PaymentOrderSnapshot order,List<PaymentAllocationSnapshot> rows) {
        if (order==null) return new Comparison("MISSING_ORDER_EVIDENCE","NONE",null,null,null,null);
        boolean success="SUCCESS".equalsIgnoreCase(p.getStatus());
        if (p.getAllocationId()==null && rows.isEmpty()) {
            // Preserve legacy single-receipt comparison when no checkout allocation exists.
            return result(p,order,order.totalAmount(),"ORDER_TOTAL",null,null,success);
        }
        var validRows=rows.stream().allMatch(a->Objects.equals(order.orderId(),a.orderId())
                && Objects.equals(order.merchantId(),a.merchantId()) && Objects.equals(order.storeId(),a.storeId())
                && a.amount()!=null && a.amount().signum()>0 && a.paymentMethod()!=null);
        var allocation=p.getAllocationId()==null || !validRows?null:rows.stream()
                .filter(a->p.getAllocationId().toString().equals(a.allocationId())
                        && !"DEBT".equalsIgnoreCase(a.paymentMethod())
                        && a.paymentMethod().equalsIgnoreCase(p.getPaymentMethod()))
                .findFirst().orElse(null);
        if (allocation==null) return new Comparison(success?"MISSING_ALLOCATION_EVIDENCE":"PAYMENT_OUTCOME_UNRESOLVED",
                "NONE",null,null,null,null);
        var total=rows.stream().map(PaymentAllocationSnapshot::amount).reduce(BigDecimal.ZERO,BigDecimal::add);
        var debt=rows.stream().filter(a->"DEBT".equalsIgnoreCase(a.paymentMethod())).map(PaymentAllocationSnapshot::amount)
                .reduce(BigDecimal.ZERO,BigDecimal::add);
        if (success && order.totalAmount()!=null && total.compareTo(order.totalAmount())!=0) {
            var delta=p.getAmount()==null?null:p.getAmount().subtract(allocation.amount());
            return new Comparison("ALLOCATION_TOTAL_MISMATCH","CHECKOUT_ALLOCATION",allocation.amount(),delta,total,debt);
        }
        return result(p,order,allocation.amount(),"CHECKOUT_ALLOCATION",total,debt,success);
    }

    private static Comparison result(PaymentTransaction p,PaymentOrderSnapshot order,BigDecimal expected,String basis,
                                     BigDecimal total,BigDecimal debt,boolean success) {
        var delta=expected==null || p.getAmount()==null ? null : p.getAmount().subtract(expected);
        String status=!success?"PAYMENT_OUTCOME_UNRESOLVED":delta==null || order.totalAmount()==null?"MISSING_AMOUNT_EVIDENCE":
                delta.signum()!=0?"AMOUNT_MISMATCH":order.status()!=null && Set.of("PAID","COMPLETED","FULFILLED").contains(order.status())
                        ?"MATCHED_PAYMENT_ORDER":"ORDER_NOT_FINAL";
        return new Comparison(status,basis,expected,delta,total,debt);
    }
    private static String amount(BigDecimal value) { return value==null?null:value.toPlainString(); }
}
