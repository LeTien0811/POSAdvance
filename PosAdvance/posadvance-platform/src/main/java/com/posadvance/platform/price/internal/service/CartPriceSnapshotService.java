package com.posadvance.platform.price.internal.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.posadvance.platform.catalog.api.cart.CartPriceAuthorityApi;
import com.posadvance.platform.catalog.api.cart.CartPriceSnapshotApi;
import com.posadvance.platform.catalog.api.dto.PriceQuoteRequest;
import com.posadvance.platform.catalog.api.dto.PriceQuoteResponse;
import com.posadvance.platform.catalog.api.enums.PriceSource;
import com.posadvance.platform.catalog.api.price.PriceCalculationApi;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.price.internal.entity.CartLinePriceSnapshot;
import com.posadvance.platform.price.internal.repository.CartLinePriceSnapshotRepository;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.List;
import java.util.Objects;

@Service
public class CartPriceSnapshotService implements CartPriceSnapshotApi {
    private final CartLinePriceSnapshotRepository snapshots;
    private final ObjectProvider<CartPriceAuthorityApi> authorities;
    private final PricingTargetAccess access;
    private final PriceCalculationApi prices;
    private final org.springframework.beans.factory.ObjectProvider<com.posadvance.platform.product.api.ProductApi> productsProvider;

    /**
     * Lấy bean ProductApi thật do module sở hữu cung cấp.
     *
     * <p>BLOCKED_DECISION: contract này chưa có implementation đã chốt nguồn
     * dữ liệu/tenant scope, nên consumer chỉ giữ ObjectProvider để Spring
     * context khởi động được. Thiếu bean (hoặc có nhiều bean) thì dừng ngay
     * tại điểm dùng với lỗi 503 PRODUCT_PROVIDER_UNAVAILABLE: không trả dữ liệu giả, không bỏ qua
     * kiểm tra tenant/permission và không để NullPointerException che lỗi.
     * Khi module sở hữu có implementation thật, helper này tự nhận bean đó.</p>
     */
    private com.posadvance.platform.product.api.ProductApi products() {
        com.posadvance.platform.product.api.ProductApi provider = productsProvider == null ? null : productsProvider.getIfUnique();
        if (provider == null) {
            throw new BusinessException("PRODUCT_PROVIDER_UNAVAILABLE", HttpStatus.SERVICE_UNAVAILABLE);
        }
        return provider;
    }

    private final ObjectMapper mapper;
    private final com.posadvance.platform.price.internal.repository.CartLinePriceEvaluationRepository evaluations;
    private final PriceCalculationService evaluator;
    @org.springframework.beans.factory.annotation.Autowired
    public CartPriceSnapshotService(CartLinePriceSnapshotRepository snapshots,ObjectProvider<CartPriceAuthorityApi> authorities,
            PricingTargetAccess access,PriceCalculationApi prices,org.springframework.beans.factory.ObjectProvider<com.posadvance.platform.product.api.ProductApi> products,ObjectMapper mapper,
            com.posadvance.platform.price.internal.repository.CartLinePriceEvaluationRepository evaluations,PriceCalculationService evaluator){
        this.snapshots=snapshots;this.authorities=authorities;this.access=access;this.prices=prices;this.productsProvider=products;this.mapper=mapper;this.evaluations=evaluations;this.evaluator=evaluator;
    }
    /** Existing fixtures/consumers retain their constructor; new evaluation operations fail closed without their repository. */
    public CartPriceSnapshotService(CartLinePriceSnapshotRepository snapshots,ObjectProvider<CartPriceAuthorityApi> authorities,
            PricingTargetAccess access,PriceCalculationApi prices,org.springframework.beans.factory.ObjectProvider<com.posadvance.platform.product.api.ProductApi> products,ObjectMapper mapper){this(snapshots,authorities,access,prices,products,mapper,null,null);}


