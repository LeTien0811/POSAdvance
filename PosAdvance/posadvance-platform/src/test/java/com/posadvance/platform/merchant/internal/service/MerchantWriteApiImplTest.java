package com.posadvance.platform.merchant.internal.service;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.merchant.api.dto.UpdateMerchantRequest;
import com.posadvance.platform.merchant.internal.entity.Merchant;
import com.posadvance.platform.merchant.internal.repository.MerchantRepository;
import java.util.Optional;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class MerchantWriteApiImplTest {
    private final MerchantRepository merchants = mock(MerchantRepository.class);
    private final MerchantWriteApiImpl service = new MerchantWriteApiImpl(merchants);

    @Test
    void suspendedMerchantCannotBeUpdated() {
        Merchant suspended = Merchant.builder().merchantId("m1").status("SUSPENDED").build();
        when(merchants.lockForAuthorization("m1")).thenReturn(Optional.of(suspended));
        assertThrows(BusinessException.class,
                () -> service.updateMerchant("m1", UpdateMerchantRequest.builder().displayName("X").build()));
    }

    @Test
    void blankMerchantIdOrNullRequestIsRejected() {
        assertThrows(BusinessException.class, () -> service.updateMerchant(" ", UpdateMerchantRequest.builder().build()));
        assertThrows(BusinessException.class, () -> service.updateMerchant("m1", null));
    }
}
