package com.posadvance.platform.product.internal.service;

import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.product.api.ProductQueryApi;
import com.posadvance.platform.product.api.dto.ProductSummaryResponse;
import com.posadvance.platform.product.internal.entity.Product;
import com.posadvance.platform.product.internal.repository.MerchantProductAssignmentRepository;
import com.posadvance.platform.product.internal.repository.ProductRepository;
import com.posadvance.platform.product.internal.uom.UnitOfMeasureStore;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;


@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ProductQueryApiImpl implements ProductQueryApi {

    private final ProductRepository productRepository;
    private final MerchantProductAssignmentRepository assignmentRepository;
    private final CurrentActorContextProvider actorProvider;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private UnitOfMeasureStore unitStore;

    /**
     * PRD-03 / PRD F1: catalog search is scoped to the actor's Merchant from
     * WorkingContext (CurrentActorContext), filtered by the real
     * MerchantProductAssignment ownership link before count/page. The
     * signature is unchanged; scope comes from the verified actor, never
     * from a client-declared merchantId.
     */
    @Override
    public Page<ProductSummaryResponse> search(String keyword, String status, Pageable pageable) {
        CurrentActorContext actor = requireMerchantActor();
        ProductCatalogPolicy.NativePageable nativePageable =
                ProductCatalogPolicy.normalizeNativePageable(pageable);
        return productRepository.searchProductsForMerchant(
                        actor.merchantId(),
                        null,
                        ProductCatalogPolicy.normalizeKeyword(keyword),
                        ProductCatalogPolicy.normalizeStatusFilter(status),
                        nativePageable.sortField(),
                        nativePageable.sortDirection(),
                        nativePageable.pageable())
                .map(p -> toSummaryResponse(p, actor.merchantId()));
    }

    private CurrentActorContext requireMerchantActor() {
        CurrentActorContext actor = actorProvider.current();
        if (actor == null || actor.merchantId() == null || actor.merchantId().isBlank()
                || actor.membershipId() == null || actor.membershipId().isBlank()) {
            throw new BusinessException("PRODUCT_ACCESS_DENIED", HttpStatus.FORBIDDEN);
        }
        return actor;
    }

    @Override
    public ProductSummaryResponse detail(String productId) {
        if (productId == null || productId.isBlank()) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        CurrentActorContext actor = requireMerchantActor();
        Product product = productRepository.findByProductId(productId)
                .orElseThrow(() -> new BusinessException("PRODUCT_NOT_FOUND", HttpStatus.NOT_FOUND));
        if (!assignmentRepository.existsByMerchantIdAndProductId(actor.merchantId(), productId)) {
            // No existence leak across tenants.
            throw new BusinessException("PRODUCT_NOT_FOUND", HttpStatus.NOT_FOUND);
        }
        return toSummaryResponse(product, actor.merchantId());
    }

    private ProductSummaryResponse toSummaryResponse(Product product, String merchantId) {
        String sku = assignmentRepository
                .findByMerchantIdAndProductId(merchantId, product.getProductId())
                .map(a -> a.getSku()).orElse(null);
        return ProductSummaryResponse.builder()
                .productId(product.getProductId())
                .merchantId(merchantId)
                .name(product.getName())
                .description(product.getDescription())
                .sku(sku)
                .barcode(unitStore == null ? null
                        : unitStore.findBaseBarcode(merchantId, product.getProductId()))
                .unitCode(product.getBaseUomCode())
                .status(product.getStatus())
                .createdAt(product.getCreatedAt())
                .updatedAt(product.getUpdatedAt())
                .version(product.getVersion())
                .build();
    }
}
