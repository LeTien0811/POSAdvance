package com.posadvance.platform.media.internal.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;

import com.posadvance.platform.media.internal.config.MediaProperties;
import com.posadvance.platform.media.internal.entity.MediaAsset;
import com.posadvance.platform.media.internal.repository.MediaAssetRepository;
import com.posadvance.platform.media.internal.service.ImageContentValidator.ParsedImage;

import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;

/**
 * Media Đợt 2 Commit 1b: TX1 advisory lock hai tham số namespace
 * MEDIA_SCOPE/MEDIA_ACTOR thứ tự scope -&gt; actor, quota/rate limit,
 * replay/409/thu hồi UPLOADING treo. Chưa chạy phía Muse (NOT_RUN).
 */
class MediaUploadTxServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-19T10:00:00Z");
    private MediaAssetRepository repository;
    private EntityManager entityManager;
    private Query lockQuery;
    private MediaUploadTxService txService;
    private final ParsedImage parsed = new ParsedImage("image/jpeg", 600, 800);

    @BeforeEach
    void setUp() throws Exception {
        repository = mock(MediaAssetRepository.class);
        entityManager = mock(EntityManager.class);
        lockQuery = mock(Query.class);
        when(entityManager.createNativeQuery(anyString())).thenReturn(lockQuery);
        when(lockQuery.setParameter(eq(1), any())).thenReturn(lockQuery);
        when(lockQuery.setParameter(eq(2), any())).thenReturn(lockQuery);
        when(lockQuery.getSingleResult()).thenReturn(1);
        txService = new MediaUploadTxService(repository, new MediaProperties(),
                Clock.fixed(NOW, ZoneOffset.UTC));
        var field = MediaUploadTxService.class.getDeclaredField("entityManager");
        field.setAccessible(true);
        field.set(txService, entityManager);
        when(repository.findIdempotentForUpdate(anyString(), any(), anyString(),
                anyString())).thenReturn(Optional.empty());
        when(repository.countAttemptsSince(anyString(), any())).thenReturn(0L);
        when(repository.countQuotaSince(anyString(), any())).thenReturn(0L);
        when(repository.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
        when(repository.save(any())).thenAnswer(inv -> inv.getArgument(0));
    }

    private MediaAsset existing(String status, Instant lastAttempt) {
        return MediaAsset.builder()
                .id("asset-1")
                .publicId("posadvance/merchants/m1/products/abc")
                .domain("MERCHANT").merchantId("m1").actorMembershipId("member-1")
                .idempotencyKey("key-1").requestFingerprint("f".repeat(64))
                .status(status)
                .secureUrl(MediaAsset.STATUS_UNATTACHED.equals(status)
                        ? "https://res.cloudinary.com/demo/image/upload/v1/x.jpg" : null)
                .mimeType("image/jpeg").byteSize(20).width(600).height(800)
                .claimToken("claim-old").attemptCount(1)
                .lastAttemptAt(OffsetDateTime.ofInstant(lastAttempt, ZoneOffset.UTC))
                .correlationId("corr-old")
                .createdAt(OffsetDateTime.ofInstant(lastAttempt, ZoneOffset.UTC))
                .updatedAt(OffsetDateTime.ofInstant(lastAttempt, ZoneOffset.UTC))
                .build();
    }

    @Test
    void advisoryLocksTwoParamScopeThenActor() {
        var outcome = txService.beginUpload("MERCHANT", "m1", "member-1",
                "key-1", "f".repeat(64), parsed, 20, "corr-1");
        assertTrue(outcome.publicId().startsWith("posadvance/merchants/m1/products/"));
        var sql = ArgumentCaptor.forClass(String.class);
        verify(entityManager, org.mockito.Mockito.times(2))
                .createNativeQuery(sql.capture());
        assertTrue(sql.getAllValues().stream().allMatch(
                s -> s.contains("pg_advisory_xact_lock(?1, hashtext(?2))")));
        var namespaces = ArgumentCaptor.forClass(Object.class);
        verify(lockQuery, org.mockito.Mockito.times(2))
                .setParameter(eq(1), namespaces.capture());
        assertEquals(MediaUploadTxService.MEDIA_SCOPE_NAMESPACE,
                namespaces.getAllValues().get(0));
        assertEquals(MediaUploadTxService.MEDIA_ACTOR_NAMESPACE,
                namespaces.getAllValues().get(1));
    }

    @Test
    void replayUnattachedWithoutQuotaOrRateCheck() {
        when(repository.findIdempotentForUpdate(anyString(), any(), anyString(),
                anyString()))
                .thenReturn(Optional.of(existing("UNATTACHED", NOW.minusSeconds(3600))));
        when(repository.countAttemptsSince(anyString(), any())).thenReturn(99L);
        var outcome = txService.beginUpload("MERCHANT", "m1", "member-1",
                "key-1", "f".repeat(64), parsed, 20, "corr-1");
        assertTrue(outcome.replay());
    }

    @Test
    void sameKeyDifferentFingerprint409() {
        when(repository.findIdempotentForUpdate(anyString(), any(), anyString(),
                anyString()))
                .thenReturn(Optional.of(existing("UNATTACHED", NOW.minusSeconds(60))));
        var ex = assertThrows(MediaUploadException.class,
                () -> txService.beginUpload("MERCHANT", "m1", "member-1",
                        "key-1", "a".repeat(64), parsed, 20, "corr-1"));
        assertEquals(HttpStatus.CONFLICT, ex.getStatus());
    }

    @Test
    void uploadingNotStale409WithRetryAfter() {
        when(repository.findIdempotentForUpdate(anyString(), any(), anyString(),
                anyString()))
                .thenReturn(Optional.of(existing("UPLOADING", NOW.minusSeconds(10))));
        var ex = assertThrows(MediaUploadException.class,
                () -> txService.beginUpload("MERCHANT", "m1", "member-1",
                        "key-1", "f".repeat(64), parsed, 20, "corr-1"));
        assertEquals(HttpStatus.CONFLICT, ex.getStatus());
        assertTrue(ex.retryAfterSeconds() > 0);
        assertTrue(ex.getDetails().containsKey("retryAt"));
    }

    @Test
    void uploadingStaleReclaimedSamePublicIdOverwrite() {
        MediaAsset asset = existing("UPLOADING", NOW.minusSeconds(61));
        when(repository.findIdempotentForUpdate(anyString(), any(), anyString(),
                anyString())).thenReturn(Optional.of(asset));
        var outcome = txService.beginUpload("MERCHANT", "m1", "member-1",
                "key-1", "f".repeat(64), parsed, 20, "corr-1");
        assertTrue(outcome.reclaim());
        assertTrue(outcome.overwrite());
        assertEquals("posadvance/merchants/m1/products/abc", outcome.publicId());
        assertEquals(2, asset.getAttemptCount());
        assertTrue(!"claim-old".equals(asset.getClaimToken()));
    }

    @Test
    void rateLimit429AndQuota429() {
        when(repository.countAttemptsSince(anyString(), any())).thenReturn(10L);
        when(repository.oldestAttemptSince(anyString(), any()))
                .thenReturn(OffsetDateTime.ofInstant(NOW.minusSeconds(30), ZoneOffset.UTC));
        var rate = assertThrows(MediaUploadException.class,
                () -> txService.beginUpload("MERCHANT", "m1", "member-1",
                        null, "f".repeat(64), parsed, 20, "corr-1"));
        assertEquals(HttpStatus.TOO_MANY_REQUESTS, rate.getStatus());
        assertTrue(rate.getDetails().containsKey("retryAt"));

        when(repository.countAttemptsSince(anyString(), any())).thenReturn(0L);
        when(repository.countQuotaSince(anyString(), any())).thenReturn(50L);
        when(repository.oldestQuotaSince(anyString(), any()))
                .thenReturn(OffsetDateTime.ofInstant(NOW.minusSeconds(3600), ZoneOffset.UTC));
        var quota = assertThrows(MediaUploadException.class,
                () -> txService.beginUpload("MERCHANT", "m1", "member-1",
                        null, "f".repeat(64), parsed, 20, "corr-1"));
        assertEquals(HttpStatus.TOO_MANY_REQUESTS, quota.getStatus());
        assertEquals("MEDIA_UNATTACHED_QUOTA_EXCEEDED", quota.getErrorCode());
    }

    @Test
    void systemDomainSkipsMerchantQuota() {
        when(repository.countQuotaSince(anyString(), any())).thenReturn(999L);
        var outcome = txService.beginUpload("SYSTEM", null, "sys-1",
                null, "f".repeat(64), parsed, 20, "corr-1");
        assertTrue(outcome.publicId().startsWith("posadvance/system/products/"));
    }
}