    @Override
    @Transactional(propagation=Propagation.MANDATORY)
    public Snapshot freeze(Line line) {
        authorize(line, CartPriceAuthorityApi.Operation.FREEZE);
        String unit = requireProduct(line);
        var existing = snapshots.findByMerchantIdAndStoreIdAndCartIdAndLineId(
                line.merchantId(), line.storeId(), line.cartId(), line.lineId());
        if (existing.isPresent()) return restore(existing.get(), line, unit);
        var quote = prices.calculatePrice(PriceQuoteRequest.builder().merchantId(line.merchantId())
                .storeId(line.storeId()).merchantProductId(line.productId()).quantity(line.quantity()).build());
        validateQuote(line, quote);
        try {
            var row = snapshots.saveAndFlush(new CartLinePriceSnapshot(line.merchantId(), line.storeId(),
                    line.cartId(), line.lineId(), line.productId(), unit, Instant.now(), mapper.writeValueAsString(quote)));
            return restore(row, line, unit);
        } catch (JsonProcessingException e) {
            throw error("CART_PRICE_SERIALIZATION_FAILED", HttpStatus.INTERNAL_SERVER_ERROR);
        }
    }

    @Override
    @Transactional(propagation=Propagation.MANDATORY)
    public Snapshot requireFrozen(Line line) {
        authorize(line, CartPriceAuthorityApi.Operation.READ);
        String unit = requireProduct(line);
        var row = snapshots.findByMerchantIdAndStoreIdAndCartIdAndLineId(
                line.merchantId(), line.storeId(), line.cartId(), line.lineId())
                .orElseThrow(() -> error("CART_PRICE_SNAPSHOT_MISSING", HttpStatus.CONFLICT));
        return restore(row, line, unit);
    }

