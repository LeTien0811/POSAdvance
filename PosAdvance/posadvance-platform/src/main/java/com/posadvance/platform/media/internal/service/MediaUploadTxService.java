package com.posadvance.platform.media.internal.service;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.posadvance.platform.media.internal.config.MediaProperties;
import com.posadvance.platform.media.internal.entity.MediaAsset;
import com.posadvance.platform.media.internal.repository.MediaAssetRepository;
import com.posadvance.platform.media.internal.service.ImageContentValidator.ParsedImage;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import lombok.extern.slf4j.Slf4j;

/**
 * Hai transaction ngắn của luồng upload (mục 5 kế hoạch). TX1 giữ chỗ,
 * sinh public_id, quyết định idempotency/quota/rate limit; TX2 chốt
 * kết quả có điều kiện claim_token. Không giữ transaction khi gọi
 * provider (MediaUploadService gọi port ngoài transaction).
 *
 * Advisory lock hai tham số pg_advisory_xact_lock(namespace, hashtext)
 * với namespace riêng của module media, thứ tự cố định scope -&gt; actor
 * để quota Merchant và rate limit actor không race/deadlock chéo và
 * không đụng hash với module khác cùng DB.
 */
@Service
@Slf4j
public class MediaUploadTxService {

    /** Namespace advisory lock khóa miền + Merchant. */
    public static final int MEDIA_SCOPE_NAMESPACE = 2026121901;
    /** Namespace advisory lock khóa actor. */
    public static final int MEDIA_ACTOR_NAMESPACE = 2026121902;

    private final MediaAssetRepository repository;
    private final MediaProperties properties;
    private final Clock clock;

    @PersistenceContext
    private EntityManager entityManager;

    @Autowired
    public MediaUploadTxService(MediaAssetRepository repository,
            MediaProperties properties) {
        this(repository, properties, Clock.systemUTC());
    }

    MediaUploadTxService(MediaAssetRepository repository,
            MediaProperties properties, Clock clock) {
        this.repository = repository;
        this.properties = properties;
        this.clock = clock;
    }

    /** Kết quả TX1: replay kết quả cũ hoặc proceed gọi provider. */
    public record Tx1Outcome(
            boolean replay,
            String assetId,
            String publicId,
            String claimToken,
            boolean overwrite,
            boolean reclaim,
            String secureUrl,
            String mimeType,
            long byteSize,
            int width,
            int height,
            String status) {

        static Tx1Outcome replayOf(MediaAsset asset) {
            return new Tx1Outcome(true, asset.getId(), asset.getPublicId(),
                    asset.getClaimToken(), false, false, asset.getSecureUrl(),
                    asset.getMimeType(), asset.getByteSize(), asset.getWidth(),
                    asset.getHeight(), asset.getStatus());
        }

        static Tx1Outcome proceed(MediaAsset asset, boolean overwrite, boolean reclaim) {
            return new Tx1Outcome(false, asset.getId(), asset.getPublicId(),
                    asset.getClaimToken(), overwrite, reclaim, null,
                    asset.getMimeType(), asset.getByteSize(), asset.getWidth(),
                    asset.getHeight(), asset.getStatus());
        }
    }

    @Transactional
    public Tx1Outcome beginUpload(String domain, String merchantId, String actorId,
            String idempotencyKey, String fingerprint, ParsedImage parsed,
            long byteSize, String correlationId) {
        OffsetDateTime now = now();
        advisoryLock(MEDIA_SCOPE_NAMESPACE,
                MediaAsset.DOMAIN_SYSTEM.equals(domain)
                        ? "SYSTEM" : "MERCHANT:" + merchantId);
        advisoryLock(MEDIA_ACTOR_NAMESPACE, actorId);

        if (idempotencyKey != null) {
            var existing = repository.findIdempotentForUpdate(
                    domain, merchantId, actorId, idempotencyKey);
            if (existing.isPresent()) {
                MediaAsset asset = existing.get();
                if (!fingerprint.equals(asset.getRequestFingerprint())) {
                    throw new MediaUploadException(
                            "Idempotency-Key đã được dùng cho nội dung file khác",
                            HttpStatus.CONFLICT, "MEDIA_IDEMPOTENCY_KEY_REUSED");
                }
                if (MediaAsset.STATUS_UNATTACHED.equals(asset.getStatus())
                        || MediaAsset.STATUS_ATTACHED.equals(asset.getStatus())) {
                    // Replay: không gọi provider, không tính quota/rate.
                    return Tx1Outcome.replayOf(asset);
                }
                // UPLOADING: chưa quá ngưỡng treo thì 409 kèm Retry-After
                // tới mốc được thu hồi; quá ngưỡng thì thu hồi cùng dòng.
                Instant staleAt = asset.getLastAttemptAt().toInstant()
                        .plusSeconds(properties.getUploadClaimStaleSeconds());
                if (Instant.now(clock).isBefore(staleAt)) {
                    throw new MediaUploadException(
                            "Ảnh đang được xử lý, vui lòng thử lại sau",
                            HttpStatus.CONFLICT, "MEDIA_UPLOAD_IN_PROGRESS", staleAt);
                }
                checkRateLimit(actorId, now);
                asset.setClaimToken(UUID.randomUUID().toString());
                asset.setAttemptCount(asset.getAttemptCount() + 1);
                asset.setLastAttemptAt(now);
                asset.setUpdatedAt(now);
                repository.save(asset);
                log.info("media upload reclaim correlationId={} domain={} publicId={} attempt={}",
                        correlationId, domain, asset.getPublicId(), asset.getAttemptCount());
                return Tx1Outcome.proceed(asset, true, true);
            }
        }

        checkRateLimit(actorId, now);
        if (MediaAsset.DOMAIN_MERCHANT.equals(domain)) {
            checkQuota(merchantId, now);
        }

        String uuid = UUID.randomUUID().toString();
        String publicId = MediaAsset.DOMAIN_SYSTEM.equals(domain)
                ? "posadvance/system/products/" + uuid
                : "posadvance/merchants/" + merchantId + "/products/" + uuid;
        MediaAsset asset = MediaAsset.builder()
                .id(UUID.randomUUID().toString())
                .publicId(publicId)
                .domain(domain)
                .merchantId(merchantId)
                .actorMembershipId(actorId)
                .idempotencyKey(idempotencyKey)
                .requestFingerprint(fingerprint)
                .status(MediaAsset.STATUS_UPLOADING)
                .mimeType(parsed.mimeType())
                .byteSize(byteSize)
                .width(parsed.width())
                .height(parsed.height())
                .claimToken(UUID.randomUUID().toString())
                .attemptCount(1)
                .lastAttemptAt(now)
                .correlationId(correlationId)
                .createdAt(now)
                .updatedAt(now)
                .build();
        repository.saveAndFlush(asset);
        log.info("media upload tx1 correlationId={} domain={} publicId={} bytes={}",
                correlationId, domain, publicId, byteSize);
        return Tx1Outcome.proceed(asset, false, false);
    }

