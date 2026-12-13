package com.posadvance.platform.store.internal.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.posadvance.platform.store.api.dto.InventoryTrackingMode;
import com.posadvance.platform.store.api.dto.StoreStatus;
import com.posadvance.platform.store.internal.entity.Store;
import com.posadvance.platform.store.internal.entity.StoreConfiguration;
import com.posadvance.platform.store.internal.entity.StoreRepository;
import com.posadvance.platform.store.internal.repository.StoreConfigurationRepository;
import com.posadvance.platform.store.internal.spec.StoreSearchSpec;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * Viết lại từ bản stale tham chiếu NativeStoreRepository, entity Stores và
 * MerchantStoreBindingApi không còn tồn tại trong main. Giữ ý định kiểm chứng
 * trên StoreQueryService thật: hồ sơ Store lấy từ entity Store cùng cấu hình
 * mới nhất, múi giờ chỉ trả cho Store ACTIVE, selector rỗng không truy vấn và
 * đọc theo lô không ghi dữ liệu. Ownership Merchant–Store nay thuộc Merchant
 * module (MerchantQueryApi) nên không kiểm chứng tại đây.
 * Chỉ là test source, chưa chạy (NOT_RUN).
 */
class StoreExtractionContractTest {

    private final StoreRepository stores = mock(StoreRepository.class);
    private final StoreConfigurationRepository configurations = mock(StoreConfigurationRepository.class);
    private final StoreQueryService service = new StoreQueryService(
            stores, configurations, mock(StoreSearchSpec.class), mock(EntityManager.class));

    private Store store(String status) {
        return Store.builder().storeId("s").storeName("Synthetic").status(status).storeVersion(7L)
                .timeZoneId("Asia/Ho_Chi_Minh").build();
    }

    private StoreConfiguration configuration() {
        return StoreConfiguration.builder().storeId("s").receiptHeader("Sold header")
                .receiptFooter("Sold footer").inventoryTrackingMode("UNTRACKED").build();
    }

    @Test
    void profileVersionReceiptAndTimezoneComeFromCanonicalStore() {
        when(stores.findFullStoresByIds(List.of("s")))
                .thenReturn(List.<Object[]>of(new Object[] {store("ACTIVE"), configuration()}));
        when(stores.findById("s")).thenReturn(Optional.of(store("ACTIVE")));

        var dto = service.findStoreById("s").orElseThrow();
        assertEquals("s", dto.storeId());
        assertEquals(7L, dto.storeVersion());
        assertEquals(StoreStatus.ACTIVE, dto.status());
        assertEquals("Sold header", dto.receiptHeader());
        assertEquals(InventoryTrackingMode.UNTRACKED, dto.inventoryTrackingMode());
        assertEquals("Asia/Ho_Chi_Minh", service.findStoreTimeZone("s").orElseThrow());
    }

    @Test
    void inactiveStoreDoesNotExposeTimezone() {
        when(stores.findById("s")).thenReturn(Optional.of(store("INACTIVE")));
        assertTrue(service.findStoreTimeZone("s").isEmpty());
    }

    @Test
    void emptySelectorsDoNotQueryOrWrite() {
        assertTrue(service.findStoreById(" ").isEmpty());
        assertTrue(service.findStoresByIds(List.of()).isEmpty());
        assertTrue(service.findStoreTimeZone(null).isEmpty());
        verifyNoInteractions(stores, configurations);
    }

    @Test
    void batchReadsUseCanonicalProfileWithoutWriting() {
        when(stores.findFullStoresByIds(List.of("s")))
                .thenReturn(List.<Object[]>of(new Object[] {store("ACTIVE"), configuration()}));

        assertEquals("Synthetic", service.findStoresByIds(List.of("s")).get("s").storeName());
        verify(stores, org.mockito.Mockito.never()).save(org.mockito.ArgumentMatchers.any());
    }
}
