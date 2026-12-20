package com.posadvance.platform.finance.internal.service;

import com.posadvance.platform.authorization.api.AuthorizationApi;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.finance.api.FinancePermissions;
import com.posadvance.platform.finance.internal.dto.PaymentSearchRequest;
import com.posadvance.platform.finance.internal.dto.PaymentSearchResponse;
import com.posadvance.platform.finance.internal.entity.PaymentTransaction;
import com.posadvance.platform.finance.internal.repository.PaymentTransactionRepository;
import com.posadvance.platform.finance.internal.repository.PaymentTransactionSpecifications;
import com.posadvance.platform.merchant.api.dto.StoreQueryDto;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.LinkedHashSet;
import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class PaymentSearchService {
    private final CurrentActorContextProvider actors;
    private final MerchantQueryApi merchants;
    private final AuthorizationApi authorization;
    private final PaymentTransactionRepository payments;

    @Transactional(readOnly=true)
    public Page<PaymentSearchResponse> search(PaymentSearchRequest request) {
        return searchAuthorized(request, FinancePermissions.PAYMENT_DIRECTORY).map(PaymentSearchResponse::from);
    }

    @Transactional(readOnly = true)
    Page<PaymentTransaction> searchForReconciliation(PaymentSearchRequest request) {
        return searchAuthorized(request, FinancePermissions.PAYMENT_RECONCILIATION);
    }

    private Page<PaymentTransaction> searchAuthorized(PaymentSearchRequest request, String permission) {
        var pageable=request.pageable(); var range=request.range();
        var paymentId=request.paymentUuid(); var providerCode=request.providerCode();
        CurrentActorContext actor=actors.current();
        if(actor==null || blank(actor.merchantId()) || blank(actor.membershipId()) || blank(actor.keycloakUserId()))
            throw new BusinessException("Authenticated merchant membership is required",HttpStatus.UNAUTHORIZED);
        if(!allowed(actor,permission)) throw denied();
        List<StoreQueryDto> owned=merchants.findStoresByMerchantId(actor.merchantId());
        if(owned==null) throw new IllegalStateException("Merchant store query unavailable");
        var scope=new LinkedHashSet<String>();
        for(StoreQueryDto store:owned) {
            if(store==null || !actor.merchantId().equals(store.merchantId()) || blank(store.storeId())) continue;
            // A directory permission grants an action, never all Stores of a Merchant.
            if("ACTIVE".equalsIgnoreCase(store.status()) && storeAllowed(actor,store.storeId())) scope.add(store.storeId());
        }
        String requested=PaymentSearchRequest.text(request.getStoreId());
        if(requested!=null) {
            if(!scope.contains(requested)) throw denied();
            scope.retainAll(List.of(requested));
        }
        if(scope.isEmpty()) throw denied();
        log.info("PaymentSearch merchantId={}, selectedStoreId={}, authorizedStoreCount={}",actor.merchantId(),requested,scope.size());
        return payments.findAll(PaymentTransactionSpecifications.search(List.copyOf(scope),
                PaymentSearchRequest.filter(request.getStatus()),PaymentSearchRequest.filter(request.getPaymentMethod()),
                range.from(),range.to(),request.getSearch(),request.getOrderId(),paymentId,providerCode,range.toExclusive()),pageable);
    }
    private boolean allowed(CurrentActorContext actor,String permission) {
        String store = actor.storeId();
        var decision = (store != null && !store.isBlank())
                ? authorization.authorize(permission, "STORE", store, actor.merchantId(), store)
                : authorization.checkPermission(actor.merchantId(),actor.keycloakUserId(),permission);
        if (decision != null && !decision.allowed() && "OPERATIONAL_SHIFT_REQUIRED".equals(decision.reason())) {
            throw new BusinessException("OPERATIONAL_SHIFT_REQUIRED", HttpStatus.FORBIDDEN);
        }
        return decision!=null && decision.allowed() && actor.merchantId().equals(decision.merchantId())
                && actor.membershipId().equals(decision.membershipId());
    }
    private boolean storeAllowed(CurrentActorContext actor,String store) {
        var decision=authorization.checkStoreAccess(actor.keycloakUserId(),store);
        return decision!=null && decision.allowed() && actor.merchantId().equals(decision.merchantId())
                && actor.membershipId().equals(decision.membershipId());
    }
    private static boolean blank(String s) { return s==null || s.isBlank(); }
    private static BusinessException denied() { return new BusinessException("Finance payment access denied",HttpStatus.FORBIDDEN); }
}
