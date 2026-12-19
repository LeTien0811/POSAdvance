package com.posadvance.platform.media.internal.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;

import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.context.MembershipDomain;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.media.internal.config.MediaProperties;
import com.posadvance.platform.media.internal.entity.MediaAsset;
import com.posadvance.platform.media.internal.port.MediaStorageException;
import com.posadvance.platform.media.internal.port.MediaStoragePort;
import com.posadvance.platform.media.internal.port.MediaStoragePort.StoredMediaResult;
import com.posadvance.platform.media.internal.service.MediaUploadTxService.Tx1Outcome;

/**
 * Media Đợt 2 Commit 1b: điều phối TX1 -&gt; provider -&gt; TX2, replay,
 * đảo chiều EXIF, mismatch, lỗi provider, ma trận context.
 * Chưa chạy phía Muse (NOT_RUN).
 */
class MediaUploadServiceTest {

    private CurrentActorContextProvider actorProvider;
    private MediaUploadTxService txService;
    private MediaStoragePort storagePort;
    private MediaUploadService service;

    private static final String PUBLIC_ID = "posadvance/merchants/m1/products/abc";
    private static final String SECURE_URL =
            "https://res.cloudinary.com/demo/image/upload/v1/" + PUBLIC_ID + ".jpg";

    @BeforeEach
    void setUp() {
        actorProvider = mock(CurrentActorContextProvider.class);
        txService = mock(MediaUploadTxService.class);
        storagePort = mock(MediaStoragePort.class);
        var props = new MediaProperties();
        props.setProvider("cloudinary");
        props.setCloudName("demo");
        props.setApiKey("k");
        props.setApiSecret("s");
        service = new MediaUploadService(actorProvider,
                new ImageContentValidator(props), txService, storagePort, props);
        when(actorProvider.current()).thenReturn(merchantActor("MERCHANT"));
    }

    private CurrentActorContext merchantActor(String scope) {
        return new CurrentActorContext(scope, "subject-1", "member-1", "m1",
                "STAFF", MembershipDomain.MERCHANT, null, null, null, null,
                null, null, null, null, null, null, "g1", null, null);
    }

    private MockMultipartFile jpegFile() {
        return new MockMultipartFile("file", "photo.jpg", "image/jpeg",
                ImageContentValidatorTest.jpeg(600, 800));
    }

    private Tx1Outcome proceed() {
        return new Tx1Outcome(false, "asset-1", PUBLIC_ID, "claim-1", false, false,
                null, "image/jpeg", 20, 600, 800, MediaAsset.STATUS_UPLOADING);
    }

    private void stubTx1(Tx1Outcome outcome) {
        when(txService.beginUpload(anyString(), anyString(), anyString(), any(),
                anyString(), any(), anyLong(), anyString())).thenReturn(outcome);
    }

    @Test
    void successfulUploadReturns201AndMarksUnattached() {
        stubTx1(proceed());
        when(storagePort.uploadImage(any())).thenReturn(new StoredMediaResult(
                PUBLIC_ID, SECURE_URL, "jpg", 20, 600, 800));
        when(txService.markUnattached(anyString(), anyString(), anyString(),
                anyInt(), anyInt())).thenReturn(1);
        var result = service.uploadMerchantImage(jpegFile(), "key-1");
        assertEquals(HttpStatus.CREATED, result.status());
        assertEquals(PUBLIC_ID, result.response().publicId());
        assertEquals(false, result.response().replayed());
        verify(txService).markUnattached(eq("asset-1"), eq("claim-1"),
                eq(SECURE_URL), eq(600), eq(800));
    }

    @Test
    void exifOrientationSwappedDimensionsAcceptedAndStored() {
        // Header SOF 600x800, provider trả 800x600 sau auto-orient/strip.
        stubTx1(proceed());
        when(storagePort.uploadImage(any())).thenReturn(new StoredMediaResult(
                PUBLIC_ID, SECURE_URL, "jpg", 20, 800, 600));
        when(txService.markUnattached(anyString(), anyString(), anyString(),
                anyInt(), anyInt())).thenReturn(1);
        var result = service.uploadMerchantImage(jpegFile(), "key-1");
        assertEquals(800, result.response().width());
        assertEquals(600, result.response().height());
        verify(txService).markUnattached(eq("asset-1"), eq("claim-1"),
                eq(SECURE_URL), eq(800), eq(600));
    }

    @Test
    void replaySkipsProvider() {
        stubTx1(new Tx1Outcome(true, "asset-1", PUBLIC_ID, "claim-1", false, false,
                SECURE_URL, "image/jpeg", 20, 600, 800,
                MediaAsset.STATUS_UNATTACHED));
        var result = service.uploadMerchantImage(jpegFile(), "key-1");
        assertEquals(HttpStatus.OK, result.status());
        assertEquals(true, result.response().replayed());
        verify(storagePort, never()).uploadImage(any());
    }

