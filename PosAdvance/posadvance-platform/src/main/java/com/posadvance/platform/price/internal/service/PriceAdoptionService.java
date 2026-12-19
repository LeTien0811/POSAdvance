package com.posadvance.platform.price.internal.service;

import com.posadvance.platform.catalog.api.CatalogPermissions;
import com.posadvance.platform.catalog.api.price.PriceSharingGrantApi;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.price.api.dto.request.StoreBasePriceRequest;
import com.posadvance.platform.price.api.dto.request.PriceAdoptionContracts.*;
import com.posadvance.platform.price.internal.entity.PriceAdoption;
import com.posadvance.platform.price.internal.entity.StoreProductBasePrice;
import com.posadvance.platform.price.internal.repository.PriceAdoptionRepository;
import com.posadvance.platform.price.internal.repository.StoreProductBasePriceRepository;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.Instant;
import java.util.*;

@Service
@RequiredArgsConstructor
public class PriceAdoptionService {
    private final PriceAdoptionRepository adoptions;
    private final StoreProductBasePriceRepository prices;
    private final BasePriceService basePrices;
    private final PricingTargetAccess access;
    private final CurrentActorContextProvider actors;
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

    private final MerchantQueryApi merchants;
    private final ObjectProvider<PriceSharingGrantApi> grantProviders;
    private final EntityManager em;

    private record Target(String merchant,String store,String member) {}
    private record Rows(StoreProductBasePrice source,StoreProductBasePrice local) {}

    @Transactional
    public Snapshot adopt(String targetStore, AdoptRequest r) {
        Target t=target(targetStore);
        if(r==null || blank(r.sourceStoreId()) || blank(r.sourcePriceId()) || blank(r.merchantProductId())
                || blank(r.grantId()) || r.mode()==null || r.expectedSourceVersion()==null
                || r.expectedSourceVersion()<0 || Objects.equals(t.store(),r.sourceStoreId())) throw error("PRICE_ADOPTION_INVALID",HttpStatus.BAD_REQUEST);
        requireGrant(r.grantId(),t,r.sourceStoreId(),r.sourcePriceId(),"ADOPT");
        if(r.mode()!=Mode.COPY_ONLY) requireGrant(r.grantId(),t,r.sourceStoreId(),r.sourcePriceId(),"SUBSCRIBE_SYNC");
        requireSharedProduct(t,r.merchantProductId());
        if(!merchants.isStoreActive(t.merchant(),r.sourceStoreId())) throw conflict("PRICE_SOURCE_UNAVAILABLE");
        Rows rows=lockRows(t,r.sourceStoreId(),r.merchantProductId());
        StoreProductBasePrice source=rows.source();
        if(!usable(source,r.sourcePriceId())) throw conflict("PRICE_SOURCE_UNAVAILABLE");
        if(adoptions.existsByLocalPriceId(source.getId())) throw conflict("PRICE_RESHARE_NOT_SUPPORTED");
        checkVersion(source.getVersion(),r.expectedSourceVersion());
        if(rows.local()!=null || adoptions.existsByMerchantIdAndTargetStoreIdAndMerchantProductId(t.merchant(),t.store(),r.merchantProductId()))
            throw conflict("PRICE_TARGET_ALREADY_CONFIGURED");
        StoreProductBasePrice local=writeLocal(t,source);
        Instant now=Instant.now();
        PriceAdoption a=PriceAdoption.builder().merchantId(t.merchant()).sourceStoreId(r.sourceStoreId())
            .targetStoreId(t.store()).merchantProductId(r.merchantProductId()).sourcePriceId(source.getId())
            .localPriceId(local.getId()).grantId(r.grantId()).mode(r.mode())
            .state(r.mode()==Mode.COPY_ONLY?State.COPIED:State.SUBSCRIBED)
            .lastSourceVersion(source.getVersion()).lastLocalVersion(local.getVersion())
            .adoptedBy(t.member()).adoptedAt(now).updatedBy(t.member()).updatedAt(now).build();
        return snapshot(adoptions.saveAndFlush(a));
    }

