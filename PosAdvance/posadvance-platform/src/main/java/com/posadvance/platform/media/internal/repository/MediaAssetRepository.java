package com.posadvance.platform.media.internal.repository;

import java.time.OffsetDateTime;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.posadvance.platform.media.internal.entity.MediaAsset;

import jakarta.persistence.LockModeType;

/**
 * Repository nội bộ module media; module khác không import trực tiếp,
 * đi qua MediaAssetApi.
 */
public interface MediaAssetRepository extends JpaRepository<MediaAsset, String> {

    Optional<MediaAsset> findByPublicId(String publicId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from MediaAsset a where a.publicId = :publicId")
    Optional<MediaAsset> findByPublicIdForUpdate(@Param("publicId") String publicId);

    /**
     * Dòng giữ idempotency key trong đúng phạm vi partial unique
     * (miền + Merchant + actor + key, status khác FAILED), khóa
     * FOR UPDATE trong TX1.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select a from MediaAsset a
            where a.domain = :domain
              and ((:merchantId is null and a.merchantId is null)
                   or a.merchantId = :merchantId)
              and a.actorMembershipId = :actorId
              and a.idempotencyKey = :idempotencyKey
              and a.status <> 'FAILED'
            """)
    Optional<MediaAsset> findIdempotentForUpdate(
            @Param("domain") String domain,
            @Param("merchantId") String merchantId,
            @Param("actorId") String actorId,
            @Param("idempotencyKey") String idempotencyKey);

    /** Số lần thử thật của actor trong cửa sổ rate limit. */
    @Query("""
            select count(a) from MediaAsset a
            where a.actorMembershipId = :actorId
              and a.lastAttemptAt >= :since
            """)
    long countAttemptsSince(@Param("actorId") String actorId,
            @Param("since") OffsetDateTime since);

    @Query("""
            select min(a.lastAttemptAt) from MediaAsset a
            where a.actorMembershipId = :actorId
              and a.lastAttemptAt >= :since
            """)
    OffsetDateTime oldestAttemptSince(@Param("actorId") String actorId,
            @Param("since") OffsetDateTime since);

    /**
     * Quota chống rác chưa gắn: chỉ UNATTACHED + UPLOADING trong cửa
     * sổ 24h, không tính FAILED/ATTACHED.
     */
    @Query("""
            select count(a) from MediaAsset a
            where a.domain = 'MERCHANT' and a.merchantId = :merchantId
              and a.status in ('UNATTACHED', 'UPLOADING')
              and a.createdAt >= :since
            """)
    long countQuotaSince(@Param("merchantId") String merchantId,
            @Param("since") OffsetDateTime since);

    @Query("""
            select min(a.createdAt) from MediaAsset a
            where a.domain = 'MERCHANT' and a.merchantId = :merchantId
              and a.status in ('UNATTACHED', 'UPLOADING')
              and a.createdAt >= :since
            """)
    OffsetDateTime oldestQuotaSince(@Param("merchantId") String merchantId,
            @Param("since") OffsetDateTime since);

    /**
     * TX2 chốt thành công có điều kiện claim_token: thread cũ tỉnh lại
     * muộn sau khi bị thu hồi không ghi đè kết quả claim mới.
     */
    @Modifying
    @Query("""
            update MediaAsset a
            set a.status = 'UNATTACHED', a.secureUrl = :secureUrl,
                a.width = :width, a.height = :height,
                a.failureCode = null, a.updatedAt = :now
            where a.id = :id and a.status = 'UPLOADING'
              and a.claimToken = :claimToken
            """)
    int markUnattached(@Param("id") String id,
            @Param("claimToken") String claimToken,
            @Param("secureUrl") String secureUrl,
            @Param("width") int width,
            @Param("height") int height,
            @Param("now") OffsetDateTime now);

    @Modifying
    @Query("""
            update MediaAsset a
            set a.status = 'FAILED', a.failureCode = :failureCode,
                a.updatedAt = :now
            where a.id = :id and a.status = 'UPLOADING'
              and a.claimToken = :claimToken
            """)
    int markFailed(@Param("id") String id,
            @Param("claimToken") String claimToken,
            @Param("failureCode") String failureCode,
            @Param("now") OffsetDateTime now);
}