    @Override @Transactional(propagation=Propagation.MANDATORY)
    public Evaluation evaluate(Line line,long revision){
        authorize(line,CartPriceAuthorityApi.Operation.READ,revision);String unit=requireProduct(line);
        if(evaluations==null || evaluator==null)throw error("CART_PRICE_EVALUATION_UNAVAILABLE",HttpStatus.SERVICE_UNAVAILABLE);
        var row=snapshotRow(line);var original=original(row,line,unit);
        var prior=evaluations.findBySnapshotIdAndQuantityRevision(row.getId(),revision);
        if(prior.isPresent())return evaluation(prior.get(),row,line,revision,unit,original);
        var quote=evaluator.reevaluateFrozen(original,line.quantity());validateQuote(line,quote);
        try{var saved=evaluations.saveAndFlush(new com.posadvance.platform.price.internal.entity.CartLinePriceEvaluation(row.getId(),revision,line.quantity(),mapper.writeValueAsString(quote),Instant.now()));return evaluation(saved,row,line,revision,unit,original);}
        catch(JsonProcessingException ex){throw error("CART_PRICE_SERIALIZATION_FAILED",HttpStatus.INTERNAL_SERVER_ERROR);}
    }
    @Override @Transactional(propagation=Propagation.MANDATORY)
    public Evaluation requireEvaluation(Line line,long revision){
        authorize(line,CartPriceAuthorityApi.Operation.READ,revision);String unit=requireProduct(line);
        if(evaluations==null)throw error("CART_PRICE_EVALUATION_UNAVAILABLE",HttpStatus.SERVICE_UNAVAILABLE);
        var row=snapshotRow(line);var original=original(row,line,unit);
        var value=evaluations.findBySnapshotIdAndQuantityRevision(row.getId(),revision).orElseThrow(()->error("CART_PRICE_EVALUATION_MISSING",HttpStatus.CONFLICT));
        return evaluation(value,row,line,revision,unit,original);
    }
    @Override @Transactional(propagation=Propagation.MANDATORY)
    public Evaluation requireCheckoutEvaluation(Line line,long revision){
        var stored=requireEvaluation(line,revision);
        if(evaluator==null)throw error("CART_PRICE_EVALUATION_UNAVAILABLE",HttpStatus.SERVICE_UNAVAILABLE);
        var row=snapshotRow(line);var current=evaluator.reevaluateFrozen(original(row,line,stored.unitCode()),line.quantity());
        validateQuote(line,current);
        var quote=stored.quote();
        if(!same(quote.getUnitPriceAfterDiscount(),current.getUnitPriceAfterDiscount()) || !same(quote.getLineTotal(),current.getLineTotal())
            || !mapper.valueToTree(quote.getAppliedPromotions()).equals(mapper.valueToTree(current.getAppliedPromotions())))
            throw error("CART_PROMOTION_EVIDENCE_STALE",HttpStatus.CONFLICT);
        return stored;
    }
    private CartLinePriceSnapshot snapshotRow(Line line){return snapshots.findByMerchantIdAndStoreIdAndCartIdAndLineId(line.merchantId(),line.storeId(),line.cartId(),line.lineId()).orElseThrow(()->error("CART_PRICE_SNAPSHOT_MISSING",HttpStatus.CONFLICT));}
    private PriceQuoteResponse original(CartLinePriceSnapshot row,Line line,String unit){
        try{var quote=mapper.readValue(row.getQuoteJson(),PriceQuoteResponse.class);if(quote==null || quote.getQuantity()==null)throw error("CART_PRICE_SNAPSHOT_CORRUPT",HttpStatus.CONFLICT);
            return restore(row,new Line(line.cartId(),line.lineId(),line.merchantId(),line.storeId(),line.productId(),quote.getQuantity(),line.cartVersion()),unit).quote();
        }catch(JsonProcessingException ex){throw error("CART_PRICE_SNAPSHOT_CORRUPT",HttpStatus.CONFLICT);}
    }
    private Evaluation evaluation(com.posadvance.platform.price.internal.entity.CartLinePriceEvaluation e,CartLinePriceSnapshot row,Line line,long revision,String unit,PriceQuoteResponse original){
        try{var quote=mapper.readValue(e.getQuoteJson(),PriceQuoteResponse.class);validateQuote(line,quote);
            if(!row.getId().equals(e.getSnapshotId()) || revision!=e.getQuantityRevision() || !same(line.quantity(),e.getQuantity())
                || !same(original.getBaseUnitPrice(),quote.getBaseUnitPrice()) || original.getPriceSource()!=quote.getPriceSource()
                || !Objects.equals(original.getSourcePriceId(),quote.getSourcePriceId()) || !Objects.equals(original.getPriceVersion(),quote.getPriceVersion())
                || !Objects.equals(original.getCurrencyCode(),quote.getCurrencyCode()))throw error("CART_PRICE_EVALUATION_MISMATCH",HttpStatus.CONFLICT);
            return new Evaluation(e.getId(),row.getId(),line,revision,unit,e.getEvaluatedAt(),quote);
        }catch(JsonProcessingException ex){throw error("CART_PRICE_EVALUATION_CORRUPT",HttpStatus.CONFLICT);}
    }

    private void authorize(Line l, CartPriceAuthorityApi.Operation op){authorize(l,op,null);}
    private void authorize(Line l, CartPriceAuthorityApi.Operation op,Long revision) {
        if(revision!=null && revision<1)throw error("CART_PRICE_INVALID_REVISION",HttpStatus.BAD_REQUEST);
        if (l == null || badId(l.cartId()) || badId(l.lineId()) || badId(l.merchantId())
                || badId(l.storeId()) || badId(l.productId()) || l.quantity()==null
                || l.quantity().signum()<=0 || l.quantity().precision()>19 || l.quantity().stripTrailingZeros().scale()>4)
            throw error("CART_PRICE_INVALID_LINE", HttpStatus.BAD_REQUEST);
        access.require("POS_OPERATION", "POS", null, l.merchantId(), l.storeId());
        var providers = authorities.orderedStream().limit(2).toList();
        if (providers.size()!=1) throw error("CART_PRICE_AUTHORITY_UNAVAILABLE", HttpStatus.SERVICE_UNAVAILABLE);
        if(revision==null)providers.get(0).requireAuthorizedLine(l,op);
        else providers.get(0).requireAuthorizedLineRevision(l,op,revision);
    }

