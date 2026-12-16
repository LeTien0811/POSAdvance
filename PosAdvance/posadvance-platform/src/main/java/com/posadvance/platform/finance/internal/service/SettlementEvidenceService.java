package com.posadvance.platform.finance.internal.service;

import com.posadvance.platform.authorization.api.AuthorizationApi;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.finance.api.FinancePermissions;
import com.posadvance.platform.finance.api.query.PaymentOrderLookup;
import com.posadvance.platform.finance.internal.dto.*;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.Set;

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
        var csv = new StringBuilder("paymentId,storeId,orderId,amount,paymentStatus,matchStatus,bankSettlementStatus\r\n");
        for (var row : page) csv.append(cell(row.paymentId().toString())).append(',').append(cell(row.storeId())).append(',')
                .append(cell(row.orderId())).append(',').append(cell(row.amount())).append(',').append(cell(row.paymentStatus())).append(',')
                .append(cell(row.matchStatus())).append(',').append(cell(row.bankSettlementStatus())).append("\r\n");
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
        var evidence = orders.findForStores(page.getContent().stream().map(PaymentSearchResponse::orderId).toList(),
                page.getContent().stream().map(PaymentSearchResponse::storeId).distinct().toList());
        return page.map(p -> {
            var order = evidence.get(p.orderId());
            if (order != null && (!actor.merchantId().equals(order.merchantId()) || !p.storeId().equals(order.storeId()))) order = null;
            var difference = order != null && order.totalAmount() != null && p.amount() != null ? p.amount().subtract(order.totalAmount()) : null;
            String status = order == null ? "MISSING_ORDER_EVIDENCE" :
                    !"SUCCESS".equalsIgnoreCase(p.status()) ? "PAYMENT_OUTCOME_UNRESOLVED" :
                    difference == null ? "MISSING_AMOUNT_EVIDENCE" : difference.signum() != 0 ? "AMOUNT_MISMATCH" :
                    order.status() != null && Set.of("PAID","COMPLETED","FULFILLED").contains(order.status()) ? "MATCHED_PAYMENT_ORDER" : "ORDER_NOT_FINAL";
            return new SettlementEvidenceResponse(p.id(),p.storeId(),order == null ? null : order.orderId(),order == null ? null : order.orderCode(),
                    p.amount() == null ? null : p.amount().toPlainString(),order == null || order.totalAmount() == null ? null : order.totalAmount().toPlainString(),
                    difference == null ? null : difference.toPlainString(),p.paymentMethod(),p.status(),order == null ? null : order.status(),p.createdAt(),status,
                    "CASH".equalsIgnoreCase(p.paymentMethod()) ? "NOT_APPLICABLE_CASH" : "PENDING_RECONCILIATION",
                    "Chỉ đối chiếu Order/Payment. Chưa có sao kê ngân hàng xác thực; Payment SUCCESS không chứng minh BANK_SETTLED.");
        });
    }
}
