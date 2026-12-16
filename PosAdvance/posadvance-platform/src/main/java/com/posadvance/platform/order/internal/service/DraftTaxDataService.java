package com.posadvance.platform.order.internal.service;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.posadvance.platform.accounting.api.tax.*;
import com.posadvance.platform.authorization.api.AuthorizationApi;
import com.posadvance.platform.common.context.*;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.finance.api.query.PaymentEvidenceReadApi;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;
import com.posadvance.platform.order.internal.dto.response.DraftTaxDataResponse;
import com.posadvance.platform.order.internal.entity.Order;
import com.posadvance.platform.order.internal.repository.OrderRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;

@Service @RequiredArgsConstructor
public class DraftTaxDataService {
    private final CurrentActorContextProvider actors;
    private final AuthorizationApi authorization;
    private final MerchantQueryApi merchants;
    private final OrderRepository orders;
    private final PaymentEvidenceReadApi payments;
    private final TaxProfileEvidenceApi profiles;
    private final ObjectMapper mapper;
    public record Request(String storeId,LocalDateTime from,LocalDateTime to,int page,int size) {}
    public record Export(String filename,String csv,int exportedRows,long totalRows) {}
    @Transactional(readOnly=true)
    public Page<DraftTaxDataResponse> read(Request r) {
        var actor=actors.current();if(actor==null||actor.merchantId()==null||actor.membershipId()==null||actor.keycloakUserId()==null)throw denied();
        if(r==null||r.storeId()==null||!merchants.isStoreActive(actor.merchantId(),r.storeId()))throw denied();
        var d=authorization.authorize(TaxPermissions.TAX_REPORT,"STORE",r.storeId(),actor.merchantId(),r.storeId());
        if(d==null||!d.allowed()||!actor.merchantId().equals(d.merchantId())||!actor.membershipId().equals(d.membershipId())){
            if(d!=null&&"OPERATIONAL_SHIFT_REQUIRED".equals(d.reason()))throw new BusinessException("OPERATIONAL_SHIFT_REQUIRED",HttpStatus.FORBIDDEN);
            throw denied();
        }
        var access=authorization.checkStoreAccess(actor.keycloakUserId(),r.storeId());
        if(access==null||!access.allowed()||!actor.merchantId().equals(access.merchantId())||!actor.membershipId().equals(access.membershipId()))throw denied();
        if(r.from()==null||r.to()==null||!r.from().isBefore(r.to())||Duration.between(r.from(),r.to()).compareTo(Duration.ofDays(366))>0||r.page()<0||r.size()<1||r.size()>100)throw new BusinessException("Require Order-created window [from,to), <=366 days, page>=0, size1..100",HttpStatus.BAD_REQUEST);
        Specification<Order> spec=(root,q,cb)->cb.and(cb.equal(root.get("merchantId"),actor.merchantId()),cb.equal(root.get("storeId"),r.storeId()),cb.greaterThanOrEqualTo(root.get("createdAt"),r.from()),cb.lessThan(root.get("createdAt"),r.to()));
        var page=orders.findAll(spec,PageRequest.of(r.page(),r.size(),Sort.by("createdAt").descending().and(Sort.by("id").descending())));
        var paymentRows=payments.forOrders(r.storeId(),page.map(o->o.getId().toString()).getContent());
        return page.map(o->{
            if(!actor.merchantId().equals(o.getMerchantId())||!r.storeId().equals(o.getStoreId()))throw denied();
            var ps=paymentRows.stream().filter(p->o.getId().toString().equals(p.orderId())&&o.getStoreId().equals(p.storeId())).toList();
            return map(o,ps);
        });
    }
    private DraftTaxDataResponse map(Order o,List<PaymentEvidenceReadApi.Evidence> ps) {
        var missing=new ArrayList<String>();
        var profile=profiles.findVersion(o.getTaxpayerProfileVersion()).filter(p->o.getMerchantId().equals(p.merchantId())&&Objects.equals(o.getTaxpayerProfileVersion(),p.versionId())).orElse(null);
        if(profile==null)missing.add("IMMUTABLE_TAXPAYER_PROFILE_MISSING");
        else if(!((profile.taxpayerType()==TaxpayerType.ENTERPRISE&&profile.calculationMethod()==TaxCalculationMethod.CREDIT_METHOD)||
                (profile.taxpayerType()==TaxpayerType.HOUSEHOLD_BUSINESS&&profile.calculationMethod()==TaxCalculationMethod.DIRECT_METHOD&&profile.directTaxBasis()==DirectTaxBasis.TURNOVER)))throw new BusinessException("Unsupported fiscal classification; legal review required",HttpStatus.UNPROCESSABLE_ENTITY);
        if(o.getTaxPointAt()==null)missing.add("TAX_POINT_AND_FILING_PERIOD_UNVERIFIED");
        if(o.getCurrencyCode()==null)missing.add("CURRENCY_MISSING");
        boolean snapshot=false;
        if(o.getTaxQuoteSnapshot()!=null)try{var json=mapper.readTree(o.getTaxQuoteSnapshot());snapshot=json!=null&&json.isObject()&&o.getId().toString().equals(json.path("orderId").asText())&&o.getMerchantId().equals(json.path("merchantId").asText())&&o.getStoreId().equals(json.path("storeId").asText())&&Objects.equals(o.getTaxpayerProfileVersion(),json.path("taxpayerProfileVersion").asText(null));}catch(com.fasterxml.jackson.core.JsonProcessingException ex){missing.add("INVALID_TAX_SNAPSHOT");}
        boolean calculated=snapshot&&"CALCULATED".equals(o.getTaxCalculationStatus());
        if(!calculated)missing.add("CALCULATED_TAX_SNAPSHOT_MISSING_OR_INCONSISTENT");
        if(o.getTaxPolicyVersion()==null)missing.add("TAX_POLICY_VERSION_MISSING");
        if(ps.isEmpty())missing.add("PAYMENT_RECORD_MISSING_NOT_CONFIRMED_UNPAID");
        if(ps.stream().anyMatch(p->!"SUCCESS".equals(p.status())))missing.add("PAYMENT_OUTCOME_REQUIRES_RECONCILIATION");
        var successful=ps.stream().filter(p->"SUCCESS".equals(p.status())).toList();
        if(successful.size()!=1||o.getTotalAmount()==null||successful.getFirst().amount()==null||new BigDecimal(successful.getFirst().amount()).compareTo(o.getTotalAmount())!=0)missing.add("SINGLE_SUCCESS_AMOUNT_NOT_RECONCILED");
        missing.addAll(List.of("APPROVAL_AND_LEGAL_RULE_EVIDENCE_NOT_VERIFIED","INVOICE_AND_ADJUSTMENTS_NOT_VERIFIED","ACCOUNTING_AND_BANK_SETTLEMENT_NOT_VERIFIED"));
        boolean credit=profile!=null&&profile.calculationMethod()==TaxCalculationMethod.CREDIT_METHOD&&"CREDIT_METHOD".equals(o.getTaxCalculationMethod());
        if(profile!=null&&!profile.calculationMethod().name().equals(o.getTaxCalculationMethod()))missing.add("PROFILE_METHOD_SNAPSHOT_MISMATCH");
        if(profile!=null&&profile.calculationMethod()==TaxCalculationMethod.DIRECT_METHOD)missing.add("SELLER_TURNOVER_LIABILITIES_NOT_SNAPSHOTTED");
        var items=o.getItems()==null?List.<com.posadvance.platform.order.internal.entity.OrderItem>of():o.getItems();
        if(items.isEmpty()||items.stream().anyMatch(i->i.getTaxCategory()==null||i.getTaxRuleId()==null||i.getTaxRuleVersion()==null))missing.add("LINE_CATEGORY_OR_RULE_VERSION_MISSING");
        var lines=items.stream().map(i->new DraftTaxDataResponse.Line(i.getId(),i.getMerchantProductId(),i.getProductName(),decimal(i.getQuantity()),decimal(i.getUnitPrice()),decimal(i.getLineTotal()),i.getTaxCategory(),i.getTaxRuleId(),i.getTaxRuleVersion(),i.getLegalReference(),calculated?decimal(i.getTaxableBase()):null,calculated&&credit?decimal(i.getVatAmount()):null)).toList();
        return new DraftTaxDataResponse(o.getId(),o.getOrderCode(),o.getMerchantId(),o.getStoreId(),o.getCreatedAt(),o.getStatus()==null?null:o.getStatus().name(),o.getCurrencyCode(),decimal(o.getTotalAmount()),o.getTaxCalculationStatus(),o.getTaxpayerProfileVersion(),profile==null?null:profile.taxpayerId(),profile==null?null:profile.taxCode(),profile==null?null:profile.taxpayerType().name(),o.getTaxCalculationMethod(),o.getTaxPolicyVersion(),o.getTaxPointAt(),calculated&&credit?decimal(o.getTotalVatAmount()):null,null,null,lines,ps,List.copyOf(missing),false);
    }
    @Transactional(readOnly=true)
    public Export export(Request r){var page=read(r);var csv=new StringBuilder("DRAFT_NOT_FILING_READY,orderId,storeId,profileVersion,taxpayerId,method,orderCreatedAt,taxPointAt,currency,customerPayable,recordedEnterpriseVat,missingEvidence\r\n");
        for(var row:page)csv.append("DRAFT_NOT_FILING_READY,").append(cell(row.orderId().toString())).append(',').append(cell(row.storeId())).append(',').append(cell(row.profileVersion())).append(',').append(cell(row.taxpayerId())).append(',').append(cell(row.calculationMethod())).append(',').append(cell(String.valueOf(row.orderCreatedAt()))).append(',').append(cell(row.taxPointAt()==null?null:row.taxPointAt().toString())).append(',').append(cell(row.currencyCode())).append(',').append(cell(row.customerPayable())).append(',').append(cell(row.recordedEnterpriseVat())).append(',').append(cell(String.join(";",row.missingEvidence()))).append("\r\n");
        return new Export("DRAFT-tax-evidence-page-"+r.page()+".csv",csv.toString(),page.getNumberOfElements(),page.getTotalElements());}
    private static String decimal(BigDecimal v){return v==null?null:v.toPlainString();}
    private static String cell(String v){String s=v==null?"":v;String lead=s.stripLeading();if(!lead.isEmpty()&&"=+-@".indexOf(lead.charAt(0))>=0)s="'"+s;return "\""+s.replace("\"","\"\"")+"\"";}
    private static BusinessException denied(){return new BusinessException("Draft Tax evidence access denied",HttpStatus.FORBIDDEN);}
}
