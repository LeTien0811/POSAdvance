package com.posadvance.platform.price.internal.service;

import com.posadvance.platform.category.api.CategoryQueryApi;
import com.posadvance.platform.category.api.ProductCategoryAssignmentQueryApi;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.inventory.api.InventoryTransactionQueryApi;
import com.posadvance.platform.order.api.OrderTransactionQueryApi;
import com.posadvance.platform.order.internal.OrderCoordinatorService;
import com.posadvance.platform.order.internal.service.OrderService;
import com.posadvance.platform.price.internal.repository.MerchantProductBasePriceRepository;
import com.posadvance.platform.price.internal.repository.PromotionItemRepository;
import com.posadvance.platform.price.internal.repository.PromotionRepository;
import com.posadvance.platform.price.internal.repository.PromotionStoreRepository;
import com.posadvance.platform.price.internal.repository.ScheduledProductPricingRepository;
import com.posadvance.platform.price.internal.repository.StoreProductBasePriceRepository;
import com.posadvance.platform.price.internal.repository.SystemProductBasePriceRepository;
import com.posadvance.platform.product.api.ProductUomQueryApi;
import com.posadvance.platform.product.api.UnitOfMeasureApi;
import com.posadvance.platform.product.api.VatClassificationApi;
import com.posadvance.platform.product.internal.service.ProductCatalogQueryApiImpl;
import com.posadvance.platform.product.internal.service.ProductUomQueryApiImpl;
import com.posadvance.platform.product.internal.uom.UnitOfMeasureStore;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/**
 * Hồi quy circular dependency price <-> product khi restart Core
 * (Flyway V5_145-V5_147 đã qua, ApplicationContext fail):
 * PriceCalculationService -> PricingUnitResolver ->
 * ProductCatalogQueryApiImpl -> ProductPricingLookupSpiImpl ->
 * PriceCalculationService. Sau khi tách ProductUomQueryApi thuần
 * (không gọi SPI giá) cho PricingUnitResolver, bộ bean
 * OrderCoordinatorService + PricingFacadeImpl +
 * ProductCatalogQueryApiImpl phải khởi tạo được trong một context
 * với circular references bị cấm (mặc định Spring Boot), không cần
 * spring.main.allow-circular-references=true. Repository/API ngoài
 * vòng lặp được mock; các bean trong vòng lặp là bean thật.
 */
class PriceProductBeanWiringTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(
                    OrderCoordinatorService.class,
                    PricingFacadeImpl.class,
                    PriceCalculationService.class,
                    PricingUnitResolver.class,
                    ProductPricingLookupSpiImpl.class,
                    ProductCatalogQueryApiImpl.class,
                    ProductUomQueryApiImpl.class)
            .withBean(OrderService.class, () -> mock(OrderService.class))
            .withBean(ScheduledProductPricingRepository.class,
                    () -> mock(ScheduledProductPricingRepository.class))
            .withBean(StoreProductBasePriceRepository.class,
                    () -> mock(StoreProductBasePriceRepository.class))
            .withBean(MerchantProductBasePriceRepository.class,
                    () -> mock(MerchantProductBasePriceRepository.class))
            .withBean(SystemProductBasePriceRepository.class,
                    () -> mock(SystemProductBasePriceRepository.class))
            .withBean(PromotionRepository.class, () -> mock(PromotionRepository.class))
            .withBean(PromotionStoreRepository.class,
                    () -> mock(PromotionStoreRepository.class))
            .withBean(PromotionItemRepository.class,
                    () -> mock(PromotionItemRepository.class))
            .withBean(JdbcTemplate.class, () -> mock(JdbcTemplate.class))
            .withBean(ProductCategoryAssignmentQueryApi.class,
                    () -> mock(ProductCategoryAssignmentQueryApi.class))
            .withBean(CategoryQueryApi.class, () -> mock(CategoryQueryApi.class))
            .withBean(UnitOfMeasureApi.class, () -> mock(UnitOfMeasureApi.class))
            .withBean(VatClassificationApi.class, () -> mock(VatClassificationApi.class))
            .withBean(CurrentActorContextProvider.class,
                    () -> mock(CurrentActorContextProvider.class))
            .withBean(UnitOfMeasureStore.class, () -> mock(UnitOfMeasureStore.class))
            .withBean(OrderTransactionQueryApi.class,
                    () -> mock(OrderTransactionQueryApi.class))
            .withBean(InventoryTransactionQueryApi.class,
                    () -> mock(InventoryTransactionQueryApi.class));

    @Test
    void orderPricingAndProductCatalogBeansWireWithoutCircularDependency() {
        runner.run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).hasSingleBean(OrderCoordinatorService.class);
            assertThat(context).hasSingleBean(PricingFacadeImpl.class);
            assertThat(context).hasSingleBean(ProductCatalogQueryApiImpl.class);
            assertThat(context).hasSingleBean(ProductUomQueryApi.class);
            assertThat(context).hasSingleBean(PricingUnitResolver.class);
            assertThat(context).hasSingleBean(PriceCalculationService.class);
        });
    }
}