    private String requireProduct(Line l) {
        var p = products().getProductSummaryById(l.productId())
                .orElseThrow(() -> error("CART_PRICE_PRODUCT_UNAVAILABLE", HttpStatus.CONFLICT));
        if (!Objects.equals(l.merchantId(), p.merchantId()) || !Objects.equals(l.productId(), p.productId())
                || (p.storeId()!=null && !Objects.equals(l.storeId(),p.storeId())) || !p.isActive()
                || badId(p.unitCode())) throw error("CART_PRICE_PRODUCT_UNAVAILABLE", HttpStatus.CONFLICT);
        // The cart owner must additionally verify current category, Store listing,
        // inventory eligibility and transaction evidence before checkout.
        return p.unitCode();
    }

    private Snapshot restore(CartLinePriceSnapshot row, Line line, String unit) {
        if (!Objects.equals(row.getProductId(),line.productId()) || !Objects.equals(row.getUnitCode(),unit))
            throw error("CART_PRICE_LINE_CHANGED", HttpStatus.CONFLICT);
        try {
            var quote=mapper.readValue(row.getQuoteJson(), PriceQuoteResponse.class);
            validateQuote(line,quote);
            return new Snapshot(row.getId(),line,unit,row.getIssuedAt(),quote);
        } catch (JsonProcessingException e) {
            throw error("CART_PRICE_SNAPSHOT_CORRUPT", HttpStatus.INTERNAL_SERVER_ERROR);
        }
    }

    private void validateQuote(Line l, PriceQuoteResponse q) {
        if(q==null || q.getErrorCode()!=null || !Objects.equals(l.merchantId(),q.getMerchantId())
                || !Objects.equals(l.storeId(),q.getStoreId()) || !Objects.equals(l.productId(),q.getMerchantProductId())
                || !same(l.quantity(),q.getQuantity()) || !"VND".equals(q.getCurrencyCode())
                || q.getPriceSource()==null || q.getPriceSource()==PriceSource.SYSTEM_BASE
                || badId(q.getSourcePriceId()) || q.getPriceVersion()==null || q.getPriceVersion()<0
                || q.getCalculatedAt()==null || !nonnegative(q.getBaseUnitPrice())
                || !nonnegative(q.getUnitPriceAfterDiscount()) || !nonnegative(q.getLineSubtotal())
                || !nonnegative(q.getLineTotal()) || !nonnegative(q.getLineDiscountTotal())
                || q.getUnitPriceAfterDiscount().compareTo(q.getBaseUnitPrice())>0
                || !same(q.getLineSubtotal(),q.getBaseUnitPrice().multiply(l.quantity()).setScale(2,RoundingMode.HALF_UP))
                || !same(q.getLineTotal(),q.getUnitPriceAfterDiscount().multiply(l.quantity()).setScale(2,RoundingMode.HALF_UP))
                || !same(q.getLineDiscountTotal(),q.getLineSubtotal().subtract(q.getLineTotal())))
            throw error("CART_PRICE_QUOTE_MISMATCH", HttpStatus.CONFLICT);
        List<PriceQuoteResponse.PromotionDetails> applied=q.getAppliedPromotions();
        if(applied==null || (q.getPromotion()!=null && applied.isEmpty())
                || (q.getLineDiscountTotal().signum()>0 && applied.isEmpty()))
            throw error("CART_PRICE_PROMOTION_EVIDENCE_MISSING", HttpStatus.CONFLICT);
        for(var promo:applied) {
            if(promo==null || badId(promo.getPromotionId()) || badId(promo.getPromotionItemId())
                    || promo.getPromotionVersion()==null || promo.getPromotionVersion()<0
                    || !Boolean.TRUE.equals(promo.getApplied()))
                throw error("CART_PRICE_PROMOTION_EVIDENCE_MISSING", HttpStatus.CONFLICT);
        }
    }
    private static boolean badId(String s){return s==null || s.isBlank() || s.length()>255;}
    private static boolean nonnegative(BigDecimal n){return n!=null && n.signum()>=0;}
    private static boolean same(BigDecimal a,BigDecimal b){return a!=null && b!=null && a.compareTo(b)==0;}
    private static BusinessException error(String code,HttpStatus status){return new BusinessException(code,status);}
}
