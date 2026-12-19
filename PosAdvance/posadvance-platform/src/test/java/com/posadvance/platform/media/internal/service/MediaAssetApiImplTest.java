package com.posadvance.platform.media.internal.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.media.internal.entity.MediaAsset;
import com.posadvance.platform.media.internal.repository.MediaAssetRepository;

/**
 * Media Đợt 2 Commit 1b: verifyAndAttach đúng miền/Merchant,
 * idempotent cùng entity, 409 entity khác/chưa sẵn sàng, không lộ
 * tồn tại tenant khác. Chưa chạy phía Muse (NOT_RUN).
 */
class MediaAssetApiImplTest {

    private MediaAssetRepository repository;
    private MediaAssetApiImpl api;
    private MediaAsset asset;

    @BeforeEach
    void setUp() {
        repository = mock(MediaAssetRepository.class);
        api = new MediaAssetApiImpl(repository);
        asset = MediaAsset.builder()
                .id("asset-1")
                .publicId("posadvance/merchants/m1/products/abc")
                .domain("MERCHANT").merchantId("m1")
                .status("UNATTACHED")
                .secureUrl("https://res.cloudinary.com/demo/image/upload/v1/x.jpg")
                .build();
        when(repository.findByPublicIdForUpdate(asset.getPublicId()))
                .thenReturn(Optional.of(asset));
    }

    @Test
    void attachUnattachedReturnsDbSecureUrl() {
        var attached = api.verifyAndAttach("MERCHANT", "m1", asset.getPublicId(),
                "PRODUCT", "p1");
        assertEquals(asset.getSecureUrl(), attached.secureUrl());
        assertEquals("ATTACHED", asset.getStatus());
        assertEquals("p1", asset.getAttachedEntityId());
    }

    @Test
    void reattachSameEntityIdempotentOtherEntity409() {
        asset.setStatus("ATTACHED");
        asset.setAttachedEntityType("PRODUCT");
        asset.setAttachedEntityId("p1");
        var again = api.verifyAndAttach("MERCHANT", "m1", asset.getPublicId(),
                "PRODUCT", "p1");
        assertEquals(asset.getSecureUrl(), again.secureUrl());
        var ex = assertThrows(BusinessException.class,
                () -> api.verifyAndAttach("MERCHANT", "m1", asset.getPublicId(),
                        "PRODUCT", "p2"));
        assertEquals(HttpStatus.CONFLICT, ex.getStatus());
    }

    @Test
    void wrongMerchantOrDomainNotFoundAndNoStateChange() {
        var ex = assertThrows(BusinessException.class,
                () -> api.verifyAndAttach("MERCHANT", "m2", asset.getPublicId(),
                        "PRODUCT", "p1"));
        assertEquals(HttpStatus.NOT_FOUND, ex.getStatus());
        assertEquals("UNATTACHED", asset.getStatus());
        assertThrows(BusinessException.class,
                () -> api.verifyAndAttach("SYSTEM", null, asset.getPublicId(),
                        "PRODUCT", "p1"));
    }

    @Test
    void uploadingOrFailed409() {
        asset.setStatus("UPLOADING");
        var ex = assertThrows(BusinessException.class,
                () -> api.verifyAndAttach("MERCHANT", "m1", asset.getPublicId(),
                        "PRODUCT", "p1"));
        assertEquals(HttpStatus.CONFLICT, ex.getStatus());
        asset.setStatus("FAILED");
        assertThrows(BusinessException.class,
                () -> api.verifyAndAttach("MERCHANT", "m1", asset.getPublicId(),
                        "PRODUCT", "p1"));
    }
}