    @Transactional
    public Preview preview(String store,String id) {
        Target t=target(store);
        PriceAdoption a=locked(t,id); requireSubscribed(a);
        requireGrant(a.getGrantId(),t,a.getSourceStoreId(),a.getSourcePriceId(),"SUBSCRIBE_SYNC");
        requireSharedProduct(t,a.getMerchantProductId());
        if(!merchants.isStoreActive(t.merchant(),a.getSourceStoreId())) throw conflict("PRICE_SOURCE_UNAVAILABLE");
        Rows rows=lockRows(t,a.getSourceStoreId(),a.getMerchantProductId());
        requireLocal(a,rows.local());
        if(!usable(rows.source(),a.getSourcePriceId())) throw conflict("PRICE_SOURCE_UNAVAILABLE");
        if(!Objects.equals(rows.source().getCurrencyCode(),rows.local().getCurrencyCode())) throw conflict("PRICE_CURRENCY_CHANGED");
        return new Preview(a.getId(),a.getVersion(),rows.source().getVersion(),rows.source().getBaseSalePrice(),
            rows.local().getBaseSalePrice(),rows.local().getCurrencyCode(),rows.source().getBaseSalePrice().compareTo(rows.local().getBaseSalePrice())!=0);
    }

    /** AUTO_SYNC is currently an authenticated pull, not a background worker. */
    @Transactional
    public Snapshot refresh(String store,String id,SyncRequest r) { return sync(store,id,r,Mode.AUTO_SYNC); }
    /** Explicit target-authorized approval of the precise source revision from preview. */
    @Transactional
    public Snapshot approve(String store,String id,SyncRequest r) { return sync(store,id,r,Mode.APPROVAL_REQUIRED); }

    private Snapshot sync(String store,String id,SyncRequest r,Mode mode) {
        Target t=target(store); PriceAdoption a=locked(t,id); requireSubscribed(a);
        if(r==null || a.getMode()!=mode) throw conflict("PRICE_SYNC_MODE_MISMATCH");
        checkVersion(a.getVersion(),r.expectedVersion());
        if(!permitted(a.getGrantId(),t,a.getSourceStoreId(),a.getSourcePriceId(),"SUBSCRIBE_SYNC"))
            return stopInternal(t,a,"GRANT_REVOKED_OR_EXPIRED");
        if(!merchants.isStoreActive(t.merchant(),a.getSourceStoreId())) return stopInternal(t,a,"SOURCE_STORE_INACTIVE");
        requireSharedProduct(t,a.getMerchantProductId());
        Rows rows=lockRows(t,a.getSourceStoreId(),a.getMerchantProductId());
        if(!usable(rows.source(),a.getSourcePriceId())) return stopInternal(t,a,"SOURCE_PRICE_UNAVAILABLE");
        requireLocal(a,rows.local());
        // Guard concurrent local edits; do not silently overwrite a different local revision.
        checkVersion(rows.local().getVersion(),a.getLastLocalVersion());
        checkVersion(rows.source().getVersion(),r.expectedSourceVersion());
        if(!Objects.equals(rows.source().getCurrencyCode(),rows.local().getCurrencyCode())) throw conflict("PRICE_CURRENCY_CHANGED");
        if(Objects.equals(a.getLastSourceVersion(),rows.source().getVersion())) return snapshot(a);
        StoreProductBasePrice local=writeLocal(t,rows.source());
        a.setLastSourceVersion(rows.source().getVersion()); a.setLastLocalVersion(local.getVersion());
        touch(t,a); return snapshot(adoptions.saveAndFlush(a));
    }

    @Transactional
    public Snapshot stop(String store,String id,StopRequest r) {
        Target t=target(store); PriceAdoption a=locked(t,id);
        if(r==null) throw error("PRICE_STOP_INVALID",HttpStatus.BAD_REQUEST);
        checkVersion(a.getVersion(),r.expectedVersion());
        if(a.getState()!=State.SUBSCRIBED) return snapshot(a);
        return stopInternal(t,a,"TARGET_STOPPED");
    }