    @Test
    void providerMismatchMarksFailed502() {
        stubTx1(proceed());
        when(storagePort.uploadImage(any())).thenReturn(new StoredMediaResult(
                "posadvance/merchants/other/products/xyz", SECURE_URL,
                "jpg", 20, 600, 800));
        var ex = assertThrows(BusinessException.class,
                () -> service.uploadMerchantImage(jpegFile(), "key-1"));
        assertEquals(HttpStatus.BAD_GATEWAY, ex.getStatus());
        verify(txService).markFailed(eq("asset-1"), eq("claim-1"),
                eq("PROVIDER_RESPONSE_MISMATCH"));
    }

    @Test
    void providerTimeoutMarksFailed503() {
        stubTx1(proceed());
        when(storagePort.uploadImage(any())).thenThrow(new MediaStorageException(
                "PROVIDER_TIMEOUT_AMBIGUOUS", HttpStatus.SERVICE_UNAVAILABLE, "timeout"));
        var ex = assertThrows(BusinessException.class,
                () -> service.uploadMerchantImage(jpegFile(), "key-1"));
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, ex.getStatus());
        verify(txService).markFailed(eq("asset-1"), eq("claim-1"),
                eq("PROVIDER_TIMEOUT_AMBIGUOUS"));
    }

    @Test
    void groupAndStoreContextForbidden() {
        when(actorProvider.current()).thenReturn(merchantActor("GROUP"));
        var ex = assertThrows(BusinessException.class,
                () -> service.uploadMerchantImage(jpegFile(), "key-1"));
        assertEquals(HttpStatus.FORBIDDEN, ex.getStatus());
        when(actorProvider.current()).thenReturn(merchantActor("STORE"));
        assertThrows(BusinessException.class,
                () -> service.uploadMerchantImage(jpegFile(), "key-1"));
        verify(txService, never()).beginUpload(anyString(), anyString(), anyString(),
                any(), anyString(), any(), anyLong(), anyString());
    }

    @Test
    void customerCannotUseSystemEndpointAndBadKeyRejected() {
        var ex = assertThrows(BusinessException.class,
                () -> service.uploadSystemImage(jpegFile(), "key-1"));
        assertEquals(HttpStatus.FORBIDDEN, ex.getStatus());
        var badKey = assertThrows(BusinessException.class,
                () -> service.uploadMerchantImage(jpegFile(), "key with space!"));
        assertEquals(HttpStatus.BAD_REQUEST, badKey.getStatus());
    }

    @Test
    void systemUploadUsesSystemDomainAndNullMerchant() {
        when(actorProvider.current()).thenReturn(new CurrentActorContext(
                "SYSTEM", "subject-1", "sys-member-1", null, "STAFF",
                MembershipDomain.SYSTEM, null, null, null, null, null, null,
                null, null, null, null, null, null, null));
        String systemPublicId = "posadvance/system/products/abc";
        when(txService.beginUpload(eq("SYSTEM"), isNull(), eq("sys-member-1"),
                any(), anyString(), any(), anyLong(), anyString()))
                .thenReturn(new Tx1Outcome(false, "asset-1", systemPublicId,
                        "claim-1", false, false, null, "image/jpeg", 20, 600, 800,
                        MediaAsset.STATUS_UPLOADING));
        when(storagePort.uploadImage(any())).thenReturn(new StoredMediaResult(
                systemPublicId,
                "https://res.cloudinary.com/demo/image/upload/v1/" + systemPublicId + ".jpg",
                "jpg", 20, 600, 800));
        when(txService.markUnattached(anyString(), anyString(), anyString(),
                anyInt(), anyInt())).thenReturn(1);
        var result = service.uploadSystemImage(jpegFile(), "key-1");
        assertEquals(HttpStatus.CREATED, result.status());
        assertEquals(systemPublicId, result.response().publicId());
    }

    @Test
    void claimLostReturnsCurrentReplay() {
        stubTx1(proceed());
        when(storagePort.uploadImage(any())).thenReturn(new StoredMediaResult(
                PUBLIC_ID, SECURE_URL, "jpg", 20, 600, 800));
        when(txService.markUnattached(anyString(), anyString(), anyString(),
                anyInt(), anyInt())).thenReturn(0);
        when(txService.readAsset("asset-1")).thenReturn(new Tx1Outcome(
                true, "asset-1", PUBLIC_ID, "claim-2", false, false, SECURE_URL,
                "image/jpeg", 20, 600, 800, MediaAsset.STATUS_UNATTACHED));
        var result = service.uploadMerchantImage(jpegFile(), "key-1");
        assertEquals(HttpStatus.OK, result.status());
        assertEquals(true, result.response().replayed());
        verify(txService, never()).markFailed(anyString(), anyString(), anyString());
    }
}
