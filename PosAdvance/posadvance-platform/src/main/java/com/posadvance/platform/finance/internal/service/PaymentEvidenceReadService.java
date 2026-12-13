package com.posadvance.platform.finance.internal.service;
import com.posadvance.platform.finance.api.query.PaymentEvidenceReadApi;
import com.posadvance.platform.finance.internal.dto.PaymentSearchRequest;
import com.posadvance.platform.finance.internal.repository.PaymentTransactionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;
@Service @RequiredArgsConstructor
public class PaymentEvidenceReadService implements PaymentEvidenceReadApi {
    private final PaymentSearchService search;
    private final PaymentTransactionRepository payments;
    @Override @Transactional(readOnly=true)
    public List<Evidence> forOrders(String storeId,Collection<String> ids) {
        if(storeId==null||storeId.isBlank()||ids==null||ids.size()>100||ids.stream().anyMatch(Objects::isNull))throw new IllegalArgumentException("Store and <=100 Order IDs required");
        var scope=new PaymentSearchRequest();scope.setStoreId(storeId);scope.setSize(1);
        search.search(scope); // Existing authoritative Merchant Store and Finance read/Staff assignment policy.
        if(ids.isEmpty())return List.of();
        return payments.findByOrderIdIn(ids).stream().filter(p->storeId.equals(p.getStoreId())&&ids.contains(p.getOrderId()))
                .map(p->new Evidence(p.getId(),p.getOrderId(),p.getStoreId(),p.getAmount()==null?null:p.getAmount().toPlainString(),p.getPaymentMethod(),p.getStatus(),p.getCreatedAt()==null?null:p.getCreatedAt().toInstant())).toList();
    }
}
