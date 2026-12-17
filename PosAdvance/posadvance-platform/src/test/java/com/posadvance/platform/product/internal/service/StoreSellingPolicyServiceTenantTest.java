package com.posadvance.platform.product.internal.service;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import com.posadvance.platform.merchant.api.merchant.MerchantStoreAssignmentApi;
import org.springframework.web.server.ResponseStatusException;

/** Store của Merchant khác phải bị chặn ở cả list lẫn update. */
class StoreSellingPolicyServiceTenantTest {

    @Test
    void updateRejectsStoreOfAnotherMerchant() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        MerchantStoreAssignmentApi merchantStores = mock(MerchantStoreAssignmentApi.class);
        when(merchantStores.existsActiveStoreForMerchant(anyString(), anyString()))
                .thenReturn(false);
        var service = new StoreSellingPolicyService(jdbc, merchantStores);
        var req = new StoreSellingPolicyService.UpdateSelling(
                UUID.randomUUID(), UUID.randomUUID(), false);
        assertThrows(ResponseStatusException.class,
                () -> service.update(UUID.randomUUID(), UUID.randomUUID(), req));
        verify(jdbc, never()).update(anyString(), any(), any(), any(), any(), any());
    }

    @Test
    void listRejectsStoreOfAnotherMerchant() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        MerchantStoreAssignmentApi merchantStores = mock(MerchantStoreAssignmentApi.class);
        when(merchantStores.existsActiveStoreForMerchant(anyString(), anyString()))
                .thenReturn(false);
        var service = new StoreSellingPolicyService(jdbc, merchantStores);
        assertThrows(ResponseStatusException.class,
                () -> service.list(UUID.randomUUID(), UUID.randomUUID()));
    }
}