    private Snapshot stopInternal(Target t,PriceAdoption a,String reason) {
        a.setState(State.STOPPED); a.setStopReason(reason); touch(t,a);
        return snapshot(adoptions.saveAndFlush(a));
    }
    private Target target(String store) {
        var actor=actors.current();
        if(actor==null || blank(actor.merchantId()) || blank(actor.membershipId()) || blank(store))
            throw error("PRICE_TARGET_DENIED",HttpStatus.FORBIDDEN);
        access.require(CatalogPermissions.PRICE_MANAGEMENT,"PRICE",null,actor.merchantId(),store);
        return new Target(actor.merchantId(),store,actor.membershipId());
    }
    private PriceAdoption locked(Target t,String id) {
        PriceAdoption a=adoptions.lockTarget(id,t.merchant(),t.store()).orElseThrow(()->error("PRICE_ADOPTION_NOT_FOUND",HttpStatus.NOT_FOUND));
        em.refresh(a,LockModeType.PESSIMISTIC_WRITE);
        return a;
    }
    private Rows lockRows(Target t,String sourceStore,String product) {
        var rows=em.createQuery("select p from StoreProductBasePrice p where p.merchantId=:merchant and p.merchantProductId=:product and p.storeId in :stores order by p.id",StoreProductBasePrice.class)
            .setParameter("merchant",t.merchant()).setParameter("product",product).setParameter("stores",List.of(sourceStore,t.store()))
            .setLockMode(LockModeType.PESSIMISTIC_WRITE).getResultList();
        StoreProductBasePrice source=null,local=null;
        for(var p:rows) { em.refresh(p,LockModeType.PESSIMISTIC_WRITE);
            if(Objects.equals(p.getStoreId(),sourceStore)) source=p;
            else if(Objects.equals(p.getStoreId(),t.store())) local=p;
        }
        return new Rows(source,local);
    }
    private void requireSharedProduct(Target t,String productId) {
        var p=products().getProductSummary(t.merchant(),productId).orElseThrow(()->conflict("PRICE_PRODUCT_UNAVAILABLE"));
        // No implicit product identity matching or copying store-owned Products.
        if(!Objects.equals(p.merchantId(),t.merchant()) || !Objects.equals(p.productId(),productId) || p.storeId()!=null || !p.isActive())
            throw conflict("PRICE_SHARED_PRODUCT_REQUIRED");
    }
    private boolean permitted(String grant,Target t,String sourceStore,String sourcePrice,String action) {
        PriceSharingGrantApi provider=grantProviders.getIfUnique();
        if(provider==null) throw error("PRICE_SHARING_PROVIDER_UNAVAILABLE",HttpStatus.SERVICE_UNAVAILABLE);
        return provider.permits(grant,t.merchant(),sourceStore,sourcePrice,t.store(),action);
    }
    private void requireGrant(String grant,Target t,String sourceStore,String sourcePrice,String action) {
        if(!permitted(grant,t,sourceStore,sourcePrice,action)) throw error("PRICE_SHARING_DENIED",HttpStatus.FORBIDDEN);
    }
    private StoreProductBasePrice writeLocal(Target t,StoreProductBasePrice source) {
        // Reuse existing writer and history; no direct write to another module.
        basePrices.setStoreBasePrice(StoreBasePriceRequest.builder().storeId(t.store())
            .merchantProductId(source.getMerchantProductId()).unitCode(source.getUnitCode())
            .baseSalePrice(source.getBaseSalePrice())
            .currencyCode(source.getCurrencyCode()).status("ACTIVE").build());
        em.flush();
        return (source.getUnitCode() != null
            ? prices.findByMerchantIdAndStoreIdAndProductIdAndUnitCode(t.merchant(),t.store(),source.getMerchantProductId(),source.getUnitCode())
            : prices.findByMerchantIdAndStoreIdAndMerchantProductId(t.merchant(),t.store(),source.getMerchantProductId()))
            .orElseThrow(()->conflict("PRICE_TARGET_WRITE_MISSING"));
    }
    private void requireLocal(PriceAdoption a,StoreProductBasePrice local) {
        if(!usable(local,a.getLocalPriceId())) throw conflict("PRICE_TARGET_CHANGED");
    }
    private static boolean usable(StoreProductBasePrice p,String id) {
        return p!=null && Objects.equals(p.getId(),id) && "ACTIVE".equals(p.getStatus()) && p.getVersion()!=null
            && p.getBaseSalePrice()!=null && p.getBaseSalePrice().signum()>=0 && !blank(p.getCurrencyCode());
    }
    private static void requireSubscribed(PriceAdoption a) {
        if(a.getState()!=State.SUBSCRIBED) throw conflict("PRICE_SUBSCRIPTION_NOT_ACTIVE");
    }
    private static void checkVersion(Long actual,Long expected) {
        if(expected==null || expected<0) throw error("PRICE_VERSION_REQUIRED",HttpStatus.BAD_REQUEST);
        if(!Objects.equals(actual,expected)) throw conflict("PRICE_VERSION_CONFLICT");
    }
    private static void touch(Target t,PriceAdoption a) { a.setUpdatedBy(t.member()); a.setUpdatedAt(Instant.now()); }
    private static Snapshot snapshot(PriceAdoption a) { return new Snapshot(a.getId(),a.getMerchantProductId(),a.getSourceStoreId(),a.getTargetStoreId(),a.getMode(),a.getState(),a.getLocalPriceId(),a.getLastSourceVersion(),a.getLastLocalVersion(),a.getVersion(),a.getStopReason(),a.getUpdatedAt()); }
    private static boolean blank(String s) { return s==null || s.isBlank(); }
    private static BusinessException conflict(String code) { return error(code,HttpStatus.CONFLICT); }
    private static BusinessException error(String code,HttpStatus status) { return new BusinessException(code,status); }
}