    /** TX2 chốt thành công; 0 dòng nghĩa là claim đã bị thu hồi. */
    @Transactional
    public int markUnattached(String assetId, String claimToken,
            String secureUrl, int width, int height) {
        return repository.markUnattached(assetId, claimToken, secureUrl,
                width, height, now());
    }

    @Transactional
    public int markFailed(String assetId, String claimToken, String failureCode) {
        return repository.markFailed(assetId, claimToken, failureCode, now());
    }

    @Transactional(readOnly = true)
    public Tx1Outcome readAsset(String assetId) {
        return repository.findById(assetId)
                .map(Tx1Outcome::replayOf)
                .orElse(null);
    }

    /**
     * Race còn sót ngoài advisory lock (partial unique va chạm khi
     * chèn): đọc lại dòng thắng theo phạm vi key để áp nhánh
     * replay/409, tuyệt đối không trả 500.
     */
    @Transactional(readOnly = true)
    public Tx1Outcome readIdempotentWinner(String domain, String merchantId,
            String actorId, String idempotencyKey, String fingerprint) {
        if (idempotencyKey == null) {
            return null;
        }
        return repository.findIdempotentForUpdate(domain, merchantId, actorId,
                idempotencyKey)
                .map(asset -> {
                    if (!fingerprint.equals(asset.getRequestFingerprint())) {
                        throw new MediaUploadException(
                                "Idempotency-Key đã được dùng cho nội dung file khác",
                                HttpStatus.CONFLICT, "MEDIA_IDEMPOTENCY_KEY_REUSED");
                    }
                    if (MediaAsset.STATUS_UPLOADING.equals(asset.getStatus())) {
                        Instant staleAt = asset.getLastAttemptAt().toInstant()
                                .plusSeconds(properties.getUploadClaimStaleSeconds());
                        throw new MediaUploadException(
                                "Ảnh đang được xử lý, vui lòng thử lại sau",
                                HttpStatus.CONFLICT, "MEDIA_UPLOAD_IN_PROGRESS",
                                staleAt.isAfter(Instant.now(clock)) ? staleAt
                                        : Instant.now(clock).plusSeconds(1));
                    }
                    return Tx1Outcome.replayOf(asset);
                })
                .orElse(null);
    }

    private void checkRateLimit(String actorId, OffsetDateTime now) {
        OffsetDateTime since = now.minusSeconds(60);
        long attempts = repository.countAttemptsSince(actorId, since);
        if (attempts >= properties.getRateLimitPerMinute()) {
            OffsetDateTime oldest = repository.oldestAttemptSince(actorId, since);
            Instant retryAt = oldest == null
                    ? Instant.now(clock).plusSeconds(60)
                    : oldest.toInstant().plusSeconds(60);
            throw new MediaUploadException(
                    "Bạn upload quá nhanh, vui lòng thử lại sau",
                    HttpStatus.TOO_MANY_REQUESTS, "MEDIA_RATE_LIMITED", retryAt);
        }
    }

    private void checkQuota(String merchantId, OffsetDateTime now) {
        OffsetDateTime since = now.minusHours(24);
        long used = repository.countQuotaSince(merchantId, since);
        if (used >= properties.getUnattachedQuotaPerDay()) {
            OffsetDateTime oldest = repository.oldestQuotaSince(merchantId, since);
            Instant retryAt = oldest == null
                    ? Instant.now(clock).plusSeconds(24 * 3600L)
                    : oldest.toInstant().plusSeconds(24 * 3600L);
            throw new MediaUploadException(
                    "Doanh nghiệp đã đạt giới hạn ảnh chưa gắn trong 24 giờ",
                    HttpStatus.TOO_MANY_REQUESTS, "MEDIA_UNATTACHED_QUOTA_EXCEEDED",
                    retryAt);
        }
    }

    private void advisoryLock(int namespace, String key) {
        entityManager.createNativeQuery(
                "select pg_advisory_xact_lock(?1, hashtext(?2))")
                .setParameter(1, namespace)
                .setParameter(2, key)
                .getSingleResult();
    }

    private OffsetDateTime now() {
        return OffsetDateTime.ofInstant(Instant.now(clock), ZoneOffset.UTC);
    }
}
